package dev.aurora.toolkit.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.aurora.toolkit.ToolkitUpdates
import dev.aurora.toolkit.ToolkitViewModel
import dev.aurora.toolkit.data.Keys
import dev.aurora.toolkit.data.UpdateChannel
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import android.widget.Toast
import kotlinx.coroutines.withContext

@Composable
fun SoftwareUpdatePage(vm: ToolkitViewModel, onBack: () -> Unit, onAbout: () -> Unit) {
    val context = LocalContext.current
    val settings by vm.settings.collectAsStateWithLifecycle()
    val busy = vm.updateChecking || vm.updateDownloading
    var menuOpen by rememberSaveable { mutableStateOf(false) }
    var releasesOpen by rememberSaveable { mutableStateOf(false) }
    var downgradePickerOpen by rememberSaveable { mutableStateOf(false) }
    var bannerTaps by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(settings.updateChannel) {
        snapshotFlow { vm.updateChecking || vm.updateDownloading }.first { !it }
        vm.checkForUpdates(context, downloadIfNew = false)
    }
    val pickUpdate = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.updateWithFile(context, uri)
    }

    vm.downgradeRequest?.let { update ->
        FrostedAlertDialog(
            onDismissRequest = vm::dismissDowngrade,
            title = { Text("Downgrade to ${update.incoming}?") },
            text = { Text("Installed version is ${update.installed}. Older builds may have trouble reading newer settings. Android may block this downgrade.") },
            confirmButton = { SiteButton("Continue downgrade", { vm.continueUpdate(context, allowOlder = true) }, danger = true) },
            dismissButton = { SiteButton("Cancel", vm::dismissDowngrade) }
        )
    }

    if (downgradePickerOpen && settings.allowUpdateDowngrade) {
        DowngradePicker(
            enabled = !busy,
            onDismiss = { downgradePickerOpen = false },
            onSelect = { release ->
                downgradePickerOpen = false
                vm.downloadDowngrade(context, release)
            }
        )
    }

    if (releasesOpen) {
        FrostedAlertDialog(
            onDismissRequest = { releasesOpen = false },
            title = {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("GitHub releases", modifier = Modifier.weight(1f))
                    Box(Modifier.offset(x = 8.dp)) { CloseButton { releasesOpen = false } }
                }
            },
            text = {
                ChoiceRow("Update channel", if (settings.betaUpdatesUnlocked) UpdateChannel.entries else listOf(UpdateChannel.STABLE), settings.updateChannel, { it.label }, enabled = !busy) {
                    vm.set(Keys.UPDATE_CHANNEL, it.name)
                }
            },
            confirmButton = {
                SiteButton("Check for updates", {
                    releasesOpen = false
                    vm.checkForUpdates(context)
                }, enabled = !busy)
            }
        )
    }

    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.weight(1f)) {
            PageColumn(title = null) {
                UpdateHeader("Software update", Page.SOFTWARE_UPDATE, onBack) {
                    Box {
                        IconButton(onClick = { menuOpen = true },
                            modifier = Modifier.semantics { contentDescription = "Update menu" }) {
                            Text("☰", style = MaterialTheme.typography.titleLarge)
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(text = { Text("Install from a file") }, enabled = !busy, onClick = {
                                menuOpen = false
                                pickUpdate.launch(arrayOf("*/*"))
                            })
                            DropdownMenuItem(text = { Text("GitHub releases") }, onClick = {
                                menuOpen = false
                                releasesOpen = true
                            })
                            DropdownMenuItem(
                                text = { Text("Enable downgrade") },
                                onClick = { vm.set(Keys.ALLOW_UPDATE_DOWNGRADE, !settings.allowUpdateDowngrade) },
                                enabled = !busy,
                                trailingIcon = {
                                    Switch(checked = settings.allowUpdateDowngrade, onCheckedChange = null, enabled = !busy)
                                }
                            )
                            DropdownMenuItem(text = { Text("About version") }, onClick = {
                                menuOpen = false
                                onAbout()
                            })
                        }
                    }
                }

                UpdateReleaseBanner(
                    vm.updateRelease,
                    available = vm.updateDownloadUrl != null,
                    onBannerTap = if (!settings.betaUpdatesUnlocked && !busy) ({
                        bannerTaps++
                        if (bannerTaps == 7) {
                            vm.unlockBetaUpdates()
                            bannerTaps = 0
                            Toast.makeText(context, "Beta update channel unlocked", Toast.LENGTH_SHORT).show()
                        }
                    }) else null
                )

                GlassCard(title = "Update status") {
                    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text(vm.updateResultNote ?: "Open the update menu to check GitHub or install a signed update file.",
                        color = MaterialTheme.colorScheme.onSurface)
                    if (vm.updatePending && vm.downgradeRequest == null) {
                        SiteButton("Continue update", { vm.continueUpdate(context) }, enabled = !busy)
                    } else if (vm.updateDownloadUrl != null && !busy) {
                        SiteButton("Download update", { vm.downloadAndInstallUpdate(context) })
                    }
                }
            }
        }
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (settings.allowUpdateDowngrade) {
                SiteButton(
                    "Do you want to downgrade?",
                    { downgradePickerOpen = true },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                    danger = true
                )
            }
            SiteButton(
                "Check for updates",
                { vm.checkForUpdates(context, downloadIfNew = false) },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun UpdateReleaseBanner(release: ToolkitUpdates.Release?, available: Boolean, onBannerTap: (() -> Unit)?) {
    val palette = LocalPalette.current
    var expanded by rememberSaveable(release?.versionName) { mutableStateOf(available) }
    val lines = remember(release?.notes) {
        release?.notes.orEmpty().lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
    }
    val bannerBackground = if (palette.onButton == Color.Black) Modifier.background(palette.button)
        else Modifier.background(Brush.horizontalGradient(listOf(palette.button, palette.link.copy(alpha = 0.30f))))
    GlassCard {
        Column(
            Modifier.fillMaxWidth().clip(shape()).then(bannerBackground)
                .then(if (onBannerTap != null) Modifier.clickable(onClick = onBannerTap) else Modifier).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(if (available) "Update available" else if (release == null) "Installed version" else "Latest channel release", color = palette.onButton,
                style = MaterialTheme.typography.labelLarge)
            Text(release?.versionName ?: CURRENT_APP_VERSION, preserveCase = true, color = palette.onButton,
                style = MaterialTheme.typography.headlineMedium)
        }
        if (release == null) return@GlassCard
        SiteButton(
            if (expanded) "Hide update changes" else "What's new?",
            { expanded = !expanded },
            modifier = Modifier.fillMaxWidth()
        )
        if (expanded) {
            if (lines.isEmpty()) {
                Muted("No release notes were provided.")
            } else {
                lines.forEach { line ->
                    val clean = line.trimStart('#').trim().removePrefix("- ").removePrefix("* ")
                        .replace("**", "").replace("`", "")
                    if (line.startsWith("#")) {
                        Text(clean, preserveCase = true, style = MaterialTheme.typography.titleSmall)
                    } else {
                        val bullet = if (line.startsWith("- ") || line.startsWith("* ")) "• " else ""
                        Text(bullet + clean, preserveCase = true, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun DowngradePicker(
    enabled: Boolean,
    onDismiss: () -> Unit,
    onSelect: (ToolkitUpdates.Release) -> Unit
) {
    var attempt by rememberSaveable { mutableIntStateOf(0) }
    val result by produceState<Result<List<ToolkitUpdates.Release>>?>(null, attempt) {
        value = null
        value = try {
            Result.success(withContext(Dispatchers.IO) { ToolkitUpdates.downgrades(CURRENT_APP_VERSION) })
        } catch (error: IOException) {
            Result.failure(error)
        }
    }
    val loaded = result
    val releases = loaded?.getOrNull().orEmpty()
    FrostedAlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Which version do you want to downgrade to?", modifier = Modifier.weight(1f))
                CloseButton(onDismiss)
            }
        },
        text = {
            when {
                loaded == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                loaded.isFailure -> Text("Could not load older releases. ${loaded.exceptionOrNull()?.message.orEmpty()}")
                releases.isEmpty() -> Text("No older v2 releases with an update file are available.")
                else -> LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(releases, key = { it.versionName }) { release ->
                        SiteButton(
                            release.versionName,
                            { onSelect(release) },
                            enabled = enabled,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        },
        confirmButton = {
            if (loaded?.isFailure == true) SiteButton("Retry", { attempt++ })
        }
    )
}

@Composable
fun AboutVersionPage(onBack: () -> Unit) {
    PageColumn(title = null) {
        UpdateHeader("About version", Page.ABOUT_VERSION, onBack)
        GlassCard {
            InfoRow("App version", CURRENT_APP_VERSION, preserveCase = true)
            InfoRow("Updater version", ToolkitUpdates.UPDATER_VERSION, preserveCase = true)
        }
    }
}

@Composable
private fun UpdateHeader(title: String, page: Page, onBack: () -> Unit, actions: @Composable () -> Unit = {}) {
    Box(Modifier.fillMaxWidth().clip(shape())) {
        FrostedBackdrop(Modifier.matchParentSize())
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, modifier = Modifier.semantics { contentDescription = "Back" }) {
                Text("<", style = MaterialTheme.typography.titleLarge)
            }
            Row(
                Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TabIcon(page, MaterialTheme.colorScheme.primary, 24.dp)
                Text(title, style = MaterialTheme.typography.titleLarge)
            }
            actions()
        }
    }
}
