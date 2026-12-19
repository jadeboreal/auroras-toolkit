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
    val samsungUsage: Long?,
    val referenceCapacityMicroAh: Long?
)

data class HardwareSnapshot(
    val processor: ProcessorInfo?,
    val clocks: CpuClocks,
    val availableCores: Int?,
    val primaryAbi: String?,
    val rows: List<Pair<String, String>>
)

data class Capacity(val available: Long?, val total: Long) {
    fun display(context: Context): String {
        val size = Formatter.formatFileSize(context, total)
        val free = available?.let { Formatter.formatFileSize(context, it) }
        return if (free != null) "$free available · $size total" else "$size total"
    }

    fun compact(context: Context): String {
        val size = Formatter.formatShortFileSize(context, total)
        val free = available?.let { Formatter.formatShortFileSize(context, it) }
        return if (free != null) "$free / $size free" else "$size total"
    }
}

data class SystemReadings(val ram: Capacity?, val storage: Capacity?, val socTemperature: Float?)

object DeviceTelemetry {
    private const val supplyPath = "/sys/class/power_supply"
    private val batterySupplies = listOf("battery", "bms", "fuelgauge", "sec-fuelgauge")
    private val batteryFiles = listOf(
        "charge_full", "charge_full_design", "charge_counter", "current_now", "current_avg",
        "cycle_count", "batt_asoc", "battery_asoc", "capacity_soh", "soh", "technology"
    )
    private val hardwareKeys = listOf("ro.soc.manufacturer", "ro.soc.model", "ro.board.platform", "ro.product.cpu.abilist")

