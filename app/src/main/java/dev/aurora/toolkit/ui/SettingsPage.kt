package dev.aurora.toolkit.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.aurora.toolkit.ToolkitViewModel
import dev.aurora.toolkit.core.BackendPreference
import dev.aurora.toolkit.core.Tool
import dev.aurora.toolkit.core.ToolSource
import dev.aurora.toolkit.data.Keys
import dev.aurora.toolkit.data.AppFont
import dev.aurora.toolkit.data.NavStyle
import dev.aurora.toolkit.data.SidebarSide
import dev.aurora.toolkit.data.NavPosition
import dev.aurora.toolkit.data.NavLayout
import dev.aurora.toolkit.data.ThemeName
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun SettingsPage(vm: ToolkitViewModel, onNavigate: (Page) -> Unit = {}) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val uriHandler = LocalUriHandler.current
    val confirm = rememberConfirmState()
    var pendingTool by remember { mutableStateOf<Tool?>(null) }

    val toolPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val tool = pendingTool
        if (uri != null && tool != null) vm.importTool(tool, uri)
    }

    val backend by vm.activeBackend.collectAsStateWithLifecycle()
    LaunchedEffect(backend) { vm.refreshTools() }

    PageColumn("Settings", "Customize the app") {
        GlassCard(title = "Appearance") {
            ChoiceRow(
                title = "App theme",
                options = ThemeName.values().toList(),
                selected = settings.theme,
                label = { it.label },
                onSelect = { vm.set(Keys.THEME, it.name) }
            )
            if (settings.theme == ThemeName.AUTOMATIC) {
                val activeTheme = LocalThemeName.current
                InfoRow("Active theme", if (activeTheme == ThemeName.AUTOMATIC) "Green" else activeTheme.label)
                if (settings.showDescriptions) Muted("Halloween in October through November 1, Christmas from December 1 to 26, and green the rest of the year.")
            }
            if (settings.theme.supportsCustomAccent) {
                AccentSettings(settings.accentColor, vm::setAccentColor)
                SwitchSetting(
                    "Old accent colors",
                    settings.oldAccentColors,
                    { vm.set(Keys.OLD_ACCENT_COLORS, it) },
                    description = "Use the previous tinted accent colors."
                )
            }
            val squareCorners = LocalThemeName.current.usesSquareCorners
            val deviceCorners = LocalDeviceCorners.current
            val locale = LocalConfiguration.current.locales[0] ?: Locale.getDefault()
            val detectedRadius = remember(deviceCorners, locale) { cornerRadiusText(deviceCorners, locale) }
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SwitchSetting(
                    title = "Match device roundness",
                    checked = settings.matchDeviceRoundness && !squareCorners,
                    onChange = { vm.set(Keys.MATCH_DEVICE_ROUNDNESS, it) },
                    description = if (squareCorners) "This theme uses square corners."
                        else "Use the screen’s corner shapes when Android reports them.",
                    enabled = !squareCorners
                )
                InfoRow("Detected corner radius", detectedRadius)
            }
            if (!squareCorners && settings.theme != ThemeName.MATERIAL_EXPRESSIVE) {
                if (!settings.matchDeviceRoundness || deviceCorners == null) {
                    SliderSetting(
                        title = "Roundness",
                        valueText = "${settings.roundness.roundToInt()} dp",
                        value = settings.roundness,
                        range = 0f..28f
                    ) { vm.set(Keys.ROUNDNESS, it) }
                }
                SliderSetting(
                    title = "Card opacity",
                    valueText = "${(settings.cardOpacity * 100).roundToInt()}%",
                    value = settings.cardOpacity,
                    range = 0.2f..1f
                ) { vm.set(Keys.CARD_OPACITY, it) }
            }
            LauncherIconSettings(vm)
            ChoiceRow(
                title = "Tab Bar style",
                options = NavStyle.values().toList(),
                selected = settings.navStyle,
                label = { it.label },
                onSelect = { vm.set(Keys.NAV_STYLE, it.name) }
            )
            ChoiceRow(
                title = "Tab Bar position",
                options = NavPosition.values().toList(),
                selected = settings.navPosition,
                label = { it.label },
                onSelect = { vm.set(Keys.NAV_POSITION, it.name) }
            )
            ChoiceRow(
                title = "Sidebar side",
                options = SidebarSide.entries,
                selected = settings.sidebarSide,
                label = { it.label },
                onSelect = { vm.set(Keys.SIDEBAR_SIDE, it.name) }
            )
            ChoiceRow(
                title = "Tab bar layout",
                options = NavLayout.entries,
                selected = settings.navLayout,
                label = { it.label },
                onSelect = { vm.set(Keys.NAV_LAYOUT, it.name) }
            )
            if (settings.navLayout == NavLayout.COMPACT) {
                CompactNavigationSettings(settings.compactNavigation) { vm.set(Keys.COMPACT_NAVIGATION, it) }
            }
            SwitchSetting(
                title = "Automatically hide sidebar / tab bar",
                description = "Open navigation using the menu icon at its selected edge.",
                checked = settings.autoHideNavigation,
                onChange = { vm.set(Keys.AUTO_HIDE_NAVIGATION, it) }
            )
            SwitchSetting("Interface animations", settings.animations, { vm.set(Keys.ANIMATIONS, it) })
            SwitchSetting(
                title = "Show descriptions",
                description = "Hints under tools and actions",
                checked = settings.showDescriptions,
                onChange = { vm.set(Keys.SHOW_DESCRIPTIONS, it) }
            )
            SwitchSetting(
                title = "Hide IMEI",
                description = "Mask IMEI numbers across the app",
                checked = settings.hideImei,
                onChange = { vm.set(Keys.HIDE_IMEI, it) }
            )
        }

        WidgetSettings()

        GlassCard(title = "Toolkit font") {
            ChoiceRow("Font family", AppFont.entries, settings.appFont, { it.label }) { vm.set(Keys.APP_FONT, it.name) }
            SwitchSetting("Bold Toolkit text", settings.boldText, { vm.set(Keys.BOLD_TEXT, it) })
            Text("The quick brown fox jumps over the lazy dog.", style = MaterialTheme.typography.bodyLarge)
        }

        WallpaperSettings(vm, settings)

        GlassCard(title = "Access") {
            ChoiceRow(
                title = "Run commands with",
                options = BackendPreference.values().toList(),
                selected = settings.backend,
                label = { it.label },
                onSelect = { vm.set(Keys.BACKEND, it.name) }
            )
            SwitchSetting(
                title = "Confirm risky actions",
                description = "Ask before flashing, rebooting and shutting down",
                checked = settings.confirmDangerous,
                onChange = { vm.set(Keys.CONFIRM, it) }
            )
        }

        GlassCard(title = "Flashing") {
            SwitchSetting("Reboot after flashing", settings.rebootAfterFlash, { vm.set(Keys.REBOOT_AFTER_FLASH, it) })
            SwitchSetting("Validate firmware", settings.validateBinaries, { vm.set(Keys.VALIDATE, it) })
            SwitchSetting("Keep screen on while flashing", settings.keepAwakeWhileFlashing, { vm.set(Keys.KEEP_AWAKE, it) })
        }

        GlassCard(title = "Terminal and logs") {
            SliderSetting(
                title = "Font size",
                valueText = "${settings.terminalFontSize} sp",
                value = settings.terminalFontSize.toFloat(),
                range = 10f..20f,
                steps = 9
            ) { vm.set(Keys.TERM_FONT, it.roundToInt()) }
            SliderSetting(
                title = "Lines kept in terminal",
                valueText = "${settings.terminalMaxLines}",
                value = settings.terminalMaxLines.toFloat(),
                range = 200f..5000f
            ) { vm.set(Keys.TERM_LINES, (it / 100f).roundToInt() * 100) }
        }

        GlassCard(title = "Binaries") {
            Muted("Android 11 or newer can use the built-in tools on ARM64, ARM32, x86 and x86-64. A compatible import takes precedence for the active backend.")
            if (backend == null) Muted("Grant root or Shizuku access to check or replace tools.")
            vm.toolError?.let { Muted(it) }
            Tool.values().forEach { tool ->
                val source = vm.toolStatus[tool]
                val imported = source == ToolSource.IMPORTED
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(tool.label)
                            if (settings.showDescriptions) Muted(tool.purpose)
                        }
                        Spacer(Modifier.width(8.dp))
                        StatusBadge(source?.label ?: "Unavailable", if (source == ToolSource.IMPORTED || source == ToolSource.BUNDLED) Tone.GOOD else Tone.NEUTRAL)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SiteButton(
                            text = if (imported) "Replace import" else "Import override",
                            onClick = {
                                pendingTool = tool
                                toolPicker.launch(arrayOf("*/*"))
                            },
                            enabled = backend != null && !vm.toolBusy
                        )
                        SiteButton("Remove", { vm.removeTool(tool) }, enabled = imported && !vm.toolBusy)
                    }
                }
            }
        }

        GlassCard(title = "About & Updates") {
            InfoRow("Toolkit version", CURRENT_APP_VERSION)
            SiteButton(
                text = "Software update",
                onClick = { onNavigate(Page.SOFTWARE_UPDATE) },
                modifier = Modifier.fillMaxWidth()
            )
            SiteButton(
                text = "Changelog",
                onClick = { vm.openChangelog(fullHistory = true) },
                modifier = Modifier.fillMaxWidth()
            )
            SiteButton(
                text = "View source code",
                onClick = { uriHandler.openUri("https://github.com/jadeboreal/auroras-toolkit") },
                modifier = Modifier.fillMaxWidth()
            )
        }

        CreditsCard()

        GlassCard(title = "Reset") {
            SiteButton(
                text = "Reset all settings",
                onClick = {
                    confirm.ask(
                        enabled = true,
                        title = "Reset all settings?",
                        message = "Theme, wallpaper and every option return to their defaults. Imported binaries are kept for the current backend.",
                        confirmText = "Reset",
                        action = vm::resetSettings
                    )
                },
                danger = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
    ConfirmHost(confirm)
}

private fun cornerRadiusText(corners: Corners?, locale: Locale): String {
    if (corners == null) return "Unavailable"
    val number = NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 1 }
    fun dp(radius: Dp) = "${number.format(radius.value)} dp"
    val (topLeft, topRight, bottomRight, bottomLeft) = corners
    return when {
        topLeft == topRight && topLeft == bottomLeft && topLeft == bottomRight -> dp(topLeft)
        topLeft == topRight && bottomLeft == bottomRight -> "Top ${dp(topLeft)}\nBottom ${dp(bottomLeft)}"
        else -> "Top left ${dp(topLeft)}\nTop right ${dp(topRight)}\n" +
            "Bottom left ${dp(bottomLeft)}\nBottom right ${dp(bottomRight)}"
    }
}

