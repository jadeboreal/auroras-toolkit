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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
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

enum class Page(val title: String, val description: String, val tool: Boolean) {
    HOME("Home", "Access and connected phones", false),
    DEVICE("Device", "See hardware, root and Knox on the selected phone", true),
    SHIZUKU("Shizuku", "Start and manage Toolkit’s built-in Shizuku service", true),
    BATTERY("Battery", "See charge, health, cycles and temperature", true),
    APPS("Apps", "Open apps and review removal risk", true),
    IMEI("IMEI Check", "Check FRP, iCloud lock, blacklist status and model via IMEI", true),
    FLASH("Flash", "Flash Samsung firmware to a phone in Download mode with odin4", true),
    INSTALL("Install", "Install one or many APKs, or a split set", true),
    POWER("Power", "Reboot, recovery, Download mode, bootloader and shutdown", true),
    MIRROR("Mirror", "Watch a connected phone with scrcpy", true),
    VERIFY("Verify file", "Calculate and compare a SHA-256 checksum", true),
    FONT("Font", "Change system font family, size, and weight", true),
    SCREENTEST("Screen Test", "Test screen touch response, stuck pixels and burn-in", true),
    WATEREJECT("Water Eject", "Eject water from speakers using 165Hz sound waves & haptics", true),
    TERMINAL("Terminal", "Run shell and adb commands", true),
    SETTINGS("Settings", "Customize the app", false),
    SOFTWARE_UPDATE("Software Update", "Check for or install Toolkit updates", false),
    ABOUT_VERSION("About Version", "Toolkit and updater versions", false),
    APP_MANAGER("Debloat & App Manager", "Manage installed apps", false),
    APP_LAUNCHER("App Launcher", "Find and launch apps", false);

    val inTabs get() = this != SOFTWARE_UPDATE && this != ABOUT_VERSION && this != APP_MANAGER && this != APP_LAUNCHER
}

const val CURRENT_APP_VERSION = BuildConfig.VERSION_NAME

@Composable
fun ToolkitRoot(batteryRequests: Int = 0, deviceRequests: Int = 0, vm: ToolkitViewModel = viewModel()) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    var page by rememberSaveable { mutableStateOf(Page.HOME) }
    var changelogCloses by rememberSaveable { mutableIntStateOf(0) }
    var arcadeOpen by rememberSaveable { mutableStateOf(false) }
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
            Page.ABOUT_VERSION -> Page.SOFTWARE_UPDATE
            Page.APP_MANAGER, Page.APP_LAUNCHER -> appsBack
            else -> Page.HOME
        }
    }

    ToolkitTheme(settings) {
        AppBackground(settings) {
            if (vm.showChangelogDialog) {
                ChangelogDialog(
                    fullHistory = vm.showFullChangelog,
                    channel = settings.updateChannel,
                    onDismiss = {
                        val wasHistory = vm.showFullChangelog
                        vm.dismissChangelog(CURRENT_APP_VERSION)
                        if (wasHistory && ++changelogCloses == 5) {
                            changelogCloses = 0
                            arcadeOpen = true
                        }
                    }
                )
            }
            if (arcadeOpen) ChangelogArcade { arcadeOpen = false }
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
                            "2. Start the service on the Shizuku tab or grant Toolkit root access."
                        )
                    },
                    confirmButton = {
                        SiteButton("Got it", vm::dismissFirstRun)
                    }
                )
            }
            if (page == Page.APP_MANAGER || page == Page.APP_LAUNCHER) {
                FrostedBackdrop(Modifier.matchParentSize(), tint = 0.74f)
            }
            Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                val duration = if (settings.animations) 260 else 0
                if (settings.navPosition == NavPosition.TOP) {
                    AnimatedVisibility(
                        visible = page.inTabs, enter = fadeIn(tween(duration)), exit = fadeOut(tween(duration))
                    ) { TopNav(page, settings.navStyle, settings.navLayout, settings.compactNavigation) { page = it } }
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
                        Page.DEVICE -> DevicePage(vm)
                        Page.BATTERY -> BatteryPage(vm)
                        Page.SHIZUKU -> ShizukuPage()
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
                        Page.SOFTWARE_UPDATE -> SoftwareUpdatePage(vm, { page = Page.SETTINGS }, { page = Page.ABOUT_VERSION })
                        Page.ABOUT_VERSION -> AboutVersionPage { page = Page.SOFTWARE_UPDATE }
                        Page.APP_MANAGER, Page.APP_LAUNCHER ->
                            DebloatPage(vm, launcherOnly = current == Page.APP_LAUNCHER) { page = appsBack }
                    }
                }
                if (settings.navPosition == NavPosition.BOTTOM) {
                    AnimatedVisibility(
                        visible = page.inTabs, enter = fadeIn(tween(duration)), exit = fadeOut(tween(duration))
                    ) { TopNav(page, settings.navStyle, settings.navLayout, settings.compactNavigation, modifier = Modifier.padding(bottom = 6.dp)) { page = it } }
                }
            }
        }
    }
}

