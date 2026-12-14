package dev.aurora.toolkit.ui

import dev.aurora.toolkit.data.ThemeName
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.aurora.toolkit.ToolkitViewModel
import dev.aurora.toolkit.core.RootState
import dev.aurora.toolkit.core.SHIZUKU_PACKAGE
import dev.aurora.toolkit.core.ShizukuState

@Composable
fun HomePage(vm: ToolkitViewModel, navigate: (Page) -> Unit) {
    val context = LocalContext.current
    val shizuku by vm.access.shizuku.collectAsStateWithLifecycle()
    val root by vm.access.root.collectAsStateWithLifecycle()
    val backend by vm.activeBackend.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()

    val shizukuText = when (shizuku) {
        ShizukuState.MISSING -> "Shizuku not installed"
        ShizukuState.NOT_RUNNING -> "Shizuku not running"
        ShizukuState.NEEDS_PERMISSION -> "Shizuku permission needed"
        ShizukuState.GRANTED -> "Shizuku granted"
    }
    val shizukuTone = when (shizuku) {
        ShizukuState.MISSING -> Tone.BAD
        ShizukuState.NOT_RUNNING, ShizukuState.NEEDS_PERMISSION -> Tone.WARN
        ShizukuState.GRANTED -> Tone.GOOD
    }
    val shizukuButton = when (shizuku) {
        ShizukuState.MISSING -> "Get Shizuku"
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
            ShizukuState.MISSING ->
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app/download/")))
            ShizukuState.NOT_RUNNING ->
                context.packageManager.getLaunchIntentForPackage(SHIZUKU_PACKAGE)?.let { context.startActivity(it) }
            ShizukuState.NEEDS_PERMISSION -> vm.access.requestShizuku()
            ShizukuState.GRANTED -> vm.access.refreshShizuku()
        }
    }

    PageColumn("Toolkit", "Android device tools by Aurora") {
        DashboardWidgets {
            vm.selectTarget(dev.aurora.toolkit.core.Target.Local)
            navigate(Page.BATTERY)
        }
        GlassCard(title = "Access") {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                StatusBadge(shizukuText, shizukuTone)
                SiteButton(shizukuButton, ::onShizukuClick)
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
                Muted("Shizuku has to be started first (wireless debugging or root). If the permission prompt never shows, allow this app inside Shizuku.")
            }
        }

        TargetCard(vm)

        val tools = Page.entries.filter { it.tool }
        if (settings.theme == ThemeName.METRO) {
            MetroToolTiles(tools, navigate)
        } else {
            tools.forEach { page ->
                GlassCard(onClick = { navigate(page) }) {
                    Text("${page.emoji}  ${page.title}", style = MaterialTheme.typography.titleMedium)
                    if (settings.showDescriptions) Muted(page.description)
                }
            }
        }
    }
}

@Composable
private fun MetroToolTiles(tools: List<Page>, navigate: (Page) -> Unit) {
    val colors = listOf(Color(0xFF284AC5), Color(0xFF006B67), Color(0xFF6E398A), Color(0xFF294766))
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
                        Text(page.emoji, style = MaterialTheme.typography.headlineSmall)
                        Text(page.title, style = MaterialTheme.typography.titleMedium, color = Color.White)
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}