@Composable
private fun CreditsCard() {
    val links = LocalUriHandler.current
    var expanded by rememberSaveable { mutableStateOf(true) }
    GlassCard(title = "Credits") {
        Text("jadeboreal", style = MaterialTheme.typography.titleSmall)
        Muted("Toolkit creator and maintainer")
        SiteButton("Check website", { links.openUri("https://jadeboreal.github.io") })
        SiteButton(if (expanded) "Hide dependencies" else "View dependencies", { expanded = !expanded })
        if (expanded) {
            Credit("AndroidX and Jetpack Compose", "Google and Android Open Source Project contributors · Activity, Core, Lifecycle, DataStore and Compose.", "https://android.googlesource.com/platform/frameworks/support", links::openUri)
            Credit("Kotlin and coroutines", "JetBrains and contributors.", "https://kotlinlang.org/", links::openUri)
            Credit("Coil", "Coil contributors · image loading.", "https://github.com/coil-kt/coil", links::openUri)
            Credit("Shizuku", "RikkaApps and contributors · Android shell access.", "https://github.com/RikkaApps/Shizuku", links::openUri)
            Credit("Shizuku Next", "rushiranpise, thedjchi, RikkaApps and contributors · embedded service and API.", "https://github.com/rushiranpise/Shizuku-Next", links::openUri)
            Credit("LibADB Android", "Muntashir Al-Islam and contributors · direct wireless pairing.", "https://github.com/MuntashirAkon/libadb-android", links::openUri)
            Credit("scrcpy", "Genymobile and contributors · screen mirroring.", "https://github.com/Genymobile/scrcpy", links::openUri)
            Credit("UAD Next Generation", "Universal Debloater Alliance and contributors · package descriptions and removal recommendations.", "https://github.com/Universal-Debloater-Alliance/universal-android-debloater-next-generation", links::openUri)
            Credit("adb and fastboot", "Android Open Source Project and lzhiyong’s Android SDK Tools build.", "https://github.com/lzhiyong/android-sdk-tools", links::openUri)
            Credit("Odin4", "Llucs and contributors · Samsung Download mode, with libusb, Crypto++ and LZ4.", "https://github.com/Llucs/odin4", links::openUri)
            Credit("Apktool", "iBotPeaches and contributors · APK build tooling.", "https://github.com/iBotPeaches/Apktool", links::openUri)
        }
    }
}

@Composable
private fun Credit(name: String, description: String, url: String, open: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(name, style = MaterialTheme.typography.titleSmall, preserveCase = true)
        Muted(description)
        SiteButton("Project source", { open(url) })
    }
}
