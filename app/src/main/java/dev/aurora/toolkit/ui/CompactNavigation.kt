package dev.aurora.toolkit.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

internal data class CompactNavigation(val pinned: List<Page>, val more: List<Page>) {
    fun encode() = pinned.joinToString(",") { it.name } + "|" + more.joinToString(",") { it.name }

    companion object {
        val pages get() = Page.entries.filter { it.inTabs }
        private val required = setOf(Page.HOME, Page.SETTINGS)
        private val defaultPins = listOf(Page.HOME, Page.DEVICE, Page.BATTERY, Page.APPS, Page.SHIZUKU, Page.SETTINGS)

        fun mayHide(page: Page): Boolean = page !in required

        fun read(value: String?): CompactNavigation {
            if (value == null || '|' !in value) return CompactNavigation(defaultPins, pages - defaultPins.toSet())
            fun decode(csv: String) = csv.split(',').mapNotNull { name -> pages.firstOrNull { it.name == name } }.distinct()
            val pinned = decode(value.substringBefore('|'))
            val more = decode(value.substringAfter('|')) - pinned.toSet()
            return CompactNavigation(pinned + required.filter { it !in pinned && it !in more }, more)
        }
    }
}

@Composable
internal fun CompactNavigationSettings(value: String?, change: (String) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    SiteButton("Customize compact menu", { open = true })
    if (!open) return
    val navigation = remember(value) { CompactNavigation.read(value) }
    fun persist(pinned: List<Page>, more: List<Page>) = change(CompactNavigation(pinned, more).encode())
    fun shift(items: List<Page>, page: Page, step: Int): List<Page> {
        val index = items.indexOf(page)
        return items.toMutableList().apply { add(index + step, removeAt(index)) }
    }
    AlertDialog(
        onDismissRequest = { open = false },
        title = { Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Compact menu", Modifier.weight(1f))
            CloseButton { open = false }
        } },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("Pinned tabs" to navigation.pinned, "More menu" to navigation.more,
                    "Hidden in compact" to (CompactNavigation.pages - (navigation.pinned + navigation.more).toSet()))
                    .forEach { (label, items) ->
                        Text(label, style = MaterialTheme.typography.titleSmall)
                        if (items.isEmpty()) Muted("None")
                        items.forEachIndexed { index, page ->
                            var placement by remember(page) { mutableStateOf(false) }
                            val pinned = page in navigation.pinned
                            val inMore = page in navigation.more
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.weight(1f)) {
                                    TextButton(onClick = { placement = true }) { Text(page.title) }
                                    DropdownMenu(expanded = placement, onDismissRequest = { placement = false }) {
                                        listOf("Pin to tabs", "Move to More", "Hide").forEachIndexed { target, action ->
                                            if (target != 2 || CompactNavigation.mayHide(page)) {
                                                DropdownMenuItem(text = { Text(action) },
                                                    enabled = when (target) { 0 -> !pinned; 1 -> !inMore; else -> pinned || inMore },
                                                    onClick = {
                                                        placement = false
                                                        persist(
                                                            (navigation.pinned - page) + if (target == 0) listOf(page) else emptyList(),
                                                            (navigation.more - page) + if (target == 1) listOf(page) else emptyList()
                                                        )
                                                    })
                                            }
                                        }
                                    }
                                }
                                if (pinned || inMore) {
                                    listOf(-1 to "↑", 1 to "↓").forEach { (step, icon) ->
                                        TextButton(
                                            onClick = {
                                                if (pinned) persist(shift(items, page, step), navigation.more)
                                                else persist(navigation.pinned, shift(items, page, step))
                                            },
                                            enabled = index + step in items.indices,
                                            modifier = Modifier.semantics {
                                                contentDescription = "Move ${page.title} ${if (step < 0) "up" else "down"}"
                                            }
                                        ) { Text(icon) }
                                    }
                                }
                            }
                        }
                    }
            }
        },
        confirmButton = { TextButton(onClick = { change("") }) { Text("Restore defaults") } }
    )
}
