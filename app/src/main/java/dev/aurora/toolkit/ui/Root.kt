package dev.aurora.toolkit.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import dev.aurora.toolkit.data.NavLayout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.aurora.toolkit.BuildConfig
import dev.aurora.toolkit.ToolkitViewModel
import dev.aurora.toolkit.data.NavStyle
import dev.aurora.toolkit.data.ThemeName
import dev.aurora.toolkit.data.NavPosition

enum class Page(val title: String, val emoji: String, val description: String, val tool: Boolean) {
    HOME("Home", "🏠", "Access and connected phones", false),
    DEVICE("Device", "🔍", "See hardware, root and Knox on the selected phone", true),
    BATTERY("Battery", "🔋", "See charge, health, cycles and temperature", true),
    APPS("Apps", "▦", "Open apps and review removal risk", true),
    IMEI("IMEI Check", "🪪", "Check FRP, iCloud lock, blacklist status and model via IMEI", true),
    FLASH("Flash", "⚡", "Flash Samsung firmware to a phone in Download mode with odin4", true),
    INSTALL("Install", "📦", "Install one or many APKs, or a split set", true),
    POWER("Power", "🔌", "Reboot, recovery, Download mode, bootloader and shutdown", true),
    MIRROR("Mirror", "▣", "Watch a connected phone with scrcpy", true),
    VERIFY("Verify file", "✓", "Calculate and compare a SHA-256 checksum", true),
    FONT("Font", "🔤", "Change system font family, size, and weight", true),
    SCREENTEST("Screen Test", "📱", "Test screen touch response, stuck pixels and burn-in", true),
    WATEREJECT("Water Eject", "💧", "Eject water from speakers using 165Hz sound waves & haptics", true),
    TERMINAL("Terminal", "💻", "Run shell and adb commands", true),
    SETTINGS("Settings", "⚙️", "Customize the app", false),
    SOFTWARE_UPDATE("Software Update", "📲", "Check for or install Toolkit updates", false),
    APP_MANAGER("Debloat & App Manager", "▦", "Manage installed apps", false),
    APP_LAUNCHER("App Launcher", "▦", "Find and launch apps", false);

    val inTabs get() = this != SOFTWARE_UPDATE && this != APP_MANAGER && this != APP_LAUNCHER
}

const val CURRENT_APP_VERSION = BuildConfig.VERSION_NAME

