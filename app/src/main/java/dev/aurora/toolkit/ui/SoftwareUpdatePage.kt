package dev.aurora.toolkit.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.aurora.toolkit.ToolkitViewModel
import dev.aurora.toolkit.data.Keys
import dev.aurora.toolkit.data.UpdateChannel

@Composable
fun SoftwareUpdatePage(vm: ToolkitViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val settings by vm.settings.collectAsStateWithLifecycle()
    val busy = vm.updateChecking || vm.updateDownloading
    val pickUpdate = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.updateWithFile(context, uri)
    }

    vm.downgradeRequest?.let { update ->
        AlertDialog(
            onDismissRequest = vm::dismissDowngrade,
            title = { Text("Downgrade to ${update.incoming}?") },
            text = { Text("Installed version is ${update.installed}. Older builds may have trouble reading newer settings. Android may block this downgrade.") },
            confirmButton = { SiteButton("Continue downgrade", { vm.continueUpdate(context, allowOlder = true) }, danger = true) },
            dismissButton = { SiteButton("Cancel", vm::dismissDowngrade) }
        )
    }

    PageColumn("Software update", "Toolkit $CURRENT_APP_VERSION") {
        SiteButton("Back to Settings", onBack)
        GlassCard(title = "GitHub Releases") {
            ChoiceRow("Update channel", UpdateChannel.entries, settings.updateChannel, { it.label }) {
                vm.set(Keys.UPDATE_CHANNEL, it.name)
            }
            SiteButton("Check for updates", { vm.checkForUpdates(context) }, enabled = !busy)
            if (vm.updateDownloadUrl != null && !vm.updatePending && !busy) {
                SiteButton("Retry download", { vm.downloadAndInstallUpdate(context) })
            }
        }
        GlassCard(title = "Install from a file") {
            Muted("Choose a signed Toolkit .atk or APK. The app checks the version before opening Android’s installer.")
            SiteButton("Update with File", { pickUpdate.launch(arrayOf("*/*")) }, enabled = !busy)
        }
        val showStatus = busy || vm.updatePending || vm.updateResultNote != null
        val motion = LocalInterfaceMotion.current
        AnimatedVisibility(
            visible = showStatus,
            enter = if (motion) fadeIn() else EnterTransition.None,
            exit = if (motion) fadeOut() else ExitTransition.None
        ) {
            GlassCard(title = "Update status") {
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                vm.updateResultNote?.let { Text(it, color = MaterialTheme.colorScheme.onSurface) }
                if (vm.updatePending) {
                    SiteButton("Continue Update", { vm.continueUpdate(context) }, enabled = !busy)
                }
            }
        }
    }
}