    val batteryCommand = "dumpsys -t 3 android.hardware.health.IHealth/default 2>/dev/null; dumpsys -t 3 battery; printf 'toolkit.battery.model: '; getprop ro.product.model; " + batteryFiles.joinToString(" ") { key ->
        val paths = batterySupplies.joinToString(" ") { "$supplyPath/$it/$key" }
        "for node in $paths; do value=\$(cat \"\$node\" 2>/dev/null) || continue; " +
            "[ -n \"\$value\" ] || continue; printf '$key: %s\\n' \"\$value\"; break; done;"
    } + " dumpsys -t 3 batterystats | grep -m 8 -Ei 'last learned battery capacity:|estimated battery capacity:'; true"
    val hardwareCommand = hardwareKeys.joinToString(" ") { key ->
        "printf '$key: '; getprop $key;"
    } + " printf 'cores: '; nproc; head -n 5 /proc/meminfo; dumpsys -t 3 SurfaceFlinger | grep -m 1 '^GLES:'; df -k /data; " +
        CpuClocks.command + "; " + ChipTemperature.command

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
        val dump = diagnosticDump?.let(::batteryFields).orEmpty()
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
            value(BatteryManager.EXTRA_CYCLE_COUNT), combined + ("toolkit.battery.model" to Build.MODEL),
            if (dump["level"] != null) "BatteryManager, Android Health, battery diagnostics and readable fuel-gauge files"
            else "BatteryManager and readable fuel-gauge files")
    }

    fun hasBatteryDiagnostics(output: String) = fields(output)["level"]?.toIntOrNull() != null

    @JvmOverloads
    fun remoteBattery(output: String, sourceLabel: String = "ADB shell"): BatterySnapshot {
        val fields = batteryFields(output)
        fun number(key: String) = fields[key]?.toIntOrNull()
        val source = listOf("AC", "USB", "Wireless", "Dock").firstOrNull { fields["$it powered"] == "true" }
        return snapshot(number("level"), number("scale"), number("health"), number("temperature"),
            number("voltage"), number("status"), source,
            number("cycle count") ?: number("cycleCount") ?: number("mBatteryCycleCount"), fields,
            "$sourceLabel battery diagnostics, Android Health and readable fuel-gauge files")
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
        val full = listOf("charge_full", "batteryFullChargeUah", "Full charge").firstNotNullOfOrNull { number(it)?.takeIf { n -> n > 0 } }
            ?: number("Last learned battery capacity")?.takeIf { it in 1..100_000 }?.times(1000)
        val design = listOf("charge_full_design", "batteryFullChargeDesignCapacityUah").firstNotNullOfOrNull { number(it)?.takeIf { n -> n > 0 } }
        val samsung = percent("mSavedBatteryAsoc", "mBatteryAsoc")
        val gauge = percent("batt_asoc", "battery_asoc", "capacity_soh", "soh")
        val androidHealth = percent("batteryStateOfHealth")
        // Samsung lists 4000 mAh typical for model SM-S931B. A model reference is not a
        // measured design capacity and is never used to report a cycle count.
        val modelReference = when (fields["toolkit.battery.model"]?.substringBefore('/')) {
            "SM-S931B" -> 4_000_000L
            else -> null
        }
        val profile = number("Estimated battery capacity")?.takeIf { it in 100..100_000 }?.times(1000)
        val reference = if (design == null) modelReference ?: profile else null
        val comparisonCapacity = design ?: reference
        val estimated = if (full != null && comparisonCapacity != null) {
            (100.0 * full / comparisonCapacity).roundToInt().takeIf { it in 1..115 }?.coerceAtMost(100)
        } else null
        val kernelCycles = listOf("cycle_count", "batteryCycleCount", "mBatteryCycleCount", "cycle count", "cycleCount")
            .firstNotNullOfOrNull { key -> number(key)?.takeIf { it in 1..Int.MAX_VALUE.toLong() } }?.toInt()
        val reportedCycles = kernelCycles ?: cycles?.takeIf { it > 0 }
        val retention = samsung ?: gauge ?: androidHealth ?: estimated
        val healthSource = when {
            samsung != null -> "Samsung battery diagnostics"
            gauge != null -> "Fuel gauge"
            androidHealth != null -> "Android Health service"
            estimated != null && design != null -> "Full charge ÷ design capacity"
            estimated != null && modelReference != null -> "Full charge ÷ Samsung’s typical capacity"
            estimated != null -> "Full charge ÷ Android’s battery profile estimate"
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
            number("current_now", "current now")?.takeIf { it in -30_000_000..30_000_000 },
            number("current_avg", "current avg")?.takeIf { it in -30_000_000..30_000_000 },
            fields["technology"]?.takeIf(String::isNotBlank), healthSource, diagnostics,
            number("mSavedBatteryUsage")?.takeIf { it > 0 }, reference
        )
    }

    fun systemReadings(context: Context, readTemperature: Boolean = true): SystemReadings {
        val memory = ActivityManager.MemoryInfo()
        val ram = context.getSystemService(ActivityManager::class.java)?.let {
            it.getMemoryInfo(memory)
            capacity(memory.availMem, memory.totalMem)
        }
        val storage = runCatching { StatFs(context.filesDir.absolutePath) }.getOrNull()
        return SystemReadings(ram, storage?.let { capacity(it.availableBytes, it.totalBytes) },
            if (readTemperature) ChipTemperature.local() else null)
    }

    fun hardware(context: Context, temperature: Float?, clocks: CpuClocks): HardwareSnapshot {
        val reportedModel = if (Build.VERSION.SDK_INT >= 31) Build.SOC_MODEL else null
        val manufacturer = if (Build.VERSION.SDK_INT >= 31) Build.SOC_MANUFACTURER else null
        val soc = listOfNotNull(manufacturer, reportedModel)
            .filter { it.isNotBlank() && !it.equals("unknown", true) }.joinToString(" ").ifBlank { Build.HARDWARE }
        val processor = ProcessorCatalog.identify(reportedModel, Build.BOARD, Build.HARDWARE)
        val readings = systemReadings(context, readTemperature = false)
        val cores = Runtime.getRuntime().availableProcessors()
        val abis = Build.SUPPORTED_ABIS
        return HardwareSnapshot(processor, clocks, cores, abis.firstOrNull(), listOf(
            "CPU" to (processor?.name ?: "not reported"),
            "SoC" to soc,
            "SoC temperature" to temperatureText(temperature),
            "GPU" to (gpuRenderer() ?: "not reported"),
            "Available CPU cores" to cores.toString(),
            "CPU ABIs" to abis.joinToString(),
            "RAM" to (readings.ram?.display(context) ?: "not reported"),
            "Internal storage" to (readings.storage?.display(context) ?: "not reported")
        ))
    }

    fun remoteHardware(context: Context, output: String): HardwareSnapshot {
        val values = fields(output)
        fun kb(text: String?) = text?.trim()?.substringBefore(' ')?.toLongOrNull()?.times(1024)
        val storage = output.lineSequence().map { it.trim().split(Regex("\\s+")) }
            .firstOrNull { it.size >= 6 && it.last() == "/data" }
        val soc = hardwareKeys.take(2).mapNotNull { values[it]?.takeIf(String::isNotBlank) }.joinToString(" ")
        val processor = ProcessorCatalog.identify(values["ro.soc.model"], values["ro.board.platform"])
        val cores = values["cores"]?.toIntOrNull()?.takeIf { it > 0 }
        val abis = values["ro.product.cpu.abilist"].orEmpty()
        return HardwareSnapshot(processor, CpuClocks.fromDiagnostics(output), cores,
            abis.substringBefore(',').takeIf(String::isNotBlank), listOf(
            "CPU" to (processor?.name ?: "not reported"),
            "SoC" to soc.ifBlank { values["ro.board.platform"].orEmpty() }.ifBlank { "not reported" },
            "SoC temperature" to temperatureText(ChipTemperature.fromDiagnostics(output)),
            "GPU" to (values["GLES"]?.split(',')?.getOrNull(1)?.trim() ?: "not reported"),
            "Available CPU cores" to (cores?.toString() ?: "not reported"),
            "CPU ABIs" to abis.ifBlank { "not reported" },
            "RAM" to (capacity(kb(values["MemAvailable"]), kb(values["MemTotal"]))?.display(context) ?: "not reported"),
            "Internal storage" to (capacity(kb(storage?.get(3)), kb(storage?.get(1)))?.display(context) ?: "not reported")
        ))
    }

    private val inlineBatteryField = Regex(
        """\b(mSavedBatteryAsoc|mBatteryAsoc|mSavedBatteryUsage|mBatteryCycleCount|batteryFullChargeUah|batteryFullChargeDesignCapacityUah|batteryCycleCount|batteryStateOfHealth)\s*[:=]\s*(?:\[\s*)?(-?\d+)\b"""
    )

    private fun batteryFields(output: String): Map<String, String> =
        fields(output) + inlineBatteryField.findAll(output).associate { it.groupValues[1] to it.groupValues[2] }

    private fun fields(output: String) = output.lineSequence().map(String::trim)
        .filter { ':' in it }.associate { it.substringBefore(':').trim() to it.substringAfter(':').trim() }

    private fun capacity(available: Long?, total: Long?): Capacity? =
        total?.takeIf { it > 0 }?.let { Capacity(available?.takeIf { free -> free in 0..it }, it) }

    fun temperatureText(value: Float?): String =
        value?.let { String.format(java.util.Locale.getDefault(), "%.1f °C", it) } ?: "not reported"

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
