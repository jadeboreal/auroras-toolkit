package dev.aurora.toolkit.core

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import dev.aurora.toolkit.R

enum class LauncherIcon(val label: String, val drawable: Int, private val suffix: String) {
    AURORA("Aurora", R.mipmap.ic_launcher, "Aurora"),
    OCEAN("Ocean", R.mipmap.ic_launcher_ocean, "Ocean"),
    VIOLET("Violet", R.mipmap.ic_launcher_violet, "Violet"),
    TERMINAL("Terminal", R.mipmap.ic_launcher_terminal, "Terminal"),
    SUNSET("Sunset", R.mipmap.ic_launcher_sunset, "Sunset"),
    MINT("Mint", R.mipmap.ic_launcher_mint, "Mint");

    private fun component(context: Context) =
        ComponentName(context.packageName, "dev.aurora.toolkit.Launcher$suffix")

    private fun enabled(context: Context): Boolean =
        when (context.packageManager.getComponentEnabledSetting(component(context))) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
            PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> this == AURORA
            else -> false
        }

    companion object {
        fun current(context: Context): LauncherIcon = entries.firstOrNull { it.enabled(context) } ?: AURORA

        fun apply(context: Context, selected: LauncherIcon) {
            val manager = context.packageManager
            val flags = PackageManager.DONT_KILL_APP
            fun state(icon: LauncherIcon) = if (icon == selected) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            } else {
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            }
            if (Build.VERSION.SDK_INT >= 33) {
                manager.setComponentEnabledSettings(entries.map { icon ->
                    PackageManager.ComponentEnabledSetting(icon.component(context), state(icon), flags)
                })
            } else {
                // Ensure that the launcher always has an enabled entry, even on older Android versions.
                manager.setComponentEnabledSetting(selected.component(context), state(selected), flags)
                entries.filter { it != selected }.forEach { icon ->
                    manager.setComponentEnabledSetting(icon.component(context), state(icon), flags)
                }
            }
        }
    }
}
