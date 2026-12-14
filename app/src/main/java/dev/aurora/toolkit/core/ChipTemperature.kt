package dev.aurora.toolkit.core

import java.io.File
import java.util.Locale

internal object ChipTemperature {
    private val readings = Regex("""Temperature\{mValue=([-+]?\d+(?:\.\d+)?),\s*mType=0(?:,|\})""")
    private val zoneName = Regex("""(?:cpu(?:ss)?|soc|cluster|ap-therm)(?:$|[-_0-9]).*""")

    const val command = "dumpsys -t 2 thermalservice 2>/dev/null; " +
        "for zone in /sys/class/thermal/thermal_zone*; do " +
        "type=\$(cat \"\$zone/type\" 2>/dev/null) || continue; " +
        "temp=\$(cat \"\$zone/temp\" 2>/dev/null) || continue; " +
        "printf 'toolkit_thermal:%s=%s\\n' \"\$type\" \"\$temp\"; done; true"

    fun local(): Float? = File("/sys/class/thermal").listFiles().orEmpty().asSequence()
        .filter { it.name.startsWith("thermal_zone") }
        .mapNotNull { zone ->
            try {
                val type = File(zone, "type").readText().trim()
                if (!isChipZone(type)) null else millidegrees(File(zone, "temp").readText().trim())
            } catch (_: java.io.IOException) {
                null
            } catch (_: SecurityException) {
                null
            }
        }
        .maxOrNull()

    fun fromDiagnostics(output: String): Float? {
        val service = readings.findAll(output).mapNotNull { it.groupValues[1].toFloatOrNull()?.takeIf(::plausible) }
        val kernel = output.lineSequence().filter { it.startsWith("toolkit_thermal:") }.mapNotNull {
            val field = it.removePrefix("toolkit_thermal:")
            if (isChipZone(field.substringBefore('='))) millidegrees(field.substringAfter('=', "")) else null
        }
        return (service + kernel).maxOrNull()
    }

    private fun isChipZone(name: String) = zoneName.matches(name.lowercase(Locale.ROOT))
    private fun millidegrees(value: String) = value.toFloatOrNull()?.div(1000f)?.takeIf(::plausible)
    private fun plausible(value: Float) = value in 5f..150f
}
