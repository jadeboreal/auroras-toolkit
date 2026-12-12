package dev.aurora.toolkit.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.aurora.toolkit.ToolkitViewModel
import dev.aurora.toolkit.data.RemovalRisk

private enum class AppType(val label: String) { ALL("All apps"), USER("User"), SYSTEM("System") }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DebloatDialog(vm: ToolkitViewModel, onDismiss: () -> Unit) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val target = vm.target
    var search by remember { mutableStateOf("") }
    var type by remember { mutableStateOf(AppType.ALL) }
    var riskFilter by remember { mutableStateOf<RemovalRisk?>(null) }
    val selected = remember(target) { mutableStateListOf<String>() }
    val apps = vm.installedApps

    LaunchedEffect(apps) {
        selected.retainAll(apps.mapTo(mutableSetOf()) { it.packageName })
    }
    val filtered = remember(apps, search, type, riskFilter) {
        apps.filter { app ->
            val matchesText = app.label.contains(search, ignoreCase = true) ||
                app.packageName.contains(search, ignoreCase = true)
            val matchesType = when (type) {
                AppType.ALL -> true
                AppType.SYSTEM -> app.isSystem
                AppType.USER -> !app.isSystem
            }
            matchesText && matchesType && (riskFilter == null || app.removalRisk == riskFilter)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Column(
            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
                .safeDrawingPadding().imePadding().padding(horizontal = 14.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Debloat & App Manager", style = MaterialTheme.typography.titleLarge)
                    Text(target.label, style = MaterialTheme.typography.labelMedium, color = Base.muted)
                }
                SiteButton("Close", onDismiss)
            }
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Search apps") },
                singleLine = true,
                shape = shape()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                AppType.entries.forEach { option ->
                    FilterChip(selected = type == option, onClick = { type = option }, label = { Text(option.label) }, shape = shape())
                }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(selected = riskFilter == null, onClick = { riskFilter = null }, label = { Text("All removal levels") }, shape = shape())
                RemovalRisk.entries.forEach { level ->
                    FilterChip(selected = riskFilter == level, onClick = { riskFilter = level }, label = { Text(level.label) }, shape = shape())
                }
            }

            if (vm.loadingApps) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else {
                Text(
                    "${filtered.size} apps · ${selected.size} selected",
                    style = MaterialTheme.typography.labelMedium,
                    color = Base.muted
                )
                LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (filtered.isEmpty()) item { Muted("No apps match these filters.") }
                    items(filtered, key = { it.packageName }) { app ->
                        GlassCard {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(app.label, style = MaterialTheme.typography.titleMedium)
                                    if (app.label != app.packageName) {
                                        Text(app.packageName, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                            style = MaterialTheme.typography.bodySmall, color = Base.muted)
                                    }
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        StatusBadge(if (app.isSystem) "System app" else "User app", Tone.NEUTRAL)
                                        val tone = when (app.removalRisk) {
                                            RemovalRisk.RECOMMENDED -> Tone.GOOD
                                            RemovalRisk.ADVANCED, RemovalRisk.EXPERT -> Tone.WARN
                                            RemovalRisk.UNSAFE -> Tone.BAD
                                            RemovalRisk.UNLISTED -> Tone.NEUTRAL
                                        }
                                        StatusBadge(app.removalRisk.label, tone)
                                    }
                                }
                                SiteButton("Open", { vm.openApp(app.packageName, context) })
                                Checkbox(
                                    checked = app.packageName in selected,
                                    onCheckedChange = { checked ->
                                        if (checked) selected.add(app.packageName) else selected.remove(app.packageName)
                                    },
                                    enabled = !vm.debloatRunning,
                                    modifier = Modifier.semantics { contentDescription = "Select ${app.label}" }
                                )
                            }
                        }
                    }
                }
            }

            if (vm.debloatLog.isNotEmpty()) LogView(vm.debloatLog, settings.terminalFontSize, maxHeight = 82.dp)
            SiteButton(
                text = if (vm.debloatRunning) "Uninstalling…" else "Uninstall selected (${selected.size})",
                onClick = { vm.uninstallApps(selected.toList()) },
                enabled = selected.isNotEmpty() && !vm.debloatRunning && !vm.loadingApps,
                danger = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
