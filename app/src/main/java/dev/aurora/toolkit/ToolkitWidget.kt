package dev.aurora.toolkit

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.RemoteViews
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

        private fun authorizedTemperature(context: Context): Float? = runCatching {
            if (!Shizuku.pingBinder() || Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) return null
            runBlocking {
                withTimeoutOrNull(4_000) {
                    if (SettingsStore(context).flow.first().backend == BackendPreference.ROOT) return@withTimeoutOrNull null
                    val result = ShizukuBackend.run(ChipTemperature.command)
                    if (result.ok) ChipTemperature.fromDiagnostics(result.output) else null
                }
            }
        }.getOrNull()

        private fun render(context: Context, manager: AppWidgetManager, ids: IntArray) {
            val metrics = WidgetMetric.selection(context)
            val snapshot = WidgetReadings.read(context, metrics)
            val system = snapshot.system
            val readings = if (WidgetMetric.SOC_TEMPERATURE in metrics && system != null && system.socTemperature == null) {
                snapshot.copy(system = system.copy(socTemperature = authorizedTemperature(context)))
            } else snapshot
            val lines = metrics.map { "${it.label.lowercase()}  ${it.display(context, readings)}" }
            val open = Intent(context, MainActivity::class.java)
                .putExtra(if (metrics.any { it.isHardware }) MainActivity.OPEN_DEVICE else MainActivity.OPEN_BATTERY, true)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            val click = PendingIntent.getActivity(context, 1, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            for (id in ids) {
                val height = manager.getAppWidgetOptions(id).getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 104)
                val textScale = context.resources.configuration.fontScale.coerceAtLeast(1f)
                val rows = ((height - 26 - 19 * textScale) / (17 * textScale)).toInt().coerceAtLeast(1)
                val visible = if (lines.size <= rows || rows == 1) lines.take(rows)
                    else lines.take(rows - 1) + "+${lines.size - rows + 1} more · resize"
                val view = RemoteViews(context.packageName, R.layout.toolkit_widget)
                view.setTextViewText(R.id.toolkit_widget_values, visible.joinToString("\n"))
                view.setOnClickPendingIntent(R.id.toolkit_widget_root, click)
                manager.updateAppWidget(id, view)
            }
        }
    }
}