@Composable
private fun ChangelogDialog(fullHistory: Boolean, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurface,
        shape = shape(),
        title = { Text(if (fullHistory) "Toolkit changelog" else "What's new in Toolkit") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Toolkit $CURRENT_APP_VERSION", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = LocalPalette.current.link)
                    Text("• Moved cropped processor artwork to the left of the chip name, clock range, core count and architecture. The card shows the fastest clock at refresh when available.")
                    Text("• Added expandable package descriptions from the debloat catalog and from Android when available.")
                    Text("• App Manager and App Launcher fill the screen behind the system bars while keeping the controls clear of them.")
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Toolkit v2.3-beta.3", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = LocalPalette.current.link)
                    Text("• Added Settings → Credits for jadeboreal and the projects Toolkit uses.")
                    Text("• Added Android-native adb, fastboot and odin4 for ARM64 phones on Android 11 or newer.")
                    Text("• Isolated tool storage by backend and fixed command failure reporting and temporary file cleanup.")
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Toolkit v2.3-beta.2", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = LocalPalette.current.link)
                    Text("• Tabs fit available width. Classic scrolls on overflow, while Fit All and Compact shrink.")
                    Text("• Updated widget designs and moved widget controls to Settings.")
                    Text("• App Manager can select all matching apps in a category. Bulk removal asks for confirmation.")
                    Text("• Install accepts APK, ATK, APKM, compatible APKS, and APK-only XAPK and ZIP bundles.")
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Toolkit v2.3-beta.1", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = LocalPalette.current.link)
                    Text("• Tablet gutters scroll and the tab bar spans the available width.")
                    Text("• Widgets can show SoC temperature, internal storage, and available RAM.")
                    Text("• Device shows your processor name and a manufacturer product image when available.")
                }
                if (fullHistory) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Toolkit v2.2", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = LocalPalette.current.link)
                        Text("• Added automatic seasonal themes with Halloween, Christmas, and Aurora palettes.")
                        Text("• Updated adjustable themes to use 14 dp corners by default.")
                        Text("• Switched interface and widget labels to lowercase.")
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Toolkit v2.1", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = LocalPalette.current.link)
                        Text("• Fixed the clipped uninstall button and kept it visible while scrolling or searching apps.")
                        Text("• Restored Single-Line (Fit All) and kept the More menu in a separate Compact layout.")
                        Text("• Battery checks use Android readings, fuel-gauge files and authorized diagnostics, including Samsung battery health when available.")
                        Text("• Added battery current, remaining charge, chemistry and source details. Unavailable cycle data no longer appears as zero.")
                        Text("• Moved Toolkit font family and bold controls to Settings. The Font page controls system size and bold and lists supported system font families.")
                        Text("• Added transitions to Software Update and other pages, animated tab selection and buttons, and smoothed list and card changes.")
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Toolkit v2.0.1", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = LocalPalette.current.link)
                        Text("• Renamed the app to Toolkit. Updated the Aurora theme and reduced the adaptive launcher icon artwork.")
                        Text("• Added a Battery tab and customizable battery widgets for Toolkit Home and the Android launcher.")
                        Text("• Device shows the SoC, GPU, RAM, storage, CPU cores and supported ABIs for the selected phone.")
                        Text("• Added an Apps tab with a launcher and shared filters and tags for removal risk and system apps.")
                        Text("• Added scrcpy mirroring and a SHA-256 file checker.")
                        Text("• Software Update uses signed .atk files from GitHub or a local file. Newer releases open Android’s installer after validation. Older files require confirmation.")
                        Text("• Removed the Google Drive update source. Grouped binary detection and reduced repeated ADB scans.")
                        Text("• This prompt shows only the current update. Settings keeps the full changelog.")
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("v1.2", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = LocalPalette.current.link)
                        Text("• Windows Metro and Android Holo themes, plus 12 built-in wallpapers.")
                        Text("• Working Toolkit font picker and Bold toggle, with a shortcut to system font settings.")
                        Text("• Material You hides Roundness and Card opacity. The launcher icon supports themed colors.")
                        Text("• Fullscreen pixel and touch tests. Exit returns to the menu, and touch marks stay until cleared or exited.")
                        Text("• Fullscreen Debloat & App Manager with system/user tags and removal-level filters.")
                        Text("• Fixed GitHub update detection and Water Ejector playback and vibration.")
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("v1.1", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = LocalPalette.current.link)
                        Text("• Added Font & Typography tab with custom font scale slider and installed font family switching")
                        Text("• Automatic WRITE_SECURE_SETTINGS permission grant via root/Shizuku so font commands always work")
                        Text("• Added 'Open' button to Debloat & App Manager to launch any installed app instantly")
                        Text("• Increased spacing gaps across pages for a spacious and modern UI")
                        Text("• Added setting in Settings to switch between single-line tab bar and classic scrolling tab bar")
                        Text("• Fixed Water Ejector crash issue with robust audio track state and buffer checks")
                        Text("• Set Icons tab bar style and Stable update channel as defaults")
                        Text("• Upgraded software update checker with bulletproof release JSON parsing and semantic version comparison")
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("v1.0", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = LocalPalette.current.link)
                        Text("Release!!!")
                        Text("• Automated background APK downloading for software updates")
                        Text("• Direct installer prompt integration using FileProvider")
                        Text("• Material You (Dynamic) theme set as default")
                        Text("• Back button navigation fix (prevents exiting app when deep in tabs)")
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("b1.2", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = LocalPalette.current.link)
                        Text("• Updater tab")
                        Text("• Customizable update channels (Beta / Stable) & download sources")
                        Text("• App Debloat & Package Manager with batch uninstallation")
                        Text("• Coroutine & shell performance optimizations")
                        Text("• Speaker Water Ejector using 165Hz sound wave generator & haptics")
                        Text("• Adjustable frequency slider & haptic vibration assist")
                        Text("• Distinct tab icon 💧")
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("b1.1.2", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = LocalPalette.current.link)
                        Text("• Add this screen after every update :3")
                        Text("• Dynamic Material You theme fixes")
                        Text("• Tab Bar styling & position improvements")
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("b1.1.1", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = LocalPalette.current.link)
                        Text("• Dual-SIM IMEI detection & Luhn validation")
                        Text("• Live Google FRP Lock & OEM Unlock status check")
                        Text("• Dedicated IMEI tab with 🪪 icon & Android Easter Egg shortcut")
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("b1.1", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = LocalPalette.current.link)
                        Text("• Shizuku & Root command execution engine")
                        Text("• Samsung odin4 firmware flashing (BL, AP, CP, CSC, USERDATA)")
                        Text("• Split APK installer & local package installation")
                        Text("• Terminal with command history & target device selection")
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("b1.0", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = LocalPalette.current.link)
                        Text("• Make the app")
                    }
                }
            }
        },
        confirmButton = {
            SiteButton("Got it", onDismiss)
        }
    )
}

