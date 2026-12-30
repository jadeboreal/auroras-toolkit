package dev.aurora.toolkit.ui

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import dev.aurora.toolkit.core.ShizukuPairingService
import dev.aurora.toolkit.core.ADB_CONNECT_SERVICE
import dev.aurora.toolkit.core.findLocalAdbPort
import dev.aurora.toolkit.core.EmbeddedShizuku
import dev.aurora.toolkit.core.EmbeddedStart
import dev.aurora.toolkit.core.ShizukuPermissions
import android.content.pm.PackageInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ShizukuPage() {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val binder by EmbeddedShizuku.binder.collectAsStateWithLifecycle()
    val status by EmbeddedShizuku.status.collectAsStateWithLifecycle()
    fun beginPairing() {
        try {
            ContextCompat.startForegroundService(context, Intent(context, ShizukuPairingService::class.java))
            context.startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
        } catch (_: Exception) {
            EmbeddedShizuku.reportStatus("Could not open wireless debugging setup.")
        }
    }
    val pairingPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) beginPairing()
        else EmbeddedShizuku.reportStatus("Allow notifications to enter the pairing code.")
    }
    val notification = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    var mode by rememberSaveable { mutableStateOf(EmbeddedStart.WIRELESS) }
    var busy by remember { mutableStateOf(false) }
    var allowedApps by remember { mutableStateOf<List<PackageInfo>>(emptyList()) }
    var permissionError by remember { mutableStateOf<String?>(null) }
    var refreshPermissions by remember { mutableStateOf(0) }
    var revokeApp by remember { mutableStateOf<PackageInfo?>(null) }
    var watchdog by remember { mutableStateOf(EmbeddedShizuku.watchdogEnabled(context)) }
    var boot by remember { mutableStateOf(EmbeddedShizuku.bootEnabled(context)) }
    val wirelessSupported = EmbeddedShizuku.supportsWireless(context)

    fun run(action: suspend () -> Unit) {
        busy = true
        scope.launch {
            try {
                action()
            } finally {
                busy = false
            }
        }
    }

    LaunchedEffect(binder, refreshPermissions) {
        allowedApps = emptyList()
        permissionError = null
        if (binder != null) {
            try {
                allowedApps = withContext(Dispatchers.IO) {
                    ShizukuPermissions.allowedApps().sortedBy { it.packageName }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                permissionError = error.message ?: "Could not load allowed apps."
            }
        }
    }

    revokeApp?.let { app ->
        FrostedAlertDialog(
            onDismissRequest = { revokeApp = null },
            title = { Text("Revoke Shizuku access?") },
            text = { Text("This removes access for ${app.packageName} and any apps sharing its Android UID.") },
            confirmButton = {
                SiteButton("Revoke", {
                    revokeApp = null
                    run {
                        try {
                            val uid = checkNotNull(app.applicationInfo).uid
                            if (withContext(Dispatchers.IO) { ShizukuPermissions.revoke(uid) }) refreshPermissions++
                            else permissionError = "This app no longer has access. Refresh the list."
                        } catch (error: CancellationException) {
                            throw error
                        } catch (error: Exception) {
                            permissionError = error.message ?: "Could not revoke Shizuku access."
                        }
                    }
                }, danger = true)
            },
            dismissButton = { SiteButton("Cancel", { revokeApp = null }) }
        )
    }

    PageColumn("Shizuku", "Manage Toolkit’s built-in Shizuku Next service") {
        GlassCard(title = "Service") {
            StatusBadge(if (binder != null) "Running" else "Stopped", if (binder != null) Tone.GOOD else Tone.NEUTRAL)
            status?.let { Muted(it) }
            SiteButton("Stop service", { run { EmbeddedShizuku.stop(context) } }, enabled = (binder != null || EmbeddedShizuku.wasEnabled(context)) && !busy)
        }
        GlassCard(title = "Allowed apps") {
            when {
                binder == null -> Muted("Start built-in Shizuku to see apps with access.")
                permissionError != null -> Muted(checkNotNull(permissionError))
                allowedApps.isEmpty() -> Muted("No apps with Shizuku access.")
            }
            allowedApps.forEach { app ->
                val info = app.applicationInfo
                Text(info?.loadLabel(context.packageManager)?.toString() ?: app.packageName, preserveCase = true)
                Muted(app.packageName)
                if (info != null) InfoRow("Android user", (info.uid / 100000).toString())
                SiteButton("Revoke access", { revokeApp = app }, enabled = !busy && binder != null)
            }
            SiteButton("Refresh allowed apps", { refreshPermissions++ }, enabled = binder != null && !busy)
        }
        GlassCard(title = "Start Shizuku") {
            ChoiceRow("Start method", EmbeddedStart.entries, mode, { it.label }, enabled = !busy) { mode = it }
            when (mode) {
                EmbeddedStart.WIRELESS -> {
                    if (wirelessSupported) {
                        Muted("In Wireless debugging, choose Pair device with pairing code. Enter the six-digit code in Toolkit’s notification.")
                        SiteButton("Pair this phone", {
                            if (NotificationManagerCompat.from(context).areNotificationsEnabled()) beginPairing()
                            else if (Build.VERSION.SDK_INT >= 33) pairingPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                            else EmbeddedShizuku.reportStatus("Enable Toolkit notifications in Android Settings to pair.")
                        }, enabled = !busy && binder == null)
                        SiteButton("Start wireless", {
                            run {
                                EmbeddedShizuku.reportStatus("Finding wireless debugging on this phone")
                                val port = findLocalAdbPort(context, ADB_CONNECT_SERVICE, 12_000)
                                if (port == null) EmbeddedShizuku.reportStatus("No local wireless debugging service found. Turn on Wireless debugging first.")
                                else EmbeddedShizuku.start(context, EmbeddedStart.WIRELESS, port)
                            }
                        }, enabled = !busy && binder == null)
                    } else Muted("Wireless start requires Android 11 or newer and a compatible bundled ADB binary.")
                }
                EmbeddedStart.ROOT -> {
                    Muted("Approve Toolkit in your root manager when prompted.")
                    SiteButton("Start with root", { run { EmbeddedShizuku.start(context, mode) } },
                        enabled = !busy && binder == null)
                }
                EmbeddedStart.LOCAL_ADB -> {
                    Muted("Connect to an ADB listener you already enabled locally on port 5555. Android may ask you to approve Toolkit’s fingerprint.")
                    SiteButton("Connect to local ADB", { run { EmbeddedShizuku.start(context, EmbeddedStart.LOCAL_ADB) } },
                        enabled = !busy && binder == null && wirelessSupported)
                }
                EmbeddedStart.USB -> {
                    Muted("Enable USB debugging, connect a computer with ADB, and approve its fingerprint on the phone. Then run this command on the computer.")
                    SiteButton("Open USB debugging settings", {
                        context.startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
                    })
                    val command = EmbeddedShizuku.usbCommand(context)
                    SelectionContainer { Text(command, preserveCase = true) }
                    SiteButton("Copy USB command", { clipboard.setText(AnnotatedString(command)) })
                }
            }
        }
        GlassCard(title = "Recovery") {
            SwitchSetting("Watchdog", watchdog, { enabled ->
                watchdog = enabled
                if (enabled && Build.VERSION.SDK_INT >= 33) notification.launch(Manifest.permission.POST_NOTIFICATIONS)
                EmbeddedShizuku.setWatchdog(context, enabled)
            }, "Recover an unexpectedly stopped root or wireless session. A notification is shown while monitoring.")
            SwitchSetting("Start on boot", boot, { enabled ->
                boot = enabled
                EmbeddedShizuku.setBoot(context, enabled)
            }, "Reuse the last successful root or wireless start after unlocking. Wireless debugging must still be enabled and reachable.")
        }
    }
}
