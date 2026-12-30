package dev.aurora.toolkit

import android.app.Application
import android.content.Intent
import android.provider.Settings
import android.content.pm.PackageManager
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.view.Surface
import android.os.Build
import android.telephony.TelephonyManager
import java.io.File
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.aurora.toolkit.core.AccessManager
import dev.aurora.toolkit.core.BackendKind
import dev.aurora.toolkit.core.BackendPreference
import dev.aurora.toolkit.core.Checks
import dev.aurora.toolkit.ui.isValidImei
import dev.aurora.toolkit.core.ConnectedDevice
import dev.aurora.toolkit.core.ChipTemperature
import dev.aurora.toolkit.core.CpuClocks
import dev.aurora.toolkit.core.DeviceTelemetry
import dev.aurora.toolkit.core.DebloatArchive
import dev.aurora.toolkit.core.InstallFiles
import dev.aurora.toolkit.core.KnoxReport
import dev.aurora.toolkit.core.PowerAction
import dev.aurora.toolkit.core.RootReport
import dev.aurora.toolkit.core.RemoteAppIcons
import dev.aurora.toolkit.core.ScrcpyMirror
import dev.aurora.toolkit.core.MirrorQuality
import dev.aurora.toolkit.core.Stager
import dev.aurora.toolkit.core.SystemFont
import dev.aurora.toolkit.core.SystemFonts
import dev.aurora.toolkit.core.Target
import dev.aurora.toolkit.core.Tool
import dev.aurora.toolkit.core.ToolSource
import dev.aurora.toolkit.core.LauncherIcon
import dev.aurora.toolkit.core.PhonePresetGroup
import dev.aurora.toolkit.core.PhonePresetOption
import dev.aurora.toolkit.core.PhonePresetReading
import dev.aurora.toolkit.core.PhoneUiPresets
import dev.aurora.toolkit.core.Toolbox
import dev.aurora.toolkit.core.UriPaths
import dev.aurora.toolkit.core.command
import dev.aurora.toolkit.core.parseAdbDevices
import dev.aurora.toolkit.core.quote
import dev.aurora.toolkit.data.AppSettings
import dev.aurora.toolkit.data.Keys
import dev.aurora.toolkit.data.RemovalRisk
import dev.aurora.toolkit.data.PackageCategory
import dev.aurora.toolkit.data.loadPackageRatings
import dev.aurora.toolkit.data.loadAppDescriptions
import dev.aurora.toolkit.data.SettingsStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class OdinSlot(val flag: String, val label: String) {
    BL("-b", "BL"),
    AP("-a", "AP"),
    CP("-c", "CP"),
    CSC("-s", "CSC"),
    USERDATA("-u", "USERDATA")
}

enum class TerminalMode(val label: String) {
    SHELL("Phone shell"),
    ADB("adb")
}

data class PickedFile(val uri: Uri, val name: String)

data class TargetFrpReport(
    val googleAccountPresent: Boolean?,
    val frpActive: Boolean?,
    val oemUnlockAllowed: Boolean?,
    val bootloaderLocked: Boolean?,
    val targetLabel: String
)

data class AppPackage(
    val packageName: String,
    val label: String,
    val isSystem: Boolean,
    val removalRisk: RemovalRisk,
    val launchable: Boolean,
    val description: String?,
    val category: PackageCategory?,
    val keepDataRequested: Boolean = false
)

fun SnapshotStateList<String>.push(line: String, cap: Int = 3000) {
    add(line)
    repeat((size - cap).coerceAtLeast(0)) { removeAt(0) }
}

class ToolkitViewModel(application: Application) : AndroidViewModel(application) {

    private val store = SettingsStore(application)
    val access = AccessManager(application)

    val settings: StateFlow<AppSettings> =
        store.flow.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    private val toolbox = Toolbox(application) { access.backend(settings.value.backend) }
    private val mirror = ScrcpyMirror(application, toolbox)
    private val checks = Checks(toolbox, access)

    val activeBackend: StateFlow<BackendKind?> =
        combine(access.shizuku, access.root, settings) { _, _, current -> access.backend(current.backend)?.kind }
            .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    var target by mutableStateOf(Target.Local)
        private set
    var devices by mutableStateOf<List<ConnectedDevice>>(emptyList())
        private set
    var devicesBusy by mutableStateOf(false)
        private set
    var deviceNote by mutableStateOf<String?>(null)
        private set

    var toolStatus by mutableStateOf<Map<Tool, ToolSource>>(emptyMap())
        private set
    var toolError by mutableStateOf<String?>(null)
        private set
    var toolBusy by mutableStateOf(false)
        private set

    var rootReport by mutableStateOf<RootReport?>(null)
        private set
    var knoxReport by mutableStateOf<KnoxReport?>(null)
        private set
    var deviceProps by mutableStateOf<Map<String, String>>(emptyMap())
        private set
    var checking by mutableStateOf(false)
        private set
    var checkError by mutableStateOf<String?>(null)
        private set
    var deviceImeis by mutableStateOf<List<String>>(emptyList())
        private set
    var imeiStatus by mutableStateOf<String>("Loading...")
        private set
    var frpReport by mutableStateOf<TargetFrpReport?>(null)
        private set
    var checkingFrp by mutableStateOf(false)
        private set

    fun checkTargetFrp() {
        viewModelScope.launch {
            checkingFrp = true
            val currentTarget = target
            val result = runCatching {
                val accountsDump = if (currentTarget.isLocal && toolbox.kind() == null) {
                    ""
                } else {
                    toolbox.run(currentTarget.shell("dumpsys account")).output
                }
                val hasGoogle = if (accountsDump.isNotBlank()) accountsDump.contains("com.google", ignoreCase = true) else null

                val oemUnlockProp = runCatching {
                    toolbox.run(currentTarget.shell("getprop sys.oem_unlock_allowed")).output.trim()
                }.getOrNull().orEmpty()

                val flashLockedProp = runCatching {
                    toolbox.run(currentTarget.shell("getprop ro.boot.flash.locked")).output.trim()
                }.getOrNull().orEmpty()

                val oemUnlock = when (oemUnlockProp) {
                    "1" -> true
                    "0" -> false
                    else -> null
                }
                val blLocked = when (flashLockedProp) {
                    "1" -> true
                    "0" -> false
                    else -> null
                }

                TargetFrpReport(
                    googleAccountPresent = hasGoogle,
                    frpActive = hasGoogle,
                    oemUnlockAllowed = oemUnlock,
                    bootloaderLocked = blLocked,
                    targetLabel = currentTarget.label
                )
            }.getOrNull()

            frpReport = result
            checkingFrp = false
        }
    }

