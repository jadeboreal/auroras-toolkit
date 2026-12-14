package dev.aurora.toolkit.core

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.opengl.EGL14
import android.opengl.GLES20
import android.os.BatteryManager
import android.os.Build
import android.os.StatFs
import android.text.format.Formatter
import java.io.File
import kotlin.math.roundToInt

data class BatterySnapshot(
    val percent: Int?,
    val condition: String?,
    val healthPercent: Int?,
    val cycles: Int?,
    val temperature: Float?,
    val millivolts: Int?,
    val charging: String?,
    val fullMicroAh: Long?,
    val designMicroAh: Long?,
    val chargeMicroAh: Long?,
    val currentMicroAmps: Long?,
    val averageMicroAmps: Long?,
    val technology: String?,
    val healthSource: String?,
    val diagnostics: String,
    val samsungUsage: Long?
)

data class HardwareSnapshot(val rows: List<Pair<String, String>>)

object DeviceTelemetry {
    private const val supplyPath = "/sys/class/power_supply"
    private val batterySupplies = listOf("battery", "bms", "fuelgauge", "sec-fuelgauge")
    private val batteryFiles = listOf(
        "charge_full", "charge_full_design", "charge_counter", "current_now", "current_avg",
        "cycle_count", "batt_asoc", "capacity_soh", "soh", "technology"
    )
    private val hardwareKeys = listOf("ro.soc.manufacturer", "ro.soc.model", "ro.board.platform", "ro.product.cpu.abilist")

    val batteryCommand = "dumpsys -t 3 battery; " + batteryFiles.joinToString(" ") { key ->
        val paths = batterySupplies.joinToString(" ") { "$supplyPath/$it/$key" }
        "for node in $paths; do value=\$(cat \"\$node\" 2>/dev/null) || continue; " +
            "[ -n \"\$value\" ] || continue; printf '$key: %s\\n' \"\$value\"; break; done;"
    } + " dumpsys -t 3 batterystats | grep -m 3 -Ei 'last learned battery capacity:'; true"
    val hardwareCommand = hardwareKeys.joinToString(" ") { key ->
        "printf '$key: '; getprop $key;"
    } + " printf 'cores: '; nproc; head -n 5 /proc/meminfo; dumpsys SurfaceFlinger | grep -m 1 '^GLES:'; df -k /data"

