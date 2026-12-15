package dev.aurora.toolkit.ui

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.aurora.toolkit.core.EmbeddedShizuku
import dev.aurora.toolkit.core.EmbeddedStart
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ShizukuPage() {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val binder by EmbeddedShizuku.binder.collectAsStateWithLifecycle()
    val status by EmbeddedShizuku.status.collectAsStateWithLifecycle()
    val notification = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    var mode by rememberSaveable { mutableStateOf(EmbeddedStart.WIRELESS) }
    var pairedPort by rememberSaveable { mutableStateOf("") }
    var debuggingPort by rememberSaveable { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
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

    PageColumn("Shizuku", "Manage Toolkit’s built-in Shizuku Next service") {
        GlassCard(title = "Service") {
            StatusBadge(if (binder != null) "Running" else "Stopped", if (binder != null) Tone.GOOD else Tone.NEUTRAL)
            status?.let { Muted(it) }
            SiteButton("Stop service", { run { EmbeddedShizuku.stop(context) } }, enabled = (binder != null || EmbeddedShizuku.wasEnabled(context)) && !busy)
        }
        GlassCard(title = "Start Shizuku") {
            ChoiceRow("Start method", EmbeddedStart.entries, mode, { it.label }, enabled = !busy) { mode = it }
            when (mode) {
                EmbeddedStart.WIRELESS -> {
                    if (wirelessSupported) {
                        Muted("Open Wireless debugging and choose Pair device with pairing code. Keep the pairing dialog open using split screen. Use its port and six-digit code, then enter the separate debugging port from the main screen.")
                        SiteButton("Open developer options", {
                            context.startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
                        }, enabled = !busy)
                        PortField("Pairing port", pairedPort, { pairedPort = it }, !busy)
                        OutlinedTextField(code, { code = it.filter { digit -> digit in '0'..'9' }.take(6) },
                            Modifier.fillMaxWidth(), label = { Text("Pairing code") }, singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            visualTransformation = PasswordVisualTransformation(), enabled = !busy, shape = shape())
                        val pairPort = pairedPort.toIntOrNull()?.takeIf { it in 1..65535 }
                        SiteButton("Pair", {
                            val enteredCode = code
                            code = ""
                            run { EmbeddedShizuku.pair(context, checkNotNull(pairPort), enteredCode) }
                        }, enabled = !busy && pairPort != null && code.length == 6)
                        PortField("Debugging port", debuggingPort, { debuggingPort = it }, !busy)
                        val port = debuggingPort.toIntOrNull()?.takeIf { it in 1..65535 }
                        SiteButton("Start service", { run { EmbeddedShizuku.start(context, mode, port) } },
                            enabled = !busy && binder == null && port != null)
                    } else Muted("Wireless start is available on ARM64 phones with Android 11 or newer.")
                }
                EmbeddedStart.ROOT -> {
                    Muted("Approve Toolkit in your root manager when prompted.")
                    SiteButton("Start with root", { run { EmbeddedShizuku.start(context, mode) } },
                        enabled = !busy && binder == null)
                }
                EmbeddedStart.USB -> {
                    Muted("Connect an authorized computer with ADB and run this command there.")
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

@Composable
private fun PortField(label: String, value: String, change: (String) -> Unit, enabled: Boolean) {
    OutlinedTextField(value, { change(it.filter { digit -> digit in '0'..'9' }.take(5)) },
        Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), enabled = enabled, shape = shape())
}
