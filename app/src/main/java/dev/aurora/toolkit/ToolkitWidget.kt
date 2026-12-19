package dev.aurora.toolkit

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.RemoteViews
import android.view.View
import dev.aurora.toolkit.core.BatterySnapshot
import dev.aurora.toolkit.core.ChipTemperature
import dev.aurora.toolkit.core.DeviceTelemetry
import dev.aurora.toolkit.core.SystemReadings
import dev.aurora.toolkit.core.BackendPreference
import dev.aurora.toolkit.core.ShizukuBackend
import dev.aurora.toolkit.data.SettingsStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku
import java.util.concurrent.Executors

data class WidgetReadings(val battery: BatterySnapshot?, val system: SystemReadings?) {
    companion object {
        fun read(context: Context, metrics: Set<WidgetMetric>): WidgetReadings {
            val battery = if (metrics.any { !it.isHardware }) DeviceTelemetry.battery(context) else null
            val system = if (metrics.any { it.isHardware }) {
                DeviceTelemetry.systemReadings(context, WidgetMetric.SOC_TEMPERATURE in metrics)
            } else null
            return WidgetReadings(battery, system)
        }
    }
}

enum class WidgetMetric(val label: String, val isHardware: Boolean = false) {
    CHARGE("Charge"), HEALTH("Battery health"), TEMPERATURE("Battery temperature"), CYCLES("Cycle count"),
    SOC_TEMPERATURE("SoC temperature", true), STORAGE("Internal storage", true), RAM("Available RAM", true);

    fun display(context: Context, readings: WidgetReadings): String {
        val battery = readings.battery
        val system = readings.system
        return when (this) {
            CHARGE -> battery?.percent?.let { "$it%" }
            HEALTH -> battery?.healthPercent?.let { "$it% estimated" } ?: battery?.condition?.lowercase()
            TEMPERATURE -> battery?.temperature?.let(DeviceTelemetry::temperatureText)
            CYCLES -> battery?.cycles?.toString()
            SOC_TEMPERATURE -> system?.socTemperature?.let(DeviceTelemetry::temperatureText)
            STORAGE -> system?.storage?.compact(context)
            RAM -> system?.ram?.compact(context)
        } ?: "not reported"
    }

    companion object {
        private val defaults = setOf(CHARGE.name, HEALTH.name, TEMPERATURE.name)

        private fun preferences(context: Context) =
            context.getSharedPreferences("dashboard_widgets", Context.MODE_PRIVATE)

        fun selection(context: Context): Set<WidgetMetric> {
            val saved = preferences(context).getStringSet("metrics", defaults).orEmpty()
            return entries.filterTo(linkedSetOf()) { it.name in saved }.ifEmpty { setOf(CHARGE) }
        }

        fun observe(context: Context, onChange: (Set<WidgetMetric>) -> Unit): () -> Unit {
            val preferences = preferences(context)
            val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                if (key == "metrics" || key == null) onChange(selection(context))
            }
            preferences.registerOnSharedPreferenceChangeListener(listener)
            onChange(selection(context))
            return { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
        }

        fun save(context: Context, selection: Set<WidgetMetric>) {
            preferences(context).edit().putStringSet("metrics", selection.mapTo(mutableSetOf()) { it.name }).apply()
            ToolkitWidget.refresh(context)
        }
    }
}

class ToolkitWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        val pending = goAsync()
        executor.execute {
            try {
                render(context.applicationContext, manager, appWidgetIds)
            } finally {
                pending.finish()
            }
        }
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) {
        onUpdate(context, manager, intArrayOf(id))
    }

    companion object {
        private val executor = Executors.newSingleThreadExecutor()

        fun refresh(context: Context) {
            val app = context.applicationContext
            val manager = AppWidgetManager.getInstance(app)
            val ids = manager.getAppWidgetIds(ComponentName(app, ToolkitWidget::class.java))
            if (ids.isNotEmpty()) executor.execute { render(app, manager, ids) }
        }

        private fun <T> authorizedReading(context: Context, timeout: Long, command: String, parse: (String) -> T?): T? = runCatching {
            if (!Shizuku.pingBinder() || Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) return null
            runBlocking {
                withTimeoutOrNull(timeout) {
                    if (SettingsStore(context).flow.first().backend == BackendPreference.ROOT) return@withTimeoutOrNull null
                    val result = ShizukuBackend.run(command)
                    if (result.ok) parse(result.output) else null
                }
            }
        }.getOrNull()

        private fun authorizedTemperature(context: Context): Float? =
            authorizedReading(context, 4_000, ChipTemperature.command, ChipTemperature::fromDiagnostics)

        private fun authorizedBattery(context: Context): BatterySnapshot? =
            authorizedReading(context, 5_000, DeviceTelemetry.batteryCommand) { output ->
                if (DeviceTelemetry.hasBatteryDiagnostics(output)) DeviceTelemetry.remoteBattery(output, "Shizuku shell") else null
            }

        private fun render(context: Context, manager: AppWidgetManager, ids: IntArray) {
            val metrics = WidgetMetric.selection(context)
            val local = WidgetReadings.read(context, metrics)
            val snapshot = if (WidgetMetric.HEALTH in metrics || WidgetMetric.CYCLES in metrics) {
                local.copy(battery = authorizedBattery(context) ?: local.battery)
            } else local
            val system = snapshot.system
            val readings = if (WidgetMetric.SOC_TEMPERATURE in metrics && system != null && system.socTemperature == null) {
                snapshot.copy(system = system.copy(socTemperature = authorizedTemperature(context)))
            } else snapshot
            val open = Intent(context, MainActivity::class.java)
                .putExtra(if (metrics.any { it.isHardware }) MainActivity.OPEN_DEVICE else MainActivity.OPEN_BATTERY, true)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            val click = PendingIntent.getActivity(context, 1, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            for (id in ids) {
                val options = manager.getAppWidgetOptions(id)
                val height = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT).takeIf { it > 0 } ?: 104
                val wide = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH) >= 260
                val columns = if (wide && metrics.size > 1) 2 else 1
                val textScale = context.resources.configuration.fontScale.coerceAtLeast(1f)
                val rows = ((height - 22 - 18 * textScale) / (11 + 24 * textScale)).toInt().coerceAtLeast(1)
                val visible = metrics.take(rows * columns)
                val hidden = metrics.size - visible.size
                val view = RemoteViews(context.packageName, R.layout.toolkit_widget)
                view.setTextViewText(R.id.toolkit_widget_title, context.getString(R.string.widget_name))
                view.setViewVisibility(R.id.toolkit_widget_count, if (hidden > 0) View.VISIBLE else View.GONE)
                view.setTextViewText(R.id.toolkit_widget_count, "+$hidden")
                view.setContentDescription(R.id.toolkit_widget_count, "$hidden more readings. Resize widget to show more.")
                view.removeAllViews(R.id.toolkit_widget_values)
                visible.chunked(columns).forEach { group ->
                    val row = RemoteViews(context.packageName, R.layout.toolkit_widget_row)
                    group.forEachIndexed { index, metric ->
                        val slot = if (index == 0) R.id.toolkit_widget_first else R.id.toolkit_widget_second
                        val tile = RemoteViews(context.packageName, R.layout.toolkit_widget_metric)
                        tile.setTextViewText(R.id.toolkit_widget_metric_label, metric.label.lowercase())
                        tile.setTextViewText(R.id.toolkit_widget_metric_value, metric.display(context, readings))
                        row.addView(slot, tile)
                    }
                    row.setViewVisibility(R.id.toolkit_widget_second, if (columns == 2) View.VISIBLE else View.GONE)
                    view.addView(R.id.toolkit_widget_values, row)
                }
                view.setOnClickPendingIntent(R.id.toolkit_widget_root, click)
                manager.updateAppWidget(id, view)
            }
        }
    }
}
