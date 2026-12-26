package dev.aurora.toolkit.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.aurora.toolkit.AppPackage
import dev.aurora.toolkit.data.DebloatPack
import dev.aurora.toolkit.data.PackageBrand
import dev.aurora.toolkit.data.PackageCategory
import dev.aurora.toolkit.data.RemovalRisk
import dev.aurora.toolkit.data.debloatPackLevels

@Composable
internal fun DebloatPackDialog(
    apps: List<AppPackage>,
    enabled: Boolean,
    onDismiss: () -> Unit,
    onSelect: (List<AppPackage>) -> Unit
) {
    var risk by rememberSaveable { mutableStateOf(RemovalRisk.RECOMMENDED) }
    var brand by rememberSaveable { mutableStateOf<PackageBrand?>(null) }
    var category by rememberSaveable { mutableStateOf<PackageCategory?>(null) }
    val matches = remember(apps, risk, brand, category) {
        DebloatPack(risk, brand, category).matching(apps)
    }
    val expertOrAdvanced = risk != RemovalRisk.RECOMMENDED

    FrostedAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Debloat packs") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                PackChoice("Removal level", risk, debloatPackLevels, { it.label }) { risk = it }
                PackChoice("Brand", brand, listOf(null) + PackageBrand.entries, { it?.label ?: "Any brand" }) {
                    brand = it
                    if (it != null) category = null
                }
                if (brand == null) {
                    PackChoice(
                        "App category",
                        category,
                        listOf(null) + PackageCategory.entries,
                        { it?.label ?: "All app categories" }
                    ) { category = it }
                }
                Muted(if (matches.isEmpty()) "No installed apps match this pack." else "${matches.size} installed apps match.")
                if (expertOrAdvanced) Muted("These apps may be needed for device features. Check their descriptions before removing them.")
            }
        },
        confirmButton = {
            SiteButton("Add to selection", { onSelect(matches) }, enabled = enabled && matches.isNotEmpty())
        },
        dismissButton = { SiteButton("Cancel", onDismiss) }
    )
}

@Composable
private fun <T> PackChoice(
    field: String,
    current: T,
    options: List<T>,
    label: (T) -> String,
    onSelect: (T) -> Unit
) {
    var open by remember { mutableStateOf(false) }
    Column {
        Muted(field)
        Box(Modifier.fillMaxWidth()) {
            SiteButton(label(current), { open = true }, modifier = Modifier.fillMaxWidth())
            DropdownMenu(
                expanded = open,
                onDismissRequest = { open = false },
                modifier = Modifier.heightIn(max = 320.dp)
            ) {
                options.forEach { option ->
                    DropdownMenuItem(text = { Text(label(option)) }, onClick = {
                        onSelect(option)
                        open = false
                    })
                }
            }
        }
    }
}

@Composable
internal fun DebloatReviewDialog(
    apps: List<AppPackage>,
    target: String,
    enabled: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    FrostedAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Review apps before uninstalling") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Toolkit will attempt to uninstall the ${apps.size} apps below for the current Android user on $target. " +
                        "Toolkit asks Android to keep app files and preferences on this phone and saves personal-app APKs for reinstalling. Removing system apps can affect device features."
                )
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 280.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(apps, key = { it.packageName }) { app ->
                        Column {
                            Text(app.label, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                app.packageName,
                                preserveCase = true,
                                style = MaterialTheme.typography.bodySmall,
                                color = Base.muted
                            )
                            Muted(app.removalRisk.label)
                        }
                    }
                }
            }
        },
        confirmButton = { SiteButton("Uninstall ${apps.size} apps", onConfirm, enabled = enabled, danger = true) },
        dismissButton = { SiteButton("Go back", onDismiss) }
    )
}
