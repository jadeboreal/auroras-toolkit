package dev.aurora.toolkit.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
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

    PageColumn("Software update", "Aurora Toolkit $CURRENT_APP_VERSION") {
        SiteButton("Back to Settings", onBack)
        GlassCard(title = "GitHub Releases") {
            ChoiceRow("Update channel", UpdateChannel.entries, settings.updateChannel, { it.label }) {
                vm.set(Keys.UPDATE_CHANNEL, it.name)
            }
            SiteButton("Check for updates", vm::checkForUpdates, enabled = !busy)
            if (vm.updateDownloadUrl != null) {
                SiteButton("Download & Install Update", { vm.downloadAndInstallUpdate(context) }, enabled = !busy)
            }
        }
        GlassCard(title = "Install from a file") {
            Muted("Choose a newer signed Aurora Toolkit .atk or APK file.")
            SiteButton("Update with File", { pickUpdate.launch(arrayOf("*/*")) }, enabled = !busy)
        }
        if (busy || vm.updatePending || vm.updateResultNote != null) {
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