@Composable
fun ToolkitRoot(batteryRequests: Int = 0, deviceRequests: Int = 0, vm: ToolkitViewModel = viewModel()) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    var page by rememberSaveable { mutableStateOf(Page.HOME) }
    var appsBack by rememberSaveable { mutableStateOf(Page.APPS) }
    fun openApps(from: Page, destination: Page) {
        appsBack = from
        vm.loadInstalledApps()
        page = destination
    }
    val view = LocalView.current
    val keepOn = settings.keepAwakeWhileFlashing && vm.flashRunning

    LaunchedEffect(deviceRequests) {
        if (deviceRequests > 0) {
            page = Page.DEVICE
            vm.selectTarget(dev.aurora.toolkit.core.Target.Local)
        }
    }
    LaunchedEffect(batteryRequests) {
        if (batteryRequests > 0) {
            page = Page.BATTERY
            vm.selectTarget(dev.aurora.toolkit.core.Target.Local)
        }
    }
    LaunchedEffect(settings.lastVersion, settings.firstRun) {
        if (!settings.firstRun && settings.lastVersion != CURRENT_APP_VERSION) vm.openChangelog()
    }

    DisposableEffect(keepOn) {
        view.keepScreenOn = keepOn
        onDispose { view.keepScreenOn = false }
    }

    BackHandler(enabled = page != Page.HOME) {
        page = when (page) {
            Page.SOFTWARE_UPDATE -> Page.SETTINGS
            Page.APP_MANAGER, Page.APP_LAUNCHER -> appsBack
            else -> Page.HOME
        }
    }

    ToolkitTheme(settings) {
        AppBackground(settings) {
            if (vm.showChangelogDialog) {
                ChangelogDialog(fullHistory = vm.showFullChangelog, onDismiss = { vm.dismissChangelog(CURRENT_APP_VERSION) })
            }
            if (settings.firstRun) {
                AlertDialog(
                    onDismissRequest = vm::dismissFirstRun,
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                    textContentColor = MaterialTheme.colorScheme.onSurface,
                    shape = shape(),
                    title = { Text("Welcome to Toolkit!") },
                    text = {
                        Text(
                            "To use most features (such as flashing Samsung firmware, running adb/shell commands, and installing APKs), please:\n\n" +
                            "1. Check built-in tools and import overrides under Settings → Binaries.\n" +
                            "2. Have Root or Shizuku access granted."
                        )
                    },
                    confirmButton = {
                        SiteButton("Got it", vm::dismissFirstRun)
                    }
                )
            }
            val appsBackdrop = if (page == Page.APP_MANAGER || page == Page.APP_LAUNCHER) {
                Modifier.background(MaterialTheme.colorScheme.background)
            } else Modifier
            Column(Modifier.fillMaxSize().then(appsBackdrop).safeDrawingPadding()) {
                val duration = if (settings.animations) 260 else 0
                if (settings.navPosition == NavPosition.TOP) {
                    AnimatedVisibility(
                        visible = page.inTabs, enter = fadeIn(tween(duration)), exit = fadeOut(tween(duration))
                    ) { TopNav(page, settings.navStyle, settings.navLayout) { page = it } }
                }
                AnimatedContent(
                    targetState = page,
                    transitionSpec = {
                        val sign = if (targetState.inTabs && !initialState.inTabs) -1 else 1
                        (fadeIn(tween(duration)) + slideInVertically(tween(duration)) { sign * it / 32 })
                            .togetherWith(fadeOut(tween(duration / 2)) + slideOutVertically(tween(duration / 2)) { -sign * it / 48 })
                    },
                    label = "page",
                    modifier = Modifier.weight(1f).fillMaxWidth()
                ) { current ->
                    when (current) {
                        Page.HOME -> HomePage(vm) { page = it }
                        Page.DEVICE -> DevicePage(vm) { openApps(Page.DEVICE, Page.APP_MANAGER) }
                        Page.BATTERY -> BatteryPage(vm)
                        Page.APPS -> AppsPage(vm) { openApps(Page.APPS, it) }
                        Page.IMEI -> ImeiPage(vm)
                        Page.FLASH -> FlashPage(vm)
                        Page.INSTALL -> InstallPage(vm)
                        Page.POWER -> PowerPage(vm)
                        Page.MIRROR -> MirrorPage(vm)
                        Page.VERIFY -> VerifyFilePage()
                        Page.FONT -> FontPage(vm)
                        Page.SCREENTEST -> ScreenTestPage()
                        Page.WATEREJECT -> WaterEjectPage(vm)
                        Page.TERMINAL -> TerminalPage(vm)
                        Page.SETTINGS -> SettingsPage(vm) { page = it }
                        Page.SOFTWARE_UPDATE -> SoftwareUpdatePage(vm) { page = Page.SETTINGS }
                        Page.APP_MANAGER, Page.APP_LAUNCHER ->
                            DebloatPage(vm, launcherOnly = current == Page.APP_LAUNCHER) { page = appsBack }
                    }
                }
                if (settings.navPosition == NavPosition.BOTTOM) {
                    AnimatedVisibility(
                        visible = page.inTabs, enter = fadeIn(tween(duration)), exit = fadeOut(tween(duration))
                    ) { TopNav(page, settings.navStyle, settings.navLayout, modifier = Modifier.padding(bottom = 6.dp)) { page = it } }
                }
            }
        }
    }
}

