package dev.aurora.toolkit

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import dev.aurora.toolkit.core.BatterySnapshot
import dev.aurora.toolkit.core.DeviceTelemetry
import java.util.concurrent.Executors

enum class WidgetMetric(val label: String) {
    CHARGE("Charge"), HEALTH("Battery health"), TEMPERATURE("Temperature"), CYCLES("Cycle count");

    fun display(battery: BatterySnapshot): String = when (this) {
        CHARGE -> battery.percent?.let { "$it%" }
        HEALTH -> battery.healthPercent?.let { "$it% estimated" } ?: battery.condition?.lowercase()
        TEMPERATURE -> battery.temperature?.let { "$it °C" }
        CYCLES -> battery.cycles?.toString()
    } ?: "Not reported"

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

    companion object {
        private val executor = Executors.newSingleThreadExecutor()

        fun refresh(context: Context) {
            val app = context.applicationContext
            val manager = AppWidgetManager.getInstance(app)
            val ids = manager.getAppWidgetIds(ComponentName(app, ToolkitWidget::class.java))
            if (ids.isNotEmpty()) executor.execute { render(app, manager, ids) }
        }

        private fun render(context: Context, manager: AppWidgetManager, ids: IntArray) {
            val battery = DeviceTelemetry.battery(context)
            val metrics = WidgetMetric.selection(context)
            val view = RemoteViews(context.packageName, R.layout.toolkit_widget)
            view.setTextViewText(R.id.toolkit_widget_values, metrics.joinToString("\n") { "${it.label.lowercase()}  ${it.display(battery)}" })
            val open = Intent(context, MainActivity::class.java)
                .putExtra(MainActivity.OPEN_BATTERY, true)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            view.setOnClickPendingIntent(R.id.toolkit_widget_root, PendingIntent.getActivity(context, 1, open,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            manager.updateAppWidget(ids, view)
        }
    }
}