    @SuppressLint("HardwareIds", "MissingPermission")
    fun loadImei() {
        viewModelScope.launch {
            val found = mutableSetOf<String>()

            // 1. TelephonyManager API (Official Android API)
            runCatching {
                val tm = getApplication<Application>().getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
                if (tm != null) {
                    if (Build.VERSION.SDK_INT >= 26) {
                        @Suppress("DEPRECATION")
                        val count = try { if (Build.VERSION.SDK_INT >= 30) tm.activeModemCount else tm.phoneCount } catch (_: Exception) { 2 }
                        for (slot in 0 until count.coerceAtLeast(1)) {
                            runCatching { tm.getImei(slot) }
                                .getOrNull()
                                ?.filter { it.isDigit() }
                                ?.takeIf { it.length >= 15 && isValidImei(it.take(15)) }
                                ?.let { found.add(it.take(15)) }
                        }
                    }
                    if (found.isEmpty()) {
                        runCatching { tm.imei ?: tm.deviceId }
                            .getOrNull()
                            ?.filter { it.isDigit() }
                            ?.takeIf { it.length >= 15 && isValidImei(it.take(15)) }
                            ?.let { found.add(it.take(15)) }
                    }
                }
            }

            // 2. Strict getprop property checks
            val propCommands = listOf(
                "getprop ril.gsm.imei",
                "getprop gsm.imei",
                "getprop gsm.imei1",
                "getprop gsm.imei2",
                "getprop gsm.m_imei1",
                "getprop gsm.m_imei2",
                "getprop ril.imei",
                "getprop ro.ril.gprs_imei",
                "getprop persist.radio.imei",
                "getprop persist.radio.imei1",
                "getprop persist.radio.imei2"
            )
            for (cmd in propCommands) {
                val output = runCatching { toolbox.run(cmd) }.getOrNull()?.output.orEmpty()
                parseImeisFromProps(output, found)
            }

            // 3. Strict dumpsys checks (only lines mentioning IMEI/DeviceId)
            val dumpsysCommands = listOf(
                "dumpsys iphonesubinfo",
                "dumpsys telephony.registry"
            )
            for (cmd in dumpsysCommands) {
                val output = runCatching { toolbox.run(cmd) }.getOrNull()?.output.orEmpty()
                parseImeisFromDumpsys(output, found)
            }

            // 4. Strict service call parcel decoding
            val serviceCommands = listOf(
                "service call iphonesubinfo 1 s16 \"com.android.shell\"",
                "service call iphonesubinfo 2 s16 \"com.android.shell\"",
                "service call iphonesubinfo 3 s16 \"com.android.shell\"",
                "service call iphonesubinfo 1 i32 0 s16 \"com.android.shell\"",
                "service call iphonesubinfo 1 i32 1 s16 \"com.android.shell\""
            )
            for (cmd in serviceCommands) {
                val output = runCatching { toolbox.run(cmd) }.getOrNull()?.output.orEmpty()
                parseImeisFromParcel(output, found)
            }

            // 5. Fallback su commands
            if (found.isEmpty()) {
                val suDump = runCatching {
                    val process = ProcessBuilder("sh", "-c", "su -c dumpsys iphonesubinfo").redirectErrorStream(true).start()
                    val text = process.inputStream.bufferedReader().readText()
                    process.waitFor()
                    text
                }.getOrNull().orEmpty()
                parseImeisFromDumpsys(suDump, found)

                val suParcel = runCatching {
                    val process = ProcessBuilder("sh", "-c", "su -c 'service call iphonesubinfo 1 s16 com.android.shell'").redirectErrorStream(true).start()
                    val text = process.inputStream.bufferedReader().readText()
                    process.waitFor()
                    text
                }.getOrNull().orEmpty()
                parseImeisFromParcel(suParcel, found)
            }

            if (found.isNotEmpty()) {
                deviceImeis = found.toList()
                imeiStatus = "Available"
            } else {
                deviceImeis = emptyList()
                imeiStatus = "Unavailable"
            }
        }
    }

    private fun parseImeisFromProps(text: String, out: MutableSet<String>) {
        if (text.isBlank()) return
        val candidates = text.split(Regex("[,\\s;:]+"))
        for (candidate in candidates) {
            val digits = candidate.filter { it.isDigit() }
            if (digits.length == 15 && isValidImei(digits)) {
                out.add(digits)
            }
        }
    }

    private fun parseImeisFromDumpsys(text: String, out: MutableSet<String>) {
        if (text.isBlank()) return
        val imeiLines = text.lines().filter {
            it.contains("imei", ignoreCase = true) || it.contains("deviceid", ignoreCase = true)
        }
        for (line in imeiLines) {
            val matches = Regex("\\b\\d{15}\\b").findAll(line)
            for (m in matches) {
                if (isValidImei(m.value)) {
                    out.add(m.value)
                }
            }
        }
    }

    private fun parseImeisFromParcel(text: String, out: MutableSet<String>) {
        if (text.isBlank()) return
        val quotes = Regex("'([^']*)'").findAll(text)
        val extractedString = quotes.map { it.groupValues[1] }.joinToString("")
        val digits = extractedString.filter { it.isDigit() }
        if (digits.length >= 15) {
            val candidate = digits.take(15)
            if (isValidImei(candidate)) {
                out.add(candidate)
            }
        }
    }

    val slots = mutableStateMapOf<OdinSlot, PickedFile>()
    var odinDevices by mutableStateOf<List<String>>(emptyList())
        private set
    var odinDevice by mutableStateOf<String?>(null)
    var eraseUserdata by mutableStateOf(false)
    var scanning by mutableStateOf(false)
        private set
    var flashRunning by mutableStateOf(false)
        private set
    val flashLog = mutableStateListOf<String>()

    val apks = mutableStateListOf<PickedFile>()
    var installSplit by mutableStateOf(false)
    var installDowngrade by mutableStateOf(false)
    var installGrant by mutableStateOf(false)
    var installRunning by mutableStateOf(false)
        private set
    val installLog = mutableStateListOf<String>()

