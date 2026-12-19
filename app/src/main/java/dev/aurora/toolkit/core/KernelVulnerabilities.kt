package dev.aurora.toolkit.core

import android.content.Context
import org.json.JSONObject

data class KernelVulnerabilityReport(
    val kernel: String,
    val matches: List<String>,
    val evaluated: Int,
    val total: Int,
    val catalogDate: String,
    val knownVersion: Boolean
) {
    val label: String
        get() = when {
            !knownVersion -> "Unknown"
            matches.isEmpty() -> "No match in checked catalog"
            else -> "Possible match (${matches.size} known CVEs)"
        }
}

internal object KernelVulnerabilities {
    private data class Version(val major: Int, val minor: Int, val patch: Int) : Comparable<Version> {
        override fun compareTo(other: Version) =
            compareValuesBy(this, other, Version::major, Version::minor, Version::patch)
    }

    private val numeric = Regex("""^(\d+)(?:\.(\d+))?(?:\.(\d+))?$""")
    private val release = Regex("""^(\d+\.\d+\.\d+)(?:[-+].*)?$""")

    private fun parse(value: String): Version? {
        val parts = numeric.matchEntire(value)?.groupValues ?: return null
        val major = parts[1].toIntOrNull() ?: return null
        val minor = parts[2].ifBlank { "0" }.toIntOrNull() ?: return null
        val patch = parts[3].ifBlank { "0" }.toIntOrNull() ?: return null
        return Version(major, minor, patch)
    }

    fun assess(context: Context, kernel: String): KernelVulnerabilityReport {
        val catalog = context.assets.open("kernel/known-exploited.json").bufferedReader().use { it.readText() }
        return assess(catalog, kernel)
    }

    internal fun assess(catalog: String, kernel: String): KernelVulnerabilityReport {
        val document = JSONObject(catalog)
        val entries = document.getJSONArray("entries")
        val version = if ("-rc" in kernel) null else release.matchEntire(kernel.trim())?.groupValues?.get(1)?.let(::parse)
        val matches = mutableListOf<String>()
        if (version != null) {
            repeat(entries.length()) { index ->
                val advisory = entries.getJSONObject(index)
                val rules = advisory.getJSONArray("rules")
                val matching = (0 until rules.length()).asSequence().map(rules::getJSONObject)
                    .firstOrNull { includes(it, version) }
                val affected = matching?.optString("status")?.let { it == "affected" }
                    ?: advisory.getBoolean("defaultAffected")
                if (affected) matches += advisory.getString("id")
            }
        }
        return KernelVulnerabilityReport(
            kernel, matches, entries.length(), document.getInt("totalKernelEntries"),
            document.getString("catalogDate"), version != null
        )
    }

    private fun includes(rule: JSONObject, version: Version): Boolean {
        val lower = parse(rule.getString("version")) ?: return false
        if (version < lower) return false
        val exclusive = rule.optString("lessThan")
        if (exclusive.isNotEmpty()) return parse(exclusive)?.let { version < it } == true
        val inclusive = rule.optString("lessThanOrEqual")
        return when {
            inclusive == "*" -> true
            inclusive.endsWith(".*") -> {
                val branch = parse(inclusive.removeSuffix(".*")) ?: return false
                version.major == branch.major && version.minor == branch.minor
            }
            inclusive.isNotEmpty() -> parse(inclusive)?.let { version <= it } == true
            else -> version == lower
        }
    }
}