@Composable
private fun TopNav(current: Page, style: NavStyle, layout: NavLayout, modifier: Modifier = Modifier, onSelect: (Page) -> Unit) {
    val palette = LocalPalette.current
    val navShape = shape()
    val holo = LocalThemeName.current == ThemeName.HOLO
    val compact = layout == NavLayout.COMPACT
    val compactPages = listOf(Page.HOME, Page.DEVICE, Page.BATTERY, Page.APPS, Page.SETTINGS)
    val tabs: List<Page?> = if (compact) compactPages + listOf(null) else Page.entries.filter { it.inTabs }
    var toolsOpen by rememberSaveable { mutableStateOf(false) }
    val labelStyle = MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp)
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val scrollState = rememberScrollState()
    val motion = LocalInterfaceMotion.current
    val labels = tabs.map { page ->
        when {
            page == null -> "more"
            style == NavStyle.ICONS || page == Page.HOME -> page.emoji
            else -> page.title.lowercase(java.util.Locale.ROOT)
        }
    }
    val widths = labels.map { label ->
        with(density) { measurer.measure(AnnotatedString(label), style = labelStyle, maxLines = 1).size.width.toDp() } + 24.dp
    }

    BoxWithConstraints(
        Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp).then(modifier),
        contentAlignment = Alignment.Center
    ) {
        val naturalWidth = widths.fold(4.dp) { total, width -> total + width }
        val overflow = layout == NavLayout.CLASSIC && naturalWidth > maxWidth
        val fontScale = if (overflow) 1f else (maxWidth / naturalWidth).coerceIn(0.62f, 1f)
        val viewport = Modifier.fillMaxWidth().clip(navShape)
            .background(palette.primary).border(1.dp, Base.border, navShape)
        Row(
            viewport.then(if (overflow) Modifier.horizontalScroll(scrollState) else Modifier)
                .padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            tabs.forEachIndexed { index, page ->
                val selected = if (page != null) page == current else current !in compactPages
                val selectionColor by animateColorAsState(
                    if (selected) palette.button else Color.Transparent,
                    if (motion) tween(180) else snap(), label = "tab selection"
                )
                Box(
                    (if (overflow) Modifier.width(widths[index]) else Modifier.weight(widths[index].value))
                        .heightIn(min = 48.dp)
                        .clip(shape(0.7f))
                        .background(selectionColor)
                        .clickable {
                            if (page == null) toolsOpen = true else onSelect(page)
                        }
                        .semantics { contentDescription = (page?.title ?: "More").lowercase(java.util.Locale.ROOT) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        labels[index],
                        style = labelStyle.copy(fontSize = labelStyle.fontSize * fontScale),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = if (holo && selected) palette.link else Color.White
                    )
                    if (holo && selected) {
                        HorizontalDivider(Modifier.align(Alignment.BottomCenter), color = palette.link, thickness = 2.dp)
                    }
                    if (page == null) {
                        DropdownMenu(expanded = toolsOpen, onDismissRequest = { toolsOpen = false }) {
                            Page.entries.filter { it !in compactPages && it.inTabs }.forEach { tool ->
                                DropdownMenuItem(text = { Text(tool.title) }, onClick = {
                                    toolsOpen = false
                                    onSelect(tool)
                                })
                            }
                        }
                    }
                }
            }
        }
    }
}