    var powerBusy by mutableStateOf(false)
        private set
    val powerLog = mutableStateListOf<String>()

    var fontScale by mutableStateOf("1.0")
    var fontBusy by mutableStateOf(false)
        private set
    val fontLog = mutableStateListOf<String>()

    var systemBold by mutableStateOf<Boolean?>(null)
        private set
    var systemFonts by mutableStateOf<List<SystemFont>>(emptyList())
        private set

    fun openFontSettings(context: Context) {
        fun actions(samsung: Boolean) = if (samsung) {
            listOf(SystemFonts.SAMSUNG_FONT_STYLE, Settings.ACTION_DISPLAY_SETTINGS, SystemFonts.TEXT_READING_SETTINGS)
        } else listOf(SystemFonts.TEXT_READING_SETTINGS, Settings.ACTION_DISPLAY_SETTINGS)

        if (target.isLocal) {
            val opened = actions(Build.MANUFACTURER.equals("Samsung", true)).any { action ->
                val intent = Intent(action)
                if (action == SystemFonts.SAMSUNG_FONT_STYLE) intent.setPackage("com.android.settings")
                runCatching { context.startActivity(intent) }.isSuccess
            }
            if (!opened) fontLog.push("Could not open the phone’s font settings.")
        } else {
            runFontOperation("Opening font settings") { current ->
                val samsung = runOnTarget(current, "getprop ro.product.manufacturer").equals("Samsung", true)
                val command = actions(samsung).joinToString(" || ") { action ->
                    val scope = if (action == SystemFonts.SAMSUNG_FONT_STYLE) " -p com.android.settings" else ""
                    "am start -a ${quote(action)}$scope"
                }
                runOnTarget(current, command)
            }
        }
    }

    fun applyFontScale(scale: String) {
        val value = scale.toFloatOrNull()?.takeIf { it in 0.5f..2.0f } ?: return
        runFontOperation("Setting system font size") { current ->
            runFontShell(current, "settings --user current put system font_scale ${quote(value.toString())}")
            val actual = readFontScale(current)
            check(kotlin.math.abs(actual - value) < 0.005f) { "The phone kept its previous font size." }
            if (target == current) fontScale = actual.toString()
            fontLog.push("System font size is ${actual}×")
        }
    }

    fun applySystemBold(enabled: Boolean) = runFontOperation("Setting system bold") { current ->
        val adjustment = if (enabled) SystemFonts.BOLD_WEIGHT else 0
        runFontShell(current, "settings --user current put secure ${SystemFonts.BOLD_SETTING} $adjustment")
        val actual = readSystemBold(current)
        if (target == current) systemBold = actual
        check(actual == enabled) { "The phone kept its previous font weight." }
        fontLog.push(if (enabled) "System bold is on." else "System bold is off.")
    }

    fun applySystemFont(font: SystemFont) = runFontOperation("Setting system font family") { current ->
        val available = readSystemFonts(current)
        val requested = available.firstOrNull { it.packageName == font.packageName }
            ?: error("This font is no longer available on the selected phone.")
        if (requested.packageName == null) {
            available.filter { it.selected }.mapNotNull { it.packageName }.forEach { name ->
                runFontShell(current, "cmd overlay disable --user current ${quote(name)}")
            }
        } else {
            runFontShell(current, "cmd overlay enable-exclusive --category --user current ${quote(requested.packageName)}")
        }
        val refreshed = readSystemFonts(current)
        if (target == current) systemFonts = refreshed
        check(refreshed.any { it.selected && it.packageName == requested.packageName }) {
            "The phone did not activate the requested font."
        }
        fontLog.push("System font: ${requested.label}")
    }

    fun refreshSystemFonts() = runFontOperation("Reading system typography", announce = false) { current ->
        val scale = readFontScale(current)
        val bold = readSystemBold(current)
        if (current == target) {
            fontScale = scale.toString()
            systemBold = bold
        }
        val fonts = if (canUseFontShell(current)) readSystemFonts(current) else emptyList()
        if (current == target) systemFonts = fonts
    }

    private suspend fun readFontScale(current: Target): Float {
        if (current.isLocal && !canUseFontShell(current)) {
            return getApplication<Application>().resources.configuration.fontScale
        }
        return runFontShell(current, "settings --user current get system font_scale").toFloatOrNull() ?: 1f
    }

    private suspend fun readSystemBold(current: Target): Boolean? {
        if (current.isLocal && Build.VERSION.SDK_INT < 31) return null
        if (!current.isLocal && (runFontShell(current, "getprop ro.build.version.sdk").toIntOrNull() ?: 0) < 31) return null
        val weight = if (current.isLocal && !canUseFontShell(current)) {
            Settings.Secure.getInt(getApplication<Application>().contentResolver, SystemFonts.BOLD_SETTING, 0)
        } else {
            runFontShell(current, "settings --user current get secure ${SystemFonts.BOLD_SETTING}").toIntOrNull() ?: 0
        }
        return weight > 0
    }

    private suspend fun readSystemFonts(current: Target) =
        SystemFonts.parseList(runFontShell(current, SystemFonts.listCommand))

    private fun canUseFontShell(current: Target): Boolean =
        toolbox.kind() != null || (current.isLocal && access.backend(BackendPreference.SHIZUKU) != null)

    private suspend fun runFontShell(current: Target, command: String): String {
        val shizuku = if (current.isLocal) access.backend(BackendPreference.SHIZUKU) else null
        if (shizuku == null) return runOnTarget(current, command)
        val result = shizuku.run(command)
        check(result.ok) { result.output.ifBlank { "Shizuku command failed (${result.code})" } }
        return result.output.trim()
    }

    private fun runFontOperation(description: String, announce: Boolean = true, operation: suspend (Target) -> Unit) {
        if (fontBusy) return
        fontBusy = true
        val current = target
        viewModelScope.launch {
            try {
                if (announce) fontLog.push("$description on ${current.label}…")
                operation(current)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                fontLog.push("Error: ${error.message}")
            } finally {
                fontBusy = false
                if (current != target) refreshSystemFonts()
            }
        }
    }

