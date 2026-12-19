package dev.aurora.toolkit.ui

import android.content.res.AssetManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.aurora.toolkit.data.UpdateChannel

private data class ReleaseNotes(val title: String, val items: List<String>)

private fun AssetManager.releaseNotes(name: String): List<ReleaseNotes> =
    open(name).bufferedReader().use { reader ->
        reader.readText().split("\n## ").drop(1).map { section ->
            val title = section.substringBefore('\n')
            val items = section.substringAfter('\n').lineSequence()
                .filter { it.startsWith("- ") }
                .map { it.removePrefix("- ").replace("**", "").replace("`", "") }
                .toList()
            ReleaseNotes(title, items)
        }
    }

@Composable
internal fun ChangelogDialog(fullHistory: Boolean, channel: UpdateChannel, onDismiss: () -> Unit) {
    val assets = LocalContext.current.assets
    val sections = remember(assets, fullHistory, channel) {
        val stable = assets.releaseNotes("CHANGELOG.md")
        val beta = if (channel == UpdateChannel.BETA || !fullHistory) assets.releaseNotes("CHANGELOG-BETA.md") else emptyList()
        if (fullHistory) {
            stable + beta
        } else if ("-beta." in CURRENT_APP_VERSION) {
            val series = CURRENT_APP_VERSION.substringBefore("-beta.") + "-beta."
            val current = CURRENT_APP_VERSION.substringAfter("-beta.").toIntOrNull() ?: 0
            beta.filter { note ->
                note.title.startsWith(series) &&
                    note.title.removePrefix(series).toIntOrNull()?.let { it <= current } == true
            }.ifEmpty { listOf(stable.first()) }
        } else {
            listOf(stable.firstOrNull { it.title == CURRENT_APP_VERSION } ?: stable.first())
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurface,
        shape = shape(),
        title = { Text(if (fullHistory) "Toolkit changelog" else "What's new in Toolkit") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                sections.forEachIndexed { index, release ->
                    if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            release.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = LocalPalette.current.link
                        )
                        release.items.forEach { Text("• $it") }
                    }
                }
            }
        },
        confirmButton = { SiteButton("Got it", onDismiss) }
    )
}
