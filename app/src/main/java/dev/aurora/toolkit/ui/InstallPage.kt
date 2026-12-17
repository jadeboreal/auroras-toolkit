package dev.aurora.toolkit.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.aurora.toolkit.ToolkitViewModel

@Composable
fun InstallPage(vm: ToolkitViewModel) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    if (searchOpen) ApkSearchDialog { searchOpen = false }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        vm.addApks(uris)
    }

    PageColumn("Install", "Install apps on this phone or a connected one") {
        TargetCard(vm)

        GlassCard(title = "App files") {
            Muted("Supports APK, ATK, APKM, compatible APKS, and APK-only XAPK or ZIP bundles.")
            if (vm.apks.isEmpty()) Muted("No files selected")
            vm.apks.toList().forEach { file ->
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = file.name,
                        preserveCase = true,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    SiteButton("Remove", { vm.removeApk(file) }, enabled = !vm.installRunning)
                }
            }
            SiteButton("Add app files", { picker.launch(arrayOf("*/*")) }, enabled = !vm.installRunning)
            SiteButton("Search APK online", { searchOpen = true }, enabled = !vm.installRunning)
        }

        GlassCard(title = "Options") {
            SwitchSetting(
                title = "Install as one split set",
                description = "For base and split APKs of the same app",
                checked = vm.installSplit,
                onChange = { vm.installSplit = it }
            )
            if (!vm.target.isLocal) {
                SwitchSetting(
                    title = "Allow downgrade",
                    checked = vm.installDowngrade,
                    onChange = { vm.installDowngrade = it }
                )
                SwitchSetting(
                    title = "Grant all permissions",
                    checked = vm.installGrant,
                    onChange = { vm.installGrant = it }
                )
            }
        }

        SiteButton(
            text = if (vm.installRunning) "Installing" else "Install on ${vm.target.label}",
            onClick = vm::install,
            enabled = vm.apks.isNotEmpty() && !vm.installRunning,
            modifier = Modifier.fillMaxWidth()
        )

        LogCard("Output", vm.installLog, settings.terminalFontSize, onClear = { vm.installLog.clear() })
    }
}

@Composable
private fun ApkSearchDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }
    var browserUnavailable by rememberSaveable { mutableStateOf(false) }

    fun search(fdroid: Boolean) {
        val target = query.trim()
        if (target.isEmpty()) return
        val provider = if (fdroid) "https://search.f-droid.org/" else "https://duckduckgo.com/"
        val uri = Uri.parse(provider).buildUpon()
            .appendQueryParameter("q", if (fdroid) target else "$target APK")
            .build()
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, uri))
            onDismiss()
        } catch (_: ActivityNotFoundException) {
            browserUnavailable = true
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Search APK online") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("App name or package ID") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { search(fdroid = false) })
                )
                Muted("Results open in your browser. After downloading, choose the file in Add app files.")
                if (browserUnavailable) Text("No browser is available to open the search.")
            }
        },
        confirmButton = { SiteButton("Search the web", { search(fdroid = false) }, enabled = query.isNotBlank()) },
        dismissButton = { SiteButton("Search F-Droid", { search(fdroid = true) }, enabled = query.isNotBlank()) }
    )
}