    suspend fun readBattery(current: Target) = withContext(Dispatchers.IO) {
        val backend = toolbox.kind()
        if (backend != null || !current.isLocal) {
            try {
                val output = runOnTarget(current, DeviceTelemetry.batteryCommand)
                check(DeviceTelemetry.hasBatteryDiagnostics(output)) { "The phone did not return battery diagnostics." }
                val source = if (current.isLocal) "${backend?.label ?: "Authorized"} shell" else "ADB shell"
                return@withContext DeviceTelemetry.remoteBattery(output, source)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (!current.isLocal) throw error
            }
        }
        DeviceTelemetry.battery(getApplication<Application>())
    }

    suspend fun readHardware(current: Target) = withContext(Dispatchers.IO) {
        val app = getApplication<Application>()
        if (current.isLocal) {
            val clocks = CpuClocks.local()
            val fallback = if (!clocks.complete && toolbox.kind() != null) {
                try {
                    CpuClocks.fromDiagnostics(runOnTarget(current, CpuClocks.command))
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    CpuClocks()
                }
            } else CpuClocks()
            DeviceTelemetry.hardware(app, readLocalChipTemperature(), clocks.withFallback(fallback))
        } else DeviceTelemetry.remoteHardware(app, runOnTarget(current, DeviceTelemetry.hardwareCommand))
    }