    fun battery(context: Context, diagnosticDump: String? = null): BatterySnapshot {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        fun value(key: String): Int? = intent?.getIntExtra(key, Int.MIN_VALUE)?.takeUnless { it == Int.MIN_VALUE }
        val manager = context.getSystemService(BatteryManager::class.java)
        fun property(id: Int) = manager?.getLongProperty(id)?.takeUnless { it == Long.MIN_VALUE }
        val kernel = batteryFiles.mapNotNull { key ->
            val data = batterySupplies.firstNotNullOfOrNull { supply ->
                runCatching { File("$supplyPath/$supply", key).bufferedReader().use { it.readLine() } }
                    .getOrNull()?.trim()?.takeIf(String::isNotBlank)
            }
            data?.let { key to it }
        }.toMap()
        val dump = diagnosticDump?.let(::fields).orEmpty()
        val combined = kernel + dump + listOfNotNull(
            property(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)?.takeIf { it > 0 }?.let { "charge counter" to it.toString() },
            property(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)?.let { "current_now" to it.toString() },
            property(BatteryManager.BATTERY_PROPERTY_CURRENT_AVERAGE)?.let { "current_avg" to it.toString() },
            intent?.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY)?.let { "technology" to it }
        )
        val source = when (value(BatteryManager.EXTRA_PLUGGED)) {
            0 -> null
            BatteryManager.BATTERY_PLUGGED_AC -> "AC"
            BatteryManager.BATTERY_PLUGGED_USB -> "USB"
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Wireless"
            BatteryManager.BATTERY_PLUGGED_DOCK -> "Dock"
            else -> null
        }
        return snapshot(value(BatteryManager.EXTRA_LEVEL), value(BatteryManager.EXTRA_SCALE),
            value(BatteryManager.EXTRA_HEALTH), value(BatteryManager.EXTRA_TEMPERATURE),
            value(BatteryManager.EXTRA_VOLTAGE), value(BatteryManager.EXTRA_STATUS), source,
            value(BatteryManager.EXTRA_CYCLE_COUNT), combined,
            if (dump["level"] != null) "BatteryManager, device diagnostics and readable fuel-gauge files"
            else "BatteryManager and readable fuel-gauge files")
    }

    fun hasBatteryDiagnostics(output: String) = fields(output)["level"]?.toIntOrNull() != null

    fun remoteBattery(output: String): BatterySnapshot {
        val fields = fields(output)
        fun number(key: String) = fields[key]?.toIntOrNull()
        val source = listOf("AC", "USB", "Wireless", "Dock").firstOrNull { fields["$it powered"] == "true" }
        return snapshot(number("level"), number("scale"), number("health"), number("temperature"),
            number("voltage"), number("status"), source,
            number("cycle count") ?: number("cycleCount") ?: number("mBatteryCycleCount"), fields,
            "ADB battery diagnostics and readable fuel-gauge files")
    }

    private fun snapshot(
        level: Int?, scale: Int?, health: Int?, temp: Int?, voltage: Int?, status: Int?,
        source: String?, cycles: Int?, fields: Map<String, String>, diagnostics: String
    ): BatterySnapshot {
        fun number(vararg keys: String) = keys.firstNotNullOfOrNull { key ->
            fields[key]?.substringBefore(' ')?.toLongOrNull()
        }
        fun percent(vararg keys: String) = keys.firstNotNullOfOrNull { key ->
            fields[key]?.trimEnd('%')?.toIntOrNull()?.takeIf { it in 1..100 }
        }
        val full = number("charge_full")?.takeIf { it > 0 }
            ?: number("Last learned battery capacity")?.takeIf { it in 1..100_000 }?.times(1000)
        val design = number("charge_full_design")?.takeIf { it > 0 }
        val samsung = percent("mSavedBatteryAsoc")
        val gauge = percent("batt_asoc", "capacity_soh", "soh")
        val estimated = if (full != null && design != null) {
            (100.0 * full / design).roundToInt().takeIf { it in 1..115 }?.coerceAtMost(100)
        } else null
        val kernelCycles = listOfNotNull(number("cycle_count"))
            .firstOrNull { it in 1..Int.MAX_VALUE.toLong() }?.toInt()
        val reportedCycles = kernelCycles ?: cycles?.takeIf { it > 0 }
        val retention = samsung ?: gauge ?: estimated
        val healthSource = when {
            samsung != null -> "Samsung battery diagnostics"
            gauge != null -> "Fuel gauge"
            estimated != null -> "Full charge ÷ design capacity"
            else -> null
        }
        return BatterySnapshot(
            if (level != null && scale != null && scale > 0 && level in 0..scale)
                (100.0 * level / scale).roundToInt() else null,
            when (health) {
                BatteryManager.BATTERY_HEALTH_GOOD -> "Good"
                BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Overheating"
                BatteryManager.BATTERY_HEALTH_DEAD -> "Dead"
                BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Overvoltage"
                BatteryManager.BATTERY_HEALTH_UNSPECIFIED_FAILURE -> "Failure reported"
                BatteryManager.BATTERY_HEALTH_COLD -> "Too cold"
                else -> null
            },
            retention, reportedCycles,
            temp?.takeIf { it in -500..1200 }?.div(10f), voltage?.takeIf { it > 0 },
            when (status) {
                BatteryManager.BATTERY_STATUS_CHARGING -> listOfNotNull("Charging", source).joinToString(" · ")
                BatteryManager.BATTERY_STATUS_FULL -> "Full"
                BatteryManager.BATTERY_STATUS_DISCHARGING -> "Discharging"
                BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "Not charging"
                else -> source
            }, full, design,
            number("charge counter", "charge_counter")?.takeIf { it > 0 },
            number("current_now")?.takeIf { it in -30_000_000..30_000_000 },
            number("current_avg")?.takeIf { it in -30_000_000..30_000_000 },
            fields["technology"]?.takeIf(String::isNotBlank), healthSource, diagnostics,
            number("mSavedBatteryUsage")?.takeIf { it > 0 }
        )
    }

    fun hardware(context: Context): HardwareSnapshot {
        val memory = ActivityManager.MemoryInfo()
        context.getSystemService(ActivityManager::class.java).getMemoryInfo(memory)
        val storage = StatFs(context.filesDir.absolutePath)
        val soc = if (Build.VERSION.SDK_INT >= 31) listOf(Build.SOC_MANUFACTURER, Build.SOC_MODEL) else listOf(Build.HARDWARE)
        return HardwareSnapshot(listOf(
            "SoC" to soc.filter { it.isNotBlank() && !it.equals("unknown", true) }.joinToString(" ").ifBlank { Build.HARDWARE },
            "GPU" to (gpuRenderer() ?: "Not reported"),
            "Available CPU cores" to Runtime.getRuntime().availableProcessors().toString(),
            "CPU ABIs" to Build.SUPPORTED_ABIS.joinToString(),
            "RAM" to memoryText(context, memory.availMem, memory.totalMem),
            "Internal storage" to memoryText(context, storage.availableBytes, storage.totalBytes)
        ))
    }

    fun remoteHardware(context: Context, output: String): HardwareSnapshot {
        val values = fields(output)
        fun kb(text: String?) = text?.trim()?.substringBefore(' ')?.toLongOrNull()?.times(1024)
        val storage = output.lineSequence().map { it.trim().split(Regex("\\s+")) }
            .firstOrNull { it.size >= 6 && it.last() == "/data" }
        val soc = hardwareKeys.take(2).mapNotNull { values[it]?.takeIf(String::isNotBlank) }.joinToString(" ")
        return HardwareSnapshot(listOf(
            "SoC" to soc.ifBlank { values["ro.board.platform"].orEmpty() }.ifBlank { "Not reported" },
            "GPU" to (values["GLES"]?.split(',')?.getOrNull(1)?.trim() ?: "Not reported"),
            "Available CPU cores" to values["cores"].orEmpty().ifBlank { "Not reported" },
            "CPU ABIs" to values["ro.product.cpu.abilist"].orEmpty().ifBlank { "Not reported" },
            "RAM" to memoryText(context, kb(values["MemAvailable"]), kb(values["MemTotal"])),
            "Internal storage" to memoryText(context, kb(storage?.get(3)), kb(storage?.get(1)))
        ))
    }

    private fun fields(output: String) = output.lineSequence().map(String::trim)
        .filter { ':' in it }.associate { it.substringBefore(':').trim() to it.substringAfter(':').trim() }

    private fun memoryText(context: Context, free: Long?, total: Long?): String {
        val size = total?.takeIf { it > 0 }?.let { Formatter.formatFileSize(context, it) } ?: return "Not reported"
        val available = free?.takeIf { it >= 0 }?.let { Formatter.formatFileSize(context, it) }
        return if (available != null) "$available available · $size total" else "$size total"
    }

    private fun gpuRenderer(): String? = runCatching {
        val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        if (display == EGL14.EGL_NO_DISPLAY || !EGL14.eglInitialize(display, null, 0, null, 0)) return null
        var surface = EGL14.EGL_NO_SURFACE
        var context = EGL14.EGL_NO_CONTEXT
        try {
            val configs = arrayOfNulls<android.opengl.EGLConfig>(1)
            val count = IntArray(1)
            val attributes = intArrayOf(
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, EGL14.EGL_NONE
            )
            if (!EGL14.eglChooseConfig(display, attributes, 0, configs, 0, 1, count, 0) || count[0] == 0) return null
            val config = configs[0] ?: return null
            surface = EGL14.eglCreatePbufferSurface(display, config, intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0)
            context = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
            if (surface == EGL14.EGL_NO_SURFACE || context == EGL14.EGL_NO_CONTEXT || !EGL14.eglMakeCurrent(display, surface, surface, context)) return null
            GLES20.glGetString(GLES20.GL_RENDERER)
        } finally {
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            if (context != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, context)
            if (surface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, surface)
            EGL14.eglTerminate(display)
        }
    }.getOrNull()
}
