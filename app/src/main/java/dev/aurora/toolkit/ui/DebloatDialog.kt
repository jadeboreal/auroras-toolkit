package dev.aurora.toolkit.ui

import android.content.pm.PackageManager
import android.util.LruCache
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Checkbox
import androidx.compose.material3.TextButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.aurora.toolkit.ToolkitViewModel
import dev.aurora.toolkit.AppPackage
import dev.aurora.toolkit.core.Target
import dev.aurora.toolkit.data.RemovalRisk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private enum class AppType(val label: String) { ALL("All apps"), USER("User"), SYSTEM("System") }

@Composable
fun AppsPage(vm: ToolkitViewModel, open: (Page) -> Unit) {
    PageColumn("Apps", "Open apps or review their removal tags") {
        TargetCard(vm)
        GlassCard(title = "App Launcher") {
            Muted("Find and open launchable apps on the selected phone.")
            SiteButton("Open launcher", { open(Page.APP_LAUNCHER) })
        }
        GlassCard(title = "Debloat & App Manager") {
            Muted("Search by app name, package or description and filter by removal risk or app type.")
            SiteButton("Manage apps", { open(Page.APP_MANAGER) })
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DebloatPage(vm: ToolkitViewModel, launcherOnly: Boolean = false, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val settings by vm.settings.collectAsStateWithLifecycle()
    var showLog by remember { mutableStateOf(false) }
    val target = vm.target
    var showDeleted by rememberSaveable { mutableStateOf(false) }
    var search by rememberSaveable { mutableStateOf("") }
    var descriptionSearch by rememberSaveable { mutableStateOf("") }
    var type by rememberSaveable { mutableStateOf(AppType.ALL) }
    var riskFilter by rememberSaveable { mutableStateOf<RemovalRisk?>(null) }
    var selected by remember(target, vm.appListUserId) { mutableStateOf(emptySet<String>()) }
    var reviewingSelection by remember(target) { mutableStateOf(false) }
    var packsOpen by rememberSaveable { mutableStateOf(false) }
    var confirmPackages by remember(target, vm.appListUserId) { mutableStateOf(emptyList<String>()) }
    val appListState = rememberLazyListState()
    val reviewListState = rememberLazyListState()
    val appsReady = vm.installedAppsTarget == target && !vm.loadingApps
    val apps = if (vm.installedAppsTarget == target) vm.installedApps else emptyList()
    val deleted = if (vm.installedAppsTarget == target) vm.deletedApps else emptyList()
    val iconSize = with(LocalDensity.current) { 40.dp.roundToPx() }
    val iconCache = remember(context, target, apps, deleted, iconSize) { LruCache<String, ImageBitmap>(96) }
    val remoteIcons = remember(target, vm.appListUserId) { mutableStateMapOf<String, ImageBitmap>() }
    val deletedTab = showDeleted && !launcherOnly
    val selectedApps = remember(apps, selected) { apps.filter { it.packageName in selected } }
    val canSelect = appsReady && !vm.debloatRunning
    LaunchedEffect(target, apps, deleted, deletedTab, launcherOnly) {
        if (!target.isLocal) {
            val visibleCatalog = if (deletedTab) deleted else if (launcherOnly) apps.filter { it.launchable } else apps
            val missing = visibleCatalog.map { it.packageName }.filterNot(remoteIcons::containsKey)
            vm.loadRemoteAppIcons(target, missing, 80) { name, bitmap -> remoteIcons[name] = bitmap.asImageBitmap() }
        }
    }

    LaunchedEffect(apps, appsReady) {
        if (appsReady && selected.isNotEmpty()) {
            selected = selected intersect apps.mapTo(mutableSetOf()) { it.packageName }
        }
    }
    val filtered = remember(apps, search, descriptionSearch, type, riskFilter, launcherOnly) {
        val query = search.trim()
        val descriptionQuery = descriptionSearch.trim()
        apps.filter { app ->
            val matchesText = app.label.contains(query, ignoreCase = true) ||
                app.packageName.contains(query, ignoreCase = true)
            val matchesDescription = launcherOnly || descriptionQuery.isEmpty() ||
                app.description?.contains(descriptionQuery, ignoreCase = true) == true
            val matchesType = when (type) {
                AppType.ALL -> true
                AppType.SYSTEM -> app.isSystem
                AppType.USER -> !app.isSystem
            }
            matchesText && matchesDescription && matchesType &&
                (!launcherOnly || app.launchable) && (riskFilter == null || app.removalRisk == riskFilter)
        }
    }
    val shownApps = if (reviewingSelection) selectedApps else filtered

    val categoryPackages = remember(filtered, launcherOnly) {
        if (launcherOnly) emptySet() else filtered.mapTo(mutableSetOf()) { it.packageName }
    }
    val categorySelected = categoryPackages.isNotEmpty() && selected.containsAll(categoryPackages)

    Column(
        Modifier.fillMaxSize().imePadding().padding(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            TabIcon(
                if (launcherOnly) Page.APP_LAUNCHER else Page.APP_MANAGER,
                MaterialTheme.colorScheme.primary,
                24.dp
            )
            Column(Modifier.weight(1f)) {
                Text(if (launcherOnly) "App Launcher" else "Debloat & App Manager", style = MaterialTheme.typography.titleLarge)
                Text(target.label, style = MaterialTheme.typography.labelMedium, color = Base.muted)
            }
            CloseButton(onDismiss)
        }
        if (!launcherOnly) TabRow(selectedTabIndex = if (deletedTab) 1 else 0) {
            Tab(selected = !deletedTab, onClick = { showDeleted = false }, text = { Text("Installed apps") })
            Tab(selected = deletedTab, onClick = { showDeleted = true }, text = { Text("Deleted apps") })
        }
        if (deletedTab) {
            DeletedAppsPane(
                vm, target, deleted, canSelect, iconSize, iconCache, remoteIcons, Modifier.weight(1f)
            )
        } else {
            val listState = if (reviewingSelection) reviewListState else appListState
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth().fadeScrollEdges(
                    fromStart = {
                        if (listState.firstVisibleItemIndex > 0) Float.MAX_VALUE else listState.firstVisibleItemScrollOffset.toFloat()
                    },
                    fromEnd = { if (listState.canScrollForward) Float.MAX_VALUE else 0f }
                ),
                state = listState,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (reviewingSelection) {
                            TextButton(
                                onClick = {
                                    selected = emptySet()
                                    reviewingSelection = false
                                },
                                enabled = selected.isNotEmpty() && !vm.debloatRunning
                            ) { Text("Clear selection") }
                        } else {
                            OutlinedTextField(
                                value = search,
                                onValueChange = { search = it },
                                modifier = Modifier.fillMaxWidth(),
                                label = { Text("Search apps") },
                                trailingIcon = if (search.isNotEmpty()) ({
                                    TextButton(onClick = { search = "" }) { Text("Clear") }
                                }) else null,
                                singleLine = true,
                                shape = shape()
                            )
                            if (!launcherOnly) {
                                OutlinedTextField(
                                    value = descriptionSearch,
                                    onValueChange = { descriptionSearch = it },
                                    modifier = Modifier.fillMaxWidth(),
                                    label = { Text("Search by description") },
                                    trailingIcon = if (descriptionSearch.isNotEmpty()) ({
                                        TextButton(onClick = { descriptionSearch = "" }) { Text("Clear") }
                                    }) else null,
                                    singleLine = true,
                                    shape = shape()
                                )
                            }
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
                            if (!launcherOnly) {
                                SiteButton(
                                    "Debloat packs",
                                    { packsOpen = true },
                                    enabled = apps.isNotEmpty() && canSelect,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                SiteButton(
                                    if (categorySelected) "Clear this category" else "Select all apps in this category",
                                    onClick = {
                                        selected = if (categorySelected) selected - categoryPackages else selected + categoryPackages
                                    },
                                    enabled = categoryPackages.isNotEmpty() && canSelect,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }
                if (vm.loadingApps) {
                    item {
                        Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }
                } else {
                    item {
                        Text(if (launcherOnly || reviewingSelection) "${shownApps.size} apps" else "${shownApps.size} apps · ${selected.size} selected",
                            style = MaterialTheme.typography.labelMedium, color = Base.muted)
                    }
                    if (shownApps.isEmpty()) item {
                        Muted(if (reviewingSelection) "No apps selected." else "No apps match these filters.")
                    }
                    items(shownApps, key = { it.packageName }) { app ->
                        GlassCard(modifier = if (LocalInterfaceMotion.current) Modifier.animateItem() else Modifier) {
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                PackageIcon(vm, app.packageName, target, iconSize, iconCache, remoteIcons[app.packageName])
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(app.label, style = MaterialTheme.typography.titleMedium)
                                    if (app.label != app.packageName) {
                                        Text(app.packageName, preserveCase = true, maxLines = 2, overflow = TextOverflow.Ellipsis,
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
                                if (app.launchable) SiteButton("Open", { vm.openApp(app.packageName, context) })
                                if (!launcherOnly) Checkbox(
                                    checked = app.packageName in selected,
                                    onCheckedChange = { checked ->
                                        selected = if (checked) selected + app.packageName else selected - app.packageName
                                    },
                                    enabled = canSelect,
                                    modifier = Modifier.semantics { contentDescription = "Select ${app.label}" }
                                )
                            }
                            if (!launcherOnly) AppDescription(app.description)
                        }
                    }
                }
            }
        }
        if (!launcherOnly && vm.debloatLog.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(vm.debloatLog.last(), Modifier.weight(1f), preserveCase = true, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { showLog = true }) { Text("View log") }
            }
        }

        if (!launcherOnly && !deletedTab) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (selected.isNotEmpty() || reviewingSelection) {
                    TextButton(
                        onClick = { reviewingSelection = !reviewingSelection },
                        modifier = Modifier.weight(0.85f)
                    ) {
                        Text(if (reviewingSelection) "All results" else "Review selection")
                    }
                }
                SiteButton(
                    text = when {
                        vm.restoringApps -> "Restoring…"
                        vm.debloatRunning -> "Uninstalling…"
                        else -> "Uninstall selected (${selected.size})"
                    },
                    onClick = { confirmPackages = selectedApps.map { it.packageName } },
                    enabled = selectedApps.isNotEmpty() && canSelect,
                    danger = true,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
    if (packsOpen && !launcherOnly) {
        DebloatPackDialog(
            apps = apps,
            enabled = canSelect,
            onDismiss = { packsOpen = false },
            onSelect = { matches ->
                selected = selected + matches.map { it.packageName }
                reviewingSelection = true
                packsOpen = false
            }
        )
    }
    if (confirmPackages.isNotEmpty() && !launcherOnly) {
        val reviewed = apps.filter { it.packageName in confirmPackages }
        DebloatReviewDialog(
            apps = reviewed,
            target = target.label,
            enabled = canSelect && reviewed.size == confirmPackages.size,
            onDismiss = { confirmPackages = emptyList() },
            onConfirm = {
                if (vm.target == target) vm.uninstallApps(confirmPackages)
                confirmPackages = emptyList()
            }
        )
    }
    if (showLog) {
        FrostedAlertDialog(
            onDismissRequest = { showLog = false },
            title = { Text("App Manager log") },
            text = { LogView(vm.debloatLog, settings.terminalFontSize, maxHeight = 240.dp) },
            confirmButton = { CloseButton { showLog = false } }
        )
    }
}

@Composable
private fun DeletedAppsPane(
    vm: ToolkitViewModel,
    target: Target,
    apps: List<AppPackage>,
    canSelect: Boolean,
    iconSize: Int,
    iconCache: LruCache<String, ImageBitmap>,
    remoteIcons: Map<String, ImageBitmap>,
    modifier: Modifier
) {
    var search by rememberSaveable { mutableStateOf("") }
    var selected by remember(target, vm.appListUserId) { mutableStateOf(emptySet<String>()) }
    val selectedApps = remember(apps, selected) { apps.filter { it.packageName in selected } }
    val filtered = remember(apps, search) {
        val query = search.trim()
        apps.filter { it.label.contains(query, true) || it.packageName.contains(query, true) }
    }
    val confirm = rememberConfirmState()
    LaunchedEffect(apps, vm.loadingApps) {
        if (!vm.loadingApps && selected.isNotEmpty()) {
            selected = selected intersect apps.mapTo(mutableSetOf()) { it.packageName }
        }
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = search, onValueChange = { search = it }, singleLine = true,
            modifier = Modifier.fillMaxWidth(), shape = shape(),
            label = { Text("Search deleted apps") }
        )
        if (vm.loadingApps) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            item {
                when {
                    vm.appListUserId == null -> Muted("Grant root or Shizuku access and reopen App Manager to find deleted apps.")
                    apps.isEmpty() -> Muted("No recoverable deleted apps for this Android user.")
                    filtered.isEmpty() -> Muted("No deleted apps match your search.")
                    else -> Muted("System apps reported as uninstalled and personal apps saved by Toolkit.")
                }
            }
            items(filtered, key = { it.packageName }) { app ->
                GlassCard {
                    Row(
                        Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PackageIcon(vm, app.packageName, target, iconSize, iconCache, remoteIcons[app.packageName], deleted = true)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(app.label, style = MaterialTheme.typography.titleMedium, preserveCase = app.label == app.packageName)
                            if (app.label != app.packageName) {
                                Text(app.packageName, preserveCase = true, style = MaterialTheme.typography.bodySmall, color = Base.muted)
                            }
                            StatusBadge(if (app.isSystem) "System app" else "Saved APK", Tone.NEUTRAL)
                            if (app.keepDataRequested) Muted("Keep app data requested")
                        }
                        Checkbox(
                            checked = app.packageName in selected,
                            onCheckedChange = { checked ->
                                selected = if (checked) selected + app.packageName else selected - app.packageName
                            },
                            enabled = canSelect,
                            modifier = Modifier.semantics { contentDescription = "Select ${app.label} to restore" }
                        )
                    }
                }
            }
        }
        SiteButton(
            if (vm.restoringApps) "Restoring…" else "Restore selected (${selectedApps.size})",
            onClick = {
                val packages = selectedApps.map { it.packageName }
                val userId = vm.appListUserId
                confirm.ask(
                    true, "Restore ${packages.size} apps?",
                    "Reinstall the selected apps for the current Android user on ${target.label}. Android can reconnect data and preferences kept on this phone. Older removals may only have a saved APK.",
                    "Restore"
                ) { if (vm.target == target && vm.appListUserId == userId) vm.restoreApps(packages) }
            },
            enabled = canSelect && selectedApps.isNotEmpty(),
            modifier = Modifier.fillMaxWidth()
        )
    }
    ConfirmHost(confirm)
}

@Composable
private fun PackageIcon(
    vm: ToolkitViewModel,
    packageName: String,
    target: Target,
    size: Int,
    cache: LruCache<String, ImageBitmap>,
    remoteIcon: ImageBitmap?,
    deleted: Boolean = false
) {
    val manager = LocalContext.current.packageManager
    val key = "${if (deleted) "deleted" else "installed"}:$packageName"
    val bitmap by produceState<ImageBitmap?>(null, key, cache, target) {
        value = cache.get(key) ?: withContext(Dispatchers.IO) {
            val archived = if (deleted) vm.archivedAppIcon(target, packageName, size) else null
            val local = if (archived == null && target.isLocal) {
                val flags = if (deleted) PackageManager.MATCH_UNINSTALLED_PACKAGES else 0
                try {
                    manager.getApplicationInfo(packageName, flags).loadIcon(manager).toBitmap(size, size)
                } catch (_: PackageManager.NameNotFoundException) {
                    null
                }
            } else null
            (archived ?: local)?.asImageBitmap()?.also { cache.put(key, it) }
        }
    }
    Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
        val icon = remoteIcon ?: bitmap
        if (icon != null) Image(icon, contentDescription = null, modifier = Modifier.fillMaxSize())
        else TabIcon(Page.APPS, MaterialTheme.colorScheme.onSurfaceVariant, 24.dp)
    }
}

@Composable
private fun AppDescription(description: String?) {
    if (description == null) {
        Text("Description unavailable", style = MaterialTheme.typography.bodySmall, color = Base.muted)
        return
    }
    var expanded by rememberSaveable(description) { mutableStateOf(false) }
    var canExpand by remember(description) { mutableStateOf(false) }
    Text(
        description,
        modifier = Modifier.fillMaxWidth(),
        preserveCase = true,
        maxLines = if (expanded) Int.MAX_VALUE else 3,
        overflow = TextOverflow.Ellipsis,
        style = MaterialTheme.typography.bodySmall,
        color = Base.muted,
        onTextLayout = { if (!expanded) canExpand = it.hasVisualOverflow }
    )
    if (expanded || canExpand) {
        TextButton(onClick = { expanded = !expanded }) {
            Text(if (expanded) "Show less" else "Full description")
        }
    }
}
