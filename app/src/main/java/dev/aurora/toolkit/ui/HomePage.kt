package dev.aurora.toolkit.ui

import dev.aurora.toolkit.data.ThemeName
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.aurora.toolkit.ToolkitViewModel
import dev.aurora.toolkit.core.RootState
import dev.aurora.toolkit.core.SHIZUKU_PACKAGE
import dev.aurora.toolkit.core.ShizukuState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomePage(vm: ToolkitViewModel, navigate: (Page) -> Unit) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val shizuku by vm.access.shizuku.collectAsStateWithLifecycle()
    val root by vm.access.root.collectAsStateWithLifecycle()
    val backend by vm.activeBackend.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()

    val shizukuText = when (shizuku) {
        ShizukuState.MISSING -> "Shizuku stopped"
        ShizukuState.NOT_RUNNING -> "Shizuku not running"
        ShizukuState.NEEDS_PERMISSION -> "Shizuku permission needed"
        ShizukuState.GRANTED -> "Shizuku granted"
    }
    val shizukuTone = when (shizuku) {
        ShizukuState.MISSING -> Tone.NEUTRAL
        ShizukuState.NOT_RUNNING, ShizukuState.NEEDS_PERMISSION -> Tone.WARN
        ShizukuState.GRANTED -> Tone.GOOD
    }
    val shizukuButton = when (shizuku) {
        ShizukuState.MISSING -> "Set up"
        ShizukuState.NOT_RUNNING -> "Open Shizuku"
        ShizukuState.NEEDS_PERMISSION -> "Request"
        ShizukuState.GRANTED -> "Refresh"
    }
    val rootText = when (root) {
        RootState.UNKNOWN -> "Root not requested"
        RootState.DENIED -> "Root denied or unavailable"
        RootState.GRANTED -> "Root granted"
    }
    val rootTone = when (root) {
        RootState.UNKNOWN -> Tone.NEUTRAL
        RootState.DENIED -> Tone.BAD
        RootState.GRANTED -> Tone.GOOD
    }

    fun onShizukuClick() {
        when (shizuku) {
            ShizukuState.MISSING -> navigate(Page.SHIZUKU)
            ShizukuState.NOT_RUNNING ->
                context.packageManager.getLaunchIntentForPackage(SHIZUKU_PACKAGE)?.let { context.startActivity(it) }
            ShizukuState.NEEDS_PERMISSION -> vm.access.requestShizuku()
            ShizukuState.GRANTED -> vm.access.refreshShizuku()
        }
    }

    PageColumn("Toolkit", "Android device tools by Aurora") {
        DashboardWidgets(vm, navigate)
        GlassCard(title = "Access") {
            Layout(
                modifier = Modifier.fillMaxWidth(),
                content = {
                    StatusBadge(shizukuText, shizukuTone, compact = true)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        SiteButton(shizukuButton, ::onShizukuClick, compact = true)
                        if (shizuku != ShizukuState.MISSING) {
                            SiteButton("Built-in Shizuku", { navigate(Page.SHIZUKU) }, compact = true)
                        }
                    }
                }
            ) { measurables, constraints ->
                val loose = constraints.copy(minWidth = 0, minHeight = 0)
                val status = measurables[0].measure(loose)
                val actions = measurables[1].measure(loose)
                val rowWidth = status.width + 8.dp.roundToPx() + actions.width
                val width = constraints.constrainWidth(rowWidth)
                val sameLine = rowWidth <= width
                val actionsTop = status.height + 4.dp.roundToPx()
                val height = constraints.constrainHeight(
                    if (sameLine) maxOf(status.height, actions.height) else actionsTop + actions.height
                )
                layout(width, height) {
                    status.placeRelative(0, if (sameLine) (height - status.height) / 2 else 0)
                    actions.placeRelative(width - actions.width, if (sameLine) (height - actions.height) / 2 else actionsTop)
                }
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                StatusBadge(rootText, rootTone)
                SiteButton("Request root", vm::requestRoot)
            }
            StatusBadge(
                text = backend?.let { "Running commands with ${it.label}" } ?: "No access yet, tools are disabled",
                tone = if (backend == null) Tone.WARN else Tone.GOOD
            )
            if (settings.showDescriptions) {
                Muted("Start the built-in service from the Shizuku tab, or grant Toolkit access through the standalone Shizuku app.")
            }
        }

        TargetCard(vm)

        val tools = Page.entries.filter { it.tool }
        val holo = settings.theme == ThemeName.HOLO
        if (settings.theme == ThemeName.METRO) {
            MetroToolTiles(tools, navigate)
        } else {
            tools.forEach { page ->
                GlassCard(onClick = { navigate(page) }) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                        TabIcon(page, if (holo) LocalPalette.current.link else MaterialTheme.colorScheme.onSurface, 21.dp)
                        Text(page.title, style = MaterialTheme.typography.titleMedium, preserveCase = holo)
                    }
                    if (settings.showDescriptions) Muted(page.description)
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SiteButton(
                "Report bug",
                { uriHandler.openUri("https://github.com/jadeboreal/auroras-toolkit/issues") },
                modifier = Modifier.weight(1f).fillMaxHeight().heightIn(min = 48.dp)
            )
            SiteButton(
                "Request feature",
                { uriHandler.openUri("https://github.com/jadeboreal/auroras-toolkit/issues/new?title=Feature%20request%3A%20") },
                modifier = Modifier.weight(1.15f).fillMaxHeight().heightIn(min = 48.dp)
            )
        }
    }
}

@Composable
private fun MetroToolTiles(tools: List<Page>, navigate: (Page) -> Unit) {
    val colors = listOf(Color(0xFF0067C0), Color(0xFF007567), Color(0xFF7440B0), Color(0xFFA63428), Color(0xFF387626))
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        tools.chunked(2).forEachIndexed { index, row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEachIndexed { column, page ->
                    Column(
                        Modifier.weight(1f).heightIn(min = 108.dp)
                            .background(colors[(index * 2 + column) % colors.size])
                            .clickable(role = Role.Button) { navigate(page) }.padding(12.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        TabIcon(page, Color.White, 25.dp)
                        Text(page.title, style = MaterialTheme.typography.titleMedium, color = Color.White, preserveCase = true)
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}
