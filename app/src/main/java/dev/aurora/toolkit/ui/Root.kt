package dev.aurora.toolkit.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.aurora.toolkit.BuildConfig
import dev.aurora.toolkit.ToolkitViewModel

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
    var lastTab by rememberSaveable { mutableStateOf(Page.HOME) }
    var lastDetail by rememberSaveable { mutableStateOf(Page.SOFTWARE_UPDATE) }
    fun navigate(destination: Page) {
        if (destination.inTabs) lastTab = destination else lastDetail = destination
        page = destination
    }
    var changelogCloses by rememberSaveable { mutableIntStateOf(0) }
    var arcadeOpen by rememberSaveable { mutableStateOf(false) }
    var appsBack by rememberSaveable { mutableStateOf(Page.APPS) }
    fun openApps(from: Page, destination: Page) {
        appsBack = from
        vm.loadInstalledApps()
        navigate(destination)
    }
    val view = LocalView.current
    val keepOn = settings.keepAwakeWhileFlashing && vm.flashRunning

    LaunchedEffect(deviceRequests) {
        if (deviceRequests > 0) {
            navigate(Page.DEVICE)
            vm.selectTarget(dev.aurora.toolkit.core.Target.Local)
        }
    }
    LaunchedEffect(batteryRequests) {
        if (batteryRequests > 0) {
            navigate(Page.BATTERY)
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
        navigate(when (page) {
            Page.SOFTWARE_UPDATE -> Page.SETTINGS
            Page.ABOUT_VERSION -> Page.SOFTWARE_UPDATE
            Page.APP_MANAGER, Page.APP_LAUNCHER -> appsBack
            else -> Page.HOME
        })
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
            val duration = if (settings.animations) 260 else 0
            val pageState = rememberSaveableStateHolder()
            AnimatedContent(
                targetState = page.inTabs,
                transitionSpec = {
                    val sign = if (targetState) -1 else 1
                    (fadeIn(tween(duration)) + slideInVertically(tween(duration)) { sign * it / 32 })
                        .togetherWith(fadeOut(tween(duration / 2)) + slideOutVertically(tween(duration / 2)) { -sign * it / 48 })
                },
                label = "page layout",
                modifier = Modifier.fillMaxSize().safeDrawingPadding()
            ) { hasTabs ->
                val active = if (hasTabs) lastTab else lastDetail
                NavigationScaffold(active, settings, onSelect = ::navigate) {
                    AnimatedContent(
                        targetState = active,
                        transitionSpec = {
                            (fadeIn(tween(duration)) + slideInVertically(tween(duration)) { it / 48 })
                                .togetherWith(fadeOut(tween(duration / 2)) + slideOutVertically(tween(duration / 2)) { -it / 48 })
                        },
                        label = "page",
                        modifier = Modifier.fillMaxSize()
                    ) { current ->
                        when (current) {
                            Page.HOME -> HomePage(vm, ::navigate)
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
                            Page.SETTINGS -> pageState.SaveableStateProvider(Page.SETTINGS.name) { SettingsPage(vm, ::navigate) }
                            Page.SOFTWARE_UPDATE -> SoftwareUpdatePage(vm, { navigate(Page.SETTINGS) }, { navigate(Page.ABOUT_VERSION) })
                            Page.ABOUT_VERSION -> AboutVersionPage { navigate(Page.SOFTWARE_UPDATE) }
                            Page.APP_MANAGER, Page.APP_LAUNCHER ->
                                DebloatPage(vm, launcherOnly = current == Page.APP_LAUNCHER) { navigate(appsBack) }
                        }
                    }
                }
            }
        }
    }
}
