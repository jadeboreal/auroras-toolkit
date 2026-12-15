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

internal fun loadRemovalLevels(context: Context): Map<String, RemovalRisk> {
    val byName = RemovalRisk.entries.associateBy { it.label }
    return context.assets.open("debloat/removal-levels.tsv").bufferedReader().useLines { lines ->
        buildMap {
            lines.forEach { line ->
                val packageName = line.substringBefore('\t')
                val risk = byName[line.substringAfter('\t')]
                if (risk != null) put(packageName, risk)
            }
        }
    }
}

internal fun loadAppDescriptions(context: Context): Map<String, String> {
    val data = context.assets.open("debloat/descriptions.json").bufferedReader().use { JSONObject(it.readText()) }
    return data.keys().asSequence().associateWith { data.getString(it) }
}
