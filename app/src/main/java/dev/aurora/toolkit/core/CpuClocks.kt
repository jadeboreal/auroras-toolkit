package dev.aurora.toolkit.core

import java.io.File
import java.util.Locale

data class CpuClocks(val minKHz: Int? = null, val maxKHz: Int? = null, val sampledKHz: Int? = null) {
    val complete: Boolean get() = minKHz != null && maxKHz != null && sampledKHz != null

    fun withFallback(fallback: CpuClocks) =
        CpuClocks(minKHz ?: fallback.minKHz, maxKHz ?: fallback.maxKHz, sampledKHz ?: fallback.sampledKHz)

    companion object {
        private const val policyDirectory = "/sys/devices/system/cpu/cpufreq"
        private const val marker = "toolkit-cpu-clocks:"
        private val files = listOf("cpuinfo_min_freq", "cpuinfo_max_freq", "scaling_cur_freq")

        val command = """
            for policy in $policyDirectory/policy[0-9]*; do
                [ -d "${'$'}policy" ] || continue
                printf '$marker'
                for metric in ${files.joinToString(" ")}; do
                    value=$(cat "${'$'}policy/${'$'}metric" 2>/dev/null) || value=-
                    printf ' %s' "${'$'}value"
                done
                printf '\n'
            done
        """.trimIndent() + "\ntrue"

        fun local(): CpuClocks {
            val policies = File(policyDirectory).listFiles { file ->
                file.name.startsWith("policy") && file.name.drop(6).toIntOrNull() != null
            }.orEmpty()
            return summarize(policies.asSequence().map { policy ->
                files.map { file ->
                    runCatching { File(policy, file).bufferedReader().use { it.readLine() } }
                        .getOrNull().orEmpty().trim()
                }
            })
        }

        fun fromDiagnostics(output: String): CpuClocks = summarize(
            output.lineSequence().filter { it.startsWith(marker) }
                .map { it.removePrefix(marker).trim().split(Regex("\\s+")) }
                .filter { it.size == files.size }
        )

        private fun summarize(policies: Sequence<List<String>>): CpuClocks {
            var minKHz: Int? = null
            var maxKHz: Int? = null
            var sampledKHz: Int? = null
            fun clock(value: String) = value.toIntOrNull()?.takeIf { it in 1..20_000_000 }
            for ((minimum, maximum, sampled) in policies) {
                clock(minimum)?.let { minKHz = minOf(minKHz ?: it, it) }
                clock(maximum)?.let { maxKHz = maxOf(maxKHz ?: it, it) }
                clock(sampled)?.let { sampledKHz = maxOf(sampledKHz ?: it, it) }
            }
            return CpuClocks(minKHz, maxKHz, sampledKHz)
        }

        fun ghz(kHz: Int): String = String.format(Locale.getDefault(), "%.2f GHz", kHz / 1_000_000.0)
    }
}
