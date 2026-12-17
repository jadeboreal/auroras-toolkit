package dev.aurora.toolkit.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import dev.aurora.toolkit.data.normalizeAccentColor
import dev.aurora.toolkit.data.formerThemeAccents

private val accentPresets = listOf(
    "Mint" to "#65C9A8",
    "Blue" to formerThemeAccents.getValue("BLUE"),
    "Navy" to formerThemeAccents.getValue("NAVY"),
    "Nord" to formerThemeAccents.getValue("NORD"),
    "Lavender" to "#B59AF8",
    "Pink" to "#F18BB2",
    "Amber" to "#F3B766",
    "Silver" to "#BFC6D4"
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AccentSettings(color: String?, onColorChange: (String?) -> Unit) {
    var editing by rememberSaveable { mutableStateOf(false) }
    val custom = color != null && accentPresets.none { (_, hex) -> hex == color }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Accent color")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = color == null,
                onClick = { onColorChange(null) },
                label = { Text("Theme default") },
                shape = shape()
            )
            accentPresets.forEach { (label, hex) ->
                FilterChip(
                    selected = color == hex,
                    onClick = { onColorChange(hex) },
                    label = { Text(label) },
                    leadingIcon = { AccentDot(hex) },
                    shape = shape()
                )
            }
            FilterChip(
                selected = custom,
                onClick = { editing = true },
                label = { Text(if (custom) "custom $color" else "Custom…", preserveCase = custom) },
                leadingIcon = if (custom) ({ AccentDot(checkNotNull(color)) }) else null,
                shape = shape()
            )
        }
    }
    if (editing) {
        var draft by rememberSaveable { mutableStateOf(color.orEmpty()) }
        val normalized = normalizeAccentColor(draft)
        AlertDialog(
            onDismissRequest = { editing = false },
            title = { Text("Custom accent color") },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Hex color") },
                    placeholder = { Text("#65C9A8", preserveCase = true) },
                    supportingText = {
                        if (draft.isNotBlank() && normalized == null) Text("Enter six hexadecimal digits.")
                    },
                    trailingIcon = if (normalized != null) ({ AccentDot(normalized) }) else null,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                    isError = draft.isNotBlank() && normalized == null,
                    singleLine = true
                )
            },
            confirmButton = {
                SiteButton("Apply", {
                    normalized?.let(onColorChange)
                    editing = false
                }, enabled = normalized != null)
            },
            dismissButton = { TextButton(onClick = { editing = false }) { Text("Cancel") } },
            shape = shape()
        )
    }
}

@Composable
private fun AccentDot(hex: String) {
    Box(
        Modifier.size(16.dp)
            .background(accentSwatch(hex), CircleShape)
            .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
    )
}
