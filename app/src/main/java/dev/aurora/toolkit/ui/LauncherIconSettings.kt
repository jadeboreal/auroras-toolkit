package dev.aurora.toolkit.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.RadioButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import dev.aurora.toolkit.ToolkitViewModel
import dev.aurora.toolkit.core.LauncherIcon

@Composable
internal fun LauncherIconSettings(vm: ToolkitViewModel) {
    var open by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable { mutableStateOf(vm.launcherIcon) }
    SiteButton("Change icon", {
        selected = vm.launcherIcon
        open = true
    }, modifier = Modifier.fillMaxWidth())
    InfoRow("App icon", vm.launcherIcon.label)
    vm.launcherIconNote?.let { Muted(it) }
    if (open) {
        FrostedAlertDialog(
            onDismissRequest = { open = false },
            title = { Text("Change icon") },
            text = {
                Column(
                    modifier = Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LauncherIcon.entries.forEach { icon ->
                        Row(
                            Modifier.fillMaxWidth().selectable(
                                selected = selected == icon,
                                role = Role.RadioButton,
                                onClick = { selected = icon }
                            ),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            LauncherIconPreview(icon)
                            Text(icon.label, modifier = Modifier.weight(1f))
                            RadioButton(selected == icon, onClick = null)
                        }
                    }
                    Muted("Your launcher may take a moment to refresh. Home screen shortcuts may need to be added again.")
                }
            },
            confirmButton = {
                SiteButton("Apply icon", {
                    vm.changeLauncherIcon(selected)
                    open = false
                }, enabled = selected != vm.launcherIcon)
            },
            dismissButton = { SiteButton("Cancel", { open = false }) }
        )
    }
}

@Composable
private fun LauncherIconPreview(icon: LauncherIcon) {
    val context = LocalContext.current
    val bitmap = remember(context, icon) {
        context.getDrawable(icon.drawable)?.toBitmap(144, 144)?.asImageBitmap()
    }
    if (bitmap != null) Image(bitmap, contentDescription = null, modifier = Modifier.size(48.dp))
}
