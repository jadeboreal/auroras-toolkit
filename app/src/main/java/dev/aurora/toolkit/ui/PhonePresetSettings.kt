package dev.aurora.toolkit.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.aurora.toolkit.ToolkitViewModel
import dev.aurora.toolkit.core.PhonePresetGroup

@Composable
internal fun PhonePresetSettings(vm: ToolkitViewModel) {
    var group by rememberSaveable { mutableStateOf(PhonePresetGroup.ANIMATIONS) }
    var optionIndex by rememberSaveable { mutableStateOf(0) }
    val option = group.options.getOrElse(optionIndex) { group.options.first() }
    val ready = !vm.phonePresetBusy && !vm.terminalRunning
    val matchesTarget = vm.target == vm.phonePresetTarget && group == vm.phonePresetGroup
    val reading = vm.phonePresetReading.takeIf { matchesTarget }
    val confirm = rememberConfirmState()

    GlassCard(title = "Phone shell presets") {
        Muted("Adjust the selected phone with authorized root, Shizuku or ADB shell access.")
        ChoiceRow("Preset category", PhonePresetGroup.entries, group, { it.label }, enabled = ready) {
            group = it
            optionIndex = 0
        }
        Muted(group.description)
        InfoRow("Current value", reading?.label ?: "Tap refresh to check")
        ChoiceRow("Choose a value", group.options, option, { it.label }, enabled = ready) {
            optionIndex = group.options.indexOf(it)
        }
        if (vm.phonePresetBusy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (matchesTarget) vm.phonePresetNote?.let { Muted(it) }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SiteButton("Refresh", { vm.runPhonePreset(group) }, enabled = ready)
            SiteButton("Apply", {
                val target = vm.target
                val requestedGroup = group
                val requestedOption = option
                confirm.ask(
                    true,
                    "Apply ${requestedGroup.label}?",
                    "Set ${requestedOption.label} on ${target.label}.",
                    "Apply"
                ) {
                    if (target == vm.target) vm.runPhonePreset(requestedGroup, requestedOption)
                }
            }, enabled = ready && reading?.supported != false)
        }
    }
    ConfirmHost(confirm)
}