@Composable
private fun TopNav(current: Page, style: NavStyle, layout: NavLayout, compactConfig: String?, modifier: Modifier = Modifier, onSelect: (Page) -> Unit) {
    val palette = LocalPalette.current
    val navShape = shape()
    val holo = LocalThemeName.current == ThemeName.HOLO
    val compact = layout == NavLayout.COMPACT
    val compactItems = remember(compactConfig) { CompactNavigation.read(compactConfig) }
    val compactPages = compactItems.pinned
    val tabs: List<Page?> = if (compact) {
        compactPages + if (compactItems.more.isNotEmpty()) listOf(null) else emptyList()
    } else Page.entries.filter { it.inTabs }
    var toolsOpen by rememberSaveable { mutableStateOf(false) }
    val labelStyle = MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp)
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val scrollState = rememberScrollState()
    val motion = LocalInterfaceMotion.current
    val labels = tabs.map { page ->
        when {
            page == null -> "more"
            else -> page.title.lowercase(java.util.Locale.ROOT)
        }
    }
    val widths = labels.mapIndexed { index, label ->
        if (style == NavStyle.ICONS || tabs[index] == Page.HOME) 46.dp else with(density) { measurer.measure(AnnotatedString(label), style = labelStyle, maxLines = 1).size.width.toDp() } + 24.dp
    }

    BoxWithConstraints(
        Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp).then(modifier),
        contentAlignment = Alignment.Center
    ) {
        val naturalWidth = widths.fold(4.dp) { total, width -> total + width }
        val overflow = layout == NavLayout.CLASSIC && naturalWidth > maxWidth
        val fontScale = if (overflow) 1f else (maxWidth / naturalWidth).coerceIn(0.62f, 1f)
        val viewport = Modifier.fillMaxWidth().clip(navShape)
            .border(1.dp, Base.border, navShape)
        Box(viewport) {
            FrostedBackdrop(Modifier.matchParentSize(), tint = 0.52f)
            Row(
                Modifier.fillMaxWidth().then(if (overflow) Modifier.horizontalScroll(scrollState) else Modifier)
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
                        val tint = if (holo && selected) palette.link else Color.White
                        if (style == NavStyle.ICONS || page == Page.HOME) {
                            TabIcon(page, tint, 22.dp * fontScale.coerceAtLeast(0.72f))
                        } else Text(
                            labels[index],
                            style = labelStyle.copy(fontSize = labelStyle.fontSize * fontScale),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = tint
                        )
                        if (holo && selected) {
                            HorizontalDivider(Modifier.align(Alignment.BottomCenter), color = palette.link, thickness = 2.dp)
                        }
                        if (page == null) {
                            DropdownMenu(expanded = toolsOpen, onDismissRequest = { toolsOpen = false }) {
                                compactItems.more.forEach { tool ->
                                    DropdownMenuItem(text = { Text(tool.title) },
                                        leadingIcon = { TabIcon(tool, MaterialTheme.colorScheme.onSurface, 19.dp) }, onClick = {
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
}
