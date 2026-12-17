package dev.aurora.toolkit.data

import android.content.Context
import org.json.JSONObject

enum class RemovalRisk(val label: String) {
    RECOMMENDED("Recommended"),
    ADVANCED("Advanced"),
    EXPERT("Expert"),
    UNSAFE("Unsafe"),
    UNLISTED("Unlisted")
}

enum class PackageCategory(val catalogName: String, val label: String) {
    OEM("Oem", "Manufacturer"),
    GOOGLE("Google", "Google"),
    AOSP("Aosp", "Android (AOSP)"),
    CARRIER("Carrier", "Carrier"),
    MISC("Misc", "Miscellaneous")
}

internal data class PackageRating(val risk: RemovalRisk, val category: PackageCategory?)

internal fun loadPackageRatings(context: Context): Map<String, PackageRating> {
    val risks = RemovalRisk.entries.associateBy { it.label }
    val categories = PackageCategory.entries.associateBy { it.catalogName }
    return context.assets.open("debloat/removal-levels.tsv").bufferedReader().useLines { lines ->
        buildMap {
            lines.forEach { line ->
                val fields = line.split('\t', limit = 3)
                val risk = risks[fields.getOrNull(1)] ?: return@forEach
                put(fields[0], PackageRating(risk, categories[fields.getOrNull(2)]))
            }
        }
    }
}

internal fun loadAppDescriptions(context: Context): Map<String, String> {
    val data = context.assets.open("debloat/descriptions.json").bufferedReader().use { JSONObject(it.readText()) }
    return data.keys().asSequence().associateWith { data.getString(it) }
}