    suspend fun readLocalChipTemperature(): Float? = withContext(Dispatchers.IO) {
        ChipTemperature.local() ?: if (toolbox.kind() != null) {
            try {
                ChipTemperature.fromDiagnostics(
                    runOnTarget(Target.Local, ChipTemperature.command)
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
        } else null
    }

    private suspend fun runOnTarget(current: Target, command: String): String {
        val result = toolbox.run(if (current.isLocal) command else current.shell(command))
        check(result.ok) { result.output.ifBlank { "Command failed (${result.code})" } }
        return result.output.trim()
    }

    fun openApp(packageName: String, context: Context) {
        if (target.isLocal) {
            runCatching {
                context.packageManager.getLaunchIntentForPackage(packageName)?.let {
                    context.startActivity(it)
                }
            }
        } else {
            val current = target
            viewModelScope.launch(Dispatchers.IO) {
                toolbox.run(current.shell("monkey -p ${quote(packageName)} -c android.intent.category.LAUNCHER 1"))
            }
        }
    }

    var terminalMode by mutableStateOf(TerminalMode.SHELL)
    var terminalRunning by mutableStateOf(false)
        private set
    val terminal = mutableStateListOf<String>()
    val terminalHistory = mutableStateListOf<String>()
    private var terminalJob: Job? = null

    init {
        access.start()
        viewModelScope.launch {
            access.requestShizuku()
            access.requestRoot()
        }
    }

    override fun onCleared() {
        access.stop()
    }

    fun dismissFirstRun() {
        viewModelScope.launch {
            store.set(Keys.FIRST_RUN, false)
        }
    }

    var showChangelogDialog by mutableStateOf(false)
        private set

    var showFullChangelog by mutableStateOf(false)
        private set

    fun openChangelog(fullHistory: Boolean = false) {
        showFullChangelog = fullHistory
        showChangelogDialog = true
    }

    fun dismissChangelog(version: String) {
        showChangelogDialog = false
        updateLastVersion(version)
    }

    fun updateLastVersion(version: String) {
        viewModelScope.launch {
            store.set(Keys.LAST_VERSION, version)
        }
    }

    var installedApps by mutableStateOf<List<AppPackage>>(emptyList())
        private set
    var deletedApps by mutableStateOf<List<AppPackage>>(emptyList())
        private set
    var installedAppsTarget by mutableStateOf<Target?>(null)
        private set
    private var installedAppsUserId by mutableStateOf<Int?>(null)
    val appListUserId: Int? get() = installedAppsUserId.takeIf { installedAppsTarget == target }
    private var appRecoveryScope: File? = null
    var loadingApps by mutableStateOf(false)
        private set
    var debloatRunning by mutableStateOf(false)
        private set
    var restoringApps by mutableStateOf(false)
        private set
    val debloatLog = mutableStateListOf<String>()
    private val debloatArchive = DebloatArchive(getApplication<Application>())
    private val remoteAppIcons = RemoteAppIcons(getApplication<Application>(), toolbox)

    private data class AppInventory(
        val userId: Int?,
        val recoveryScope: File?,
        val installed: List<AppPackage>,
        val deleted: List<AppPackage>
    )

    private val packageRatings by lazy {
        loadPackageRatings(getApplication<Application>())
    }
    private val appDescriptions by lazy {
        loadAppDescriptions(getApplication<Application>())
    }

    fun loadInstalledApps() {
        if (loadingApps) return
        loadingApps = true
        val current = target
        viewModelScope.launch {
            try {
                val inventory = withContext(Dispatchers.IO) { readInstalledApps(current) }
                if (current == target) {
                    installedApps = inventory.installed
                    deletedApps = inventory.deleted
                    installedAppsTarget = current
                    installedAppsUserId = inventory.userId
                    appRecoveryScope = inventory.recoveryScope
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (current == target) {
                    installedApps = emptyList()
                    deletedApps = emptyList()
                    installedAppsTarget = null
                    installedAppsUserId = null
                    appRecoveryScope = null
                    debloatLog.push("Error loading apps: ${error.message}")
                }
            } finally {
                loadingApps = false
                if (current != target) loadInstalledApps()
            }
        }
    }

    private suspend fun Toolbox.activeAppUser(current: Target): Int =
        readAppCommand(current, "am get-current-user").toIntOrNull()?.takeIf { it >= 0 }
            ?: error("Could not identify the active Android user on ${current.label}.")

    private suspend fun Toolbox.readAppCommand(current: Target, command: String): String {
        val result = run(current.shell(command))
        check(result.ok) { result.output.ifBlank { "Command failed (${result.code})" } }
        return result.output.trim()
    }

    private suspend fun Toolbox.listAppPackages(
        current: Target,
        userId: Int,
        systemOnly: Boolean = false,
        includeUninstalled: Boolean = false
    ): Set<String> {
        val options = (if (systemOnly) "-s " else "") + (if (includeUninstalled) "-u " else "")
        val output = readAppCommand(current, "pm list packages ${options}--user $userId")
        return output.lineSequence().filter(String::isNotBlank).map { line ->
            check(line.startsWith("package:")) { "Could not list packages for Android user $userId: $line" }
            line.removePrefix("package:").trim()
        }.toSet()
    }

    private suspend fun readInstalledApps(current: Target): AppInventory {
        val app = getApplication<Application>()
        val pm = app.packageManager
        val system: Set<String>
        val packages: Set<String>
        val shell = if (!current.isLocal || toolbox.kind() != null) toolbox.pinned() else null
        val userId = shell?.activeAppUser(current)
        val scope = if (shell != null && userId != null) debloatArchive.scope(shell, current, userId) else null
        val saved = scope?.let(debloatArchive::labels).orEmpty()
        val flags = if (scope == null) 0 else PackageManager.MATCH_UNINSTALLED_PACKAGES
        val visible = if (current.isLocal) pm.getInstalledApplications(flags).associateBy { it.packageName }
            else emptyMap()
        if (shell != null && userId != null) {
            packages = shell.listAppPackages(current, userId)
            system = shell.listAppPackages(current, userId, systemOnly = true, includeUninstalled = true)
        } else {
            val flags = android.content.pm.ApplicationInfo.FLAG_SYSTEM or android.content.pm.ApplicationInfo.FLAG_UPDATED_SYSTEM_APP
            system = visible.values.filter { it.flags and flags != 0 }.mapTo(mutableSetOf()) { it.packageName }
            packages = visible.keys
        }
        val launchIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val launchable = if (current.isLocal) {
            pm.queryIntentActivities(launchIntent, 0).mapTo(mutableSetOf()) { it.activityInfo.packageName }
        } else if (shell != null && userId != null) {
            val command = "cmd package query-activities --brief --user $userId -a android.intent.action.MAIN -c android.intent.category.LAUNCHER"
            val component = Regex("""([a-zA-Z0-9_.]+)/[a-zA-Z0-9_.$]+""")
            shell.run(current.shell(command)).output.lineSequence()
                .mapNotNull { component.matchEntire(it.trim())?.groupValues?.get(1) }.toSet()
        } else emptySet()
        val ratings = packageRatings
        val descriptions = appDescriptions
        fun describe(packageName: String): AppPackage {
            val info = visible[packageName]
            val label = info?.loadLabel(pm)?.toString()?.takeIf(String::isNotBlank) ?: saved[packageName] ?: packageName
            val rating = ratings[packageName]
            val risk = if (packageName == app.packageName) RemovalRisk.UNSAFE
                else rating?.risk ?: RemovalRisk.UNLISTED
            val description = descriptions[packageName] ?: info?.let {
                runCatching { it.loadDescription(pm)?.toString()?.trim()?.takeIf(String::isNotEmpty) }.getOrNull()
            }
            val keepDataRequested = packageName !in packages && scope != null &&
                debloatArchive.requestedKeepData(scope, packageName)
            return AppPackage(packageName, label, packageName in system, risk, packageName in launchable,
                description, rating?.category, keepDataRequested)
        }
        val installed = packages.map(::describe).sortedBy { it.label.lowercase(java.util.Locale.ROOT) }
        val deleted = if (scope == null) emptyList() else {
            ((system + saved.keys) - packages).map(::describe).sortedBy { it.label.lowercase(java.util.Locale.ROOT) }
        }
        return AppInventory(userId, scope, installed, deleted)
    }

    suspend fun loadRemoteAppIcons(current: Target, packages: List<String>, size: Int, onIcon: (String, Bitmap) -> Unit) {
        if (current.isLocal || current != installedAppsTarget || current != target || packages.isEmpty()) return
        val userId = installedAppsUserId ?: return
        try {
            remoteAppIcons.load(current, userId, packages, size).collect { (name, icon) -> onIcon(name, icon) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            debloatLog.push("Could not read connected app icons: ${error.message}")
        }
    }

    suspend fun archivedAppIcon(current: Target, name: String, size: Int): Bitmap? {
        if (current != installedAppsTarget) return null
        val scope = appRecoveryScope ?: return null
        return withContext(Dispatchers.IO) { runCatching { debloatArchive.icon(scope, name, size) }.getOrNull() }
    }

    fun uninstallApps(packages: List<String>) = changeInstalledApps(packages, restore = false)

    fun restoreApps(packages: List<String>) = changeInstalledApps(packages, restore = true)

    private fun changeInstalledApps(packages: List<String>, restore: Boolean) {
        if (debloatRunning || loadingApps || installedAppsTarget != target || packages.isEmpty()) return
        val listed = (if (restore) deletedApps else installedApps).associateBy { it.packageName }
        if (!listed.keys.containsAll(packages)) return
        debloatRunning = true
        restoringApps = restore
        val currentTarget = target
        val reviewedUserId = installedAppsUserId
        val selected = packages.distinct()
        val reviewedScope = appRecoveryScope
        viewModelScope.launch {
            try {
                val shell = toolbox.pinned()
                val userId = shell.activeAppUser(currentTarget)
                check(userId == reviewedUserId) { "The app list is out of date for Android user $userId. Review the refreshed list and try again." }
                val scope = debloatArchive.scope(shell, currentTarget, userId)
                check(scope == reviewedScope) { "The connected phone changed. Review the refreshed app list and try again." }
                val results = mutableMapOf<String, String>()
                for (pkg in selected) {
                    val action = if (restore) "Restoring" else "Uninstalling"
                    debloatLog.push("$action $pkg for Android user $userId on ${currentTarget.label}…")
                    results[pkg] = try {
                        withContext(Dispatchers.IO) {
                            if (restore) {
                                debloatArchive.restore(shell, currentTarget, userId, scope, pkg)
                            } else {
                                val app = listed.getValue(pkg)
                                if (!app.isSystem) {
                                    debloatArchive.save(shell, currentTarget, userId, scope, pkg, app.label)
                                }
                                debloatArchive.recordKeepData(scope, pkg)
                                val command = currentTarget.shell("pm uninstall -k --user $userId ${quote(pkg)}")
                                val result = shell.run(command)
                                result.output.trim().ifBlank { "Exit code ${result.code}" }
                            }
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        error.message ?: "Command failed"
                    }
                    debloatLog.push("$pkg: ${results.getValue(pkg)}")
                }
                val installed = shell.listAppPackages(currentTarget, userId)
                check(installed.isNotEmpty()) { "Android returned an empty package list for user $userId." }
                val failed = selected.filter { (it in installed) != restore }
                withContext(Dispatchers.IO) {
                    // Installed packages already have a live APK; keep copies only while recovery is needed.
                    selected.filter { it in installed }.forEach { debloatArchive.remove(scope, it) }
                }
                val failedState = if (restore) "Still deleted" else "Still installed"
                failed.forEach { pkg -> debloatLog.push("$failedState: $pkg (${results.getValue(pkg)})") }
                val completed = if (restore) "Restored" else "Removed"
                debloatLog.push("$completed ${selected.size - failed.size} of ${selected.size} selected apps. ${failed.size} failed.")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                debloatLog.push("Could not complete or verify the batch: ${e.message}")
            } finally {
                debloatRunning = false
                restoringApps = false
                loadInstalledApps()
            }
        }
    }

    var updateChecking by mutableStateOf(false)
        private set
    var updateDownloading by mutableStateOf(false)
        private set
    var updateResultNote by mutableStateOf<String?>(null)
        private set
    var updateDownloadUrl by mutableStateOf<String?>(null)
        private set
    var updateRelease by mutableStateOf<ToolkitUpdates.Release?>(null)
        private set

    fun checkForUpdates(context: Context, downloadIfNew: Boolean = true) {
        if (updateChecking || updateDownloading) return
        updateChecking = true
        updateResultNote = null
        updateDownloadUrl = null
        updateRelease = null
        val current = settings.value
        viewModelScope.launch {
            try {
                updatePending = withContext(Dispatchers.IO) {
                    ToolkitUpdateInstaller.hasPending(context.applicationContext, current.allowUpdateDowngrade)
                }
                val result = withContext(Dispatchers.IO) {
                    ToolkitUpdates.check(
                        current.updateChannel == dev.aurora.toolkit.data.UpdateChannel.BETA,
                        dev.aurora.toolkit.ui.CURRENT_APP_VERSION
                    )
                }
                updateResultNote = result.note
                updateDownloadUrl = result.downloadUrl
                updateRelease = result.release
            } finally {
                updateChecking = false
            }
            if (downloadIfNew && updateDownloadUrl != null) downloadAndInstallUpdate(context)
        }
    }

    var downgradeRequest by mutableStateOf<ToolkitUpdateInstaller.DowngradeRequired?>(null)
        private set

    fun dismissDowngrade() {
        ToolkitUpdateInstaller.discard(getApplication<Application>())
        downgradeRequest = null
        updatePending = false
        updateResultNote = "Downgrade cancelled."
    }

    var updatePending by mutableStateOf(false)
        private set

    fun downloadAndInstallUpdate(context: Context) {
        val url = updateDownloadUrl ?: return
        runUpdateInstall(context, "Downloading update…") { ToolkitUpdateInstaller.open(it, url) }
    }

    fun downloadDowngrade(context: Context, release: ToolkitUpdates.Release) {
        if (!settings.value.allowUpdateDowngrade) return
        runUpdateInstall(context, "Downloading ${release.versionName}…") {
            ToolkitUpdateInstaller.openDowngrade(it, release.downloadUrl)
        }
    }

    fun updateWithFile(context: Context, uri: Uri) =
        runUpdateInstall(context, "Verifying update file…") { ToolkitUpdateInstaller.openFile(it, uri) }

    fun continueUpdate(context: Context, allowOlder: Boolean = false) =
        runUpdateInstall(context, "Opening update…") {
            if (allowOlder && settings.value.allowUpdateDowngrade) installDowngrade(it)
            else ToolkitUpdateInstaller.openPending(it)
        }

    private suspend fun installDowngrade(context: Context): String {
        val apk = ToolkitUpdateInstaller.verifiedDowngrade(context)
        val backend = checkNotNull(access.backend(settings.value.backend)) {
            "Grant Shizuku or root access, then continue the downgrade."
        }
        val temp = backend.run("mktemp /data/local/tmp/aurora-update.XXXXXXXX")
        val path = temp.output.trim()
        check(temp.ok && Regex("/data/local/tmp/aurora-update\\.[A-Za-z0-9]{8}").matches(path)) {
            "Could not stage the downgrade: ${temp.output}"
        }
        try {
            apk.inputStream().use { backend.write(path, it) }
            val result = backend.run("cmd package install -r -d ${dev.aurora.toolkit.core.quote(path)}")
            check(result.ok && result.output.lineSequence().any { it.trim() == "Success" }) {
                result.output.ifBlank { "Android blocked the downgrade." }
            }
            ToolkitUpdateInstaller.discard(context)
            return "Downgrade installed."
        } finally {
            withContext(kotlinx.coroutines.NonCancellable) {
                backend.run("rm -f ${dev.aurora.toolkit.core.quote(path)}")
            }
        }
    }

    private fun runUpdateInstall(context: Context, status: String, action: suspend (Context) -> String) {
        if (updateChecking || updateDownloading) return
        updateDownloading = true
        downgradeRequest = null
        updateResultNote = status
        val app = context.applicationContext
        viewModelScope.launch {
            try {
                updateResultNote = withContext(Dispatchers.IO) { action(app) }
            } catch (error: CancellationException) {
                throw error
            } catch (older: ToolkitUpdateInstaller.DowngradeRequired) {
                if (settings.value.allowUpdateDowngrade) {
                    downgradeRequest = older
                    updateResultNote = "The selected file is an older build."
                } else {
                    ToolkitUpdateInstaller.discard(app)
                    updateResultNote = "This is an older build. Turn on Enable downgrade in the updater menu to select it."
                }
            } catch (error: Exception) {
                updateResultNote = "Could not open update: ${error.message}"
            } finally {
                updatePending = withContext(Dispatchers.IO) {
                    ToolkitUpdateInstaller.hasPending(app, settings.value.allowUpdateDowngrade)
                }
                updateDownloading = false
            }
        }
    }

    fun unlockBetaUpdates() {
        viewModelScope.launch { store.unlockBetaUpdates() }
    }

    fun <T> set(key: Preferences.Key<T>, value: T) {
        viewModelScope.launch { store.set(key, value) }
    }

    fun clearWallpaper() {
        viewModelScope.launch { store.remove(Keys.WALLPAPER) }
    }

    fun setAccentColor(color: String?) {
        viewModelScope.launch {
            if (color == null) store.remove(Keys.ACCENT_COLOR)
            else store.set(Keys.ACCENT_COLOR, color)
        }
    }

    var launcherIcon by mutableStateOf(LauncherIcon.current(application))
        private set
    var launcherIconNote by mutableStateOf<String?>(null)
        private set

    fun changeLauncherIcon(icon: LauncherIcon) {
        launcherIconNote = try {
            LauncherIcon.apply(getApplication<Application>(), icon)
            "Icon updated. Your launcher may take a moment to refresh."
        } catch (error: Exception) {
            "Could not change icon: ${error.message}"
        }
        launcherIcon = LauncherIcon.current(getApplication<Application>())
    }

    fun resetSettings() {
        viewModelScope.launch {
            store.reset()
            if (launcherIcon != LauncherIcon.AURORA) changeLauncherIcon(LauncherIcon.AURORA)
        }
    }

    fun requestRoot() {
        viewModelScope.launch {
            access.resetRootCache()
            access.requestRoot()
        }
    }

    fun selectTarget(value: Target) {
        if (target != value) {
            systemBold = null
            systemFonts = emptyList()
            fontScale = "1.0"
        }
        target = value
    }

    private var lastDeviceScan = 0L

    fun refreshDevices(force: Boolean = true) {
        val now = android.os.SystemClock.elapsedRealtime()
        if (devicesBusy || (!force && lastDeviceScan > 0L && now - lastDeviceScan < 3_000L)) return
        lastDeviceScan = now
        devicesBusy = true
        viewModelScope.launch {
            deviceNote = null
            try {
                val output = toolbox.run("adb devices -l")
                check(output.ok) { output.output.ifBlank { "Could not list ADB devices" } }
                devices = parseAdbDevices(output.output)
                if (target.serial != null && devices.none { it.serial == target.serial }) {
                    target = Target.Local
                }
                if (devices.isEmpty()) {
                    if (toolbox.kind() == BackendKind.SHIZUKU) {
                        deviceNote = "No phones detected. Note: Shizuku runs as shell and cannot access USB devices (/dev/bus/usb). Use Root backend for USB adb, or connect via Wi-Fi."
                    } else {
                        deviceNote = "No phones detected over adb"
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                val output = error.message.orEmpty()
                deviceNote = if ("daemon" in output || "smartsocket" in output) {
                    "Toolkit couldn’t start its ADB server. Refresh phones to retry."
                } else output.lineSequence().firstOrNull { it.isNotBlank() }?.take(220) ?: "Could not list ADB devices."
            } finally {
                devicesBusy = false
            }
        }
    }

    fun refreshTools() {
        viewModelScope.launch {
            val backend = toolbox.kind()
            val current = runCatching { toolbox.scanTools() }.getOrDefault(emptyMap())
            if (backend == toolbox.kind()) toolStatus = current
        }
    }

    suspend fun mirrorScreen(target: Target, quality: MirrorQuality, surface: Surface, onSize: (Int, Int) -> Unit) {
        mirror.play(target, quality, surface, onSize)
    }

    fun importTool(tool: Tool, uri: Uri) = changeTool {
        val stream = getApplication<Application>().contentResolver.openInputStream(uri)
            ?: error("Could not read the selected binary")
        stream.use { toolbox.installTool(tool, it) }
    }

    fun removeTool(tool: Tool) = changeTool { toolbox.removeTool(tool) }

    private fun changeTool(action: suspend () -> Unit) {
        if (toolBusy) return
        toolBusy = true
        toolError = null
        viewModelScope.launch {
            try {
                action()
                toolStatus = toolbox.scanTools()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                toolError = error.message ?: "Could not change the binary"
            } finally {
                toolBusy = false
            }
        }
    }

    fun runChecks() {
        viewModelScope.launch {
            checking = true
            checkError = null
            val current = target
            runCatching {
                access.resetRootCache()
                rootReport = checks.root(current)
                val props = checks.props(current)
                deviceProps = props
                knoxReport = checks.knox(props)
            }.onFailure { checkError = it.message ?: "Check failed" }
            checking = false
        }
    }

    fun setSlot(slot: OdinSlot, uri: Uri) {
        slots[slot] = PickedFile(uri, UriPaths.displayName(getApplication<Application>(), uri))
    }

    fun clearSlot(slot: OdinSlot) {
        slots.remove(slot)
    }

    fun scanOdin() {
        viewModelScope.launch {
            scanning = true
            val result = runCatching { toolbox.run("odin4 -l") }
            val text = result.getOrNull()?.output ?: result.exceptionOrNull()?.message.orEmpty()
            odinDevices = if (result.getOrNull()?.ok == true) {
                Regex("""/dev/bus/usb/\d{3}/\d{3}""").findAll(text).map { it.value }.distinct().toList()
            } else emptyList()
            odinDevice = odinDevice?.takeIf { it in odinDevices } ?: odinDevices.singleOrNull()
            if (odinDevices.isEmpty()) {
                flashLog.push("No Download mode phone found")
                if (text.isNotBlank()) flashLog.push(text)
            } else {
                flashLog.push("Found ${odinDevices.size} phone(s) in Download mode")
            }
            scanning = false
        }
    }

    fun flash() {
        if (flashRunning || slots.isEmpty()) return
        val device = odinDevice ?: return
        val current = settings.value
        val selectedSlots = slots.toMap()
        val erase = eraseUserdata
        flashRunning = true
        viewModelScope.launch {
            val staged = mutableListOf<String>()
            var session: Toolbox? = null
            try {
                val host = toolbox.pinned()
                session = host
                val (source, binary) = host.executable(Tool.ODIN)
                val builtin = source == ToolSource.BUNDLED
                val flashStager = Stager(getApplication<Application>(), host)
                flashLog.push("Preparing files")
                val args = StringBuilder("${quote(binary)} -d ${quote(device)}")
                for ((slot, file) in selectedSlots.entries.sortedBy { it.key.ordinal }) {
                    val path = flashStager.pathFor(file.uri) { staged.add(it) }
                    flashLog.push("${slot.label}: ${file.name}")
                    args.append(" ${slot.flag} ${quote(path)}")
                }
                if (current.rebootAfterFlash && (!builtin || !current.validateBinaries)) args.append(" --reboot")
                if (current.validateBinaries) args.append(if (builtin) " --check-only" else " -V")
                if (!builtin && erase) args.append(" -e")
                host.stream(args.toString()).collect { flashLog.push(it) }
                flashLog.push(if (builtin && current.validateBinaries) "Validation completed" else "Flash completed")
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                flashLog.push("Error: ${error.message}")
            } finally {
                session?.let { removeStagedFiles(it, staged) }
                flashRunning = false
            }
        }
    }

    fun addApks(uris: List<Uri>) {
        uris.forEach { uri ->
            if (apks.none { it.uri == uri }) {
                apks.add(PickedFile(uri, UriPaths.displayName(getApplication<Application>(), uri)))
            }
        }
    }

    fun removeApk(file: PickedFile) {
        apks.remove(file)
    }

    fun install() {
        if (installRunning || apks.isEmpty()) return
        val current = target
        val context = getApplication<Application>()
        val files = apks.toList()
        val asSplit = installSplit
        if (asSplit && files.any { InstallFiles.isArchive(it.name) }) {
            installLog.push("Turn off the manual split option. Each bundle already contains its own APK set.")
            return
        }
        if (current.isLocal && !context.packageManager.canRequestPackageInstalls()) {
            val permission = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(permission)
            installLog.push("Allow Toolkit to install unknown apps in Android Settings, then tap Install again.")
            return
        }
        val flags = buildString {
            append("-r")
            if (installDowngrade) append(" -d")
            if (installGrant) append(" -g")
        }
        val jobs = if (asSplit) listOf(files) else files.map(::listOf).let { if (current.isLocal) it.take(1) else it }
        installRunning = true
        viewModelScope.launch {
            try {
                for (job in jobs) {
                    val title = if (job.size == 1) job.first().name else "${job.size} APKs as one split set"
                    installLog.push("Preparing $title for ${current.label}…")
                    val result = withContext(Dispatchers.IO) {
                        installFiles(context, current, job, flags)
                    }
                    installLog.push(result)
                    if (current.isLocal) apks.removeAll(job.toSet())
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                installLog.push("Installer error: ${e.message}")
            } finally {
                installRunning = false
            }
        }
    }

    private suspend fun installFiles(context: Context, target: Target, job: List<PickedFile>, flags: String): String {
        val directory = java.nio.file.Files.createTempDirectory(context.cacheDir.toPath(), "install-").toFile()
        val remoteFiles = mutableListOf<String>()
        var session: Toolbox? = null
        try {
            val files = job.flatMapIndexed { index, file ->
                val destination = File(directory, index.toString()).apply { check(mkdir()) }
                val input = context.contentResolver.openInputStream(file.uri) ?: error("Could not read ${file.name}.")
                input.use { InstallFiles.prepare(file.name, it, destination) }
            }
            if (target.isLocal) {
                InstallFiles.submit(context, files)
                return "Submitted ${files.size} APK(s) to Android. Confirm installation when prompted."
            }
            val host = toolbox.pinned()
            session = host
            files.forEach { apk ->
                remoteFiles.add(apk.inputStream().use { host.stage(it, apk.name) })
            }
            val subcommand = if (files.size == 1) "install" else "install-multiple"
            val args = remoteFiles.joinToString(" ") { quote(it) }
            val result = host.run("adb -s ${quote(target.serial.orEmpty())} $subcommand $flags $args")
            check(result.ok) { result.output.ifBlank { "ADB installer failed." } }
            return result.output.ifBlank { "Installation completed." }
        } finally {
            directory.deleteRecursively()
            session?.let { removeStagedFiles(it, remoteFiles) }
        }
    }

    private suspend fun removeStagedFiles(host: Toolbox, paths: List<String>) {
        if (paths.isEmpty()) return
        withContext(kotlinx.coroutines.NonCancellable) {
            runCatching { host.run("rm -f -- ${paths.joinToString(" ") { quote(it) }}") }
        }
    }

    fun powerCommandFor(action: PowerAction): String? = action.command(target, toolbox.kind())

    fun power(action: PowerAction) {
        val command = powerCommandFor(action) ?: return
        viewModelScope.launch {
            powerBusy = true
            powerLog.push("${action.label} on ${target.label}")
            val result = runCatching { toolbox.run(command) }
            result.onSuccess { powerLog.push(it.output.ifBlank { "Command sent" }) }
            result.onFailure { powerLog.push("Error: ${it.message}") }
            powerBusy = false
        }
    }

    var phonePresetBusy by mutableStateOf(false)
        private set
    var phonePresetTarget by mutableStateOf<Target?>(null)
        private set
    var phonePresetGroup by mutableStateOf<PhonePresetGroup?>(null)
        private set
    var phonePresetReading by mutableStateOf<PhonePresetReading?>(null)
        private set
    var phonePresetNote by mutableStateOf<String?>(null)
        private set

    fun runPhonePreset(group: PhonePresetGroup, option: PhonePresetOption? = null) {
        if (phonePresetBusy || terminalRunning) return
        val current = target
        phonePresetTarget = current
        phonePresetGroup = group
        phonePresetReading = null
        phonePresetNote = null
        phonePresetBusy = true
        viewModelScope.launch {
            try {
                val host = toolbox.pinned()
                val presets = PhoneUiPresets { command ->
                    val result = host.run(current.shell(command))
                    check(result.ok) { result.output.ifBlank { "Shell command failed (${result.code})" } }
                    result.output.trim()
                }
                if (option != null) phonePresetNote = presets.apply(group, option)
                phonePresetReading = presets.read(group)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                phonePresetNote = error.message ?: "Phone preset unavailable"
            } finally {
                phonePresetBusy = false
            }
        }
    }

    fun runTerminal(input: String) {
        val line = input.trim()
        if (line.isEmpty() || terminalRunning || phonePresetBusy) return
        if (line == "clear") {
            terminal.clear()
            return
        }
        terminalHistory.remove(line)
        terminalHistory.add(0, line)
        repeat((terminalHistory.size - 12).coerceAtLeast(0)) { terminalHistory.removeAt(terminalHistory.lastIndex) }
        val cap = settings.value.terminalMaxLines
        val command = when (terminalMode) {
            TerminalMode.SHELL -> target.shell(line)
            TerminalMode.ADB -> "adb $line"
        }
        terminal.push(if (terminalMode == TerminalMode.ADB) "adb> $line" else "\$ $line", cap)
        terminalJob = viewModelScope.launch {
            terminalRunning = true
            try {
                toolbox.stream(command).collect { terminal.push(it, cap) }
            } catch (e: CancellationException) {
                terminal.push("^C", cap)
                throw e
            } catch (e: Exception) {
                terminal.push("Error: ${e.message}", cap)
            } finally {
                terminalRunning = false
            }
        }
    }

    fun stopTerminal() {
        terminalJob?.cancel()
    }
}
