package dev.aurora.toolkit.core

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Typeface

internal data class GalaxyFont(val packageName: String, val label: String)

internal object GalaxyFonts {
    private const val PREFIX = "com.monotype.android.font."

    @Suppress("DEPRECATION")
    fun installed(context: Context): List<GalaxyFont> {
        val manager = context.packageManager
        return manager.getInstalledApplications(PackageManager.MATCH_DISABLED_COMPONENTS)
            .asSequence().filter { it.packageName.startsWith(PREFIX) }
            .map { GalaxyFont(it.packageName, manager.getApplicationLabel(it).toString().trim().ifBlank { it.packageName }) }
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })
            .toList()
    }

    fun typeface(context: Context, packageName: String): Typeface? {
        if (!packageName.startsWith(PREFIX)) return null
        return runCatching {
            val resources = context.packageManager.getResourcesForApplication(packageName)
            val assets = resources.assets
            val font = assets.list("fonts").orEmpty().firstOrNull {
                it.endsWith(".ttf", true) || it.endsWith(".otf", true)
            }
            font?.let { Typeface.createFromAsset(assets, "fonts/$it") }
        }.getOrNull()
    }
}
