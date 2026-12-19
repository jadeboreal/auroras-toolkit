package dev.aurora.toolkit.ui

import android.os.Build
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.text.font.FontFamily
import dev.aurora.toolkit.core.GalaxyFont
import dev.aurora.toolkit.core.GalaxyFonts
import dev.aurora.toolkit.core.ShizukuState
import dev.aurora.toolkit.data.Keys
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.aurora.toolkit.ToolkitViewModel

@Composable
fun FontPage(vm: ToolkitViewModel) {
    val context = LocalContext.current
    val settings by vm.settings.collectAsStateWithLifecycle()
    val backend by vm.activeBackend.collectAsStateWithLifecycle()
    val shizukuState by vm.access.shizuku.collectAsStateWithLifecycle()
    val shizukuGranted = shizukuState == ShizukuState.GRANTED
    val hasAccess = backend != null || (vm.target.isLocal && shizukuGranted)
    val canEdit = hasAccess && !vm.fontBusy
    val isSamsung = vm.target.isLocal && Build.MANUFACTURER.equals("Samsung", true)
    val fontOptions = vm.systemFonts
    var galaxyFonts by remember { mutableStateOf<List<GalaxyFont>?>(null) }
    var selectedGalaxy by rememberSaveable { mutableStateOf(settings.galaxyAppFont.orEmpty()) }
    val preview by produceState<android.graphics.Typeface?>(null, context, selectedGalaxy) {
        value = null
        value = withContext(Dispatchers.IO) { GalaxyFonts.typeface(context, selectedGalaxy) }
    }
    suspend fun refreshGalaxyFonts() {
        if (isSamsung) galaxyFonts = withContext(Dispatchers.IO) { GalaxyFonts.installed(context) }
    }
    val sample = "The quick brown fox jumps over the lazy dog."

    LaunchedEffect(vm.target, backend, shizukuState) {
        vm.refreshSystemFonts()
        refreshGalaxyFonts()
    }
    var resumeCount by remember { mutableStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { resumeCount++ }
    LaunchedEffect(resumeCount) {
        if (resumeCount > 0) {
            vm.refreshSystemFonts()
            refreshGalaxyFonts()
        }
    }

    PageColumn("System typography", "Change the selected phone’s font size, family, and weight") {
        TargetCard(vm)

        GlassCard(title = "System font style") {
            val selected = fontOptions.firstOrNull { it.selected }
            if (selected != null) {
                ChoiceRow("Font family", fontOptions, selected, { it.label }, enabled = canEdit) {
                    vm.applySystemFont(it)
                }
            }
            vm.systemBold?.let { bold ->
                SwitchSetting("Bold system text", bold, vm::applySystemBold, enabled = canEdit)
            }
            if (isSamsung) {
                val options = listOf(GalaxyFont("", "Default")) + galaxyFonts.orEmpty()
                val selection = options.firstOrNull { it.packageName == selectedGalaxy } ?: options.first()
                ChoiceRow("Installed Galaxy fonts", options, selection, { it.label }) {
                    selectedGalaxy = it.packageName
                }
                if (galaxyFonts == null) Muted("Reading installed fonts…")
                if (selectedGalaxy.isNotEmpty()) {
                    preview?.let { Text(sample, fontFamily = FontFamily(it), preserveCase = true) }
                        ?: Muted("A Toolkit preview is unavailable for this font.")
                }
                SiteButton("Use in Toolkit", {
                    vm.set(Keys.GALAXY_APP_FONT, selectedGalaxy)
                }, enabled = selectedGalaxy.isEmpty() || preview != null)
                InfoRow("Shizuku font access", if (shizukuGranted) "Granted" else "Unavailable")
                val overlay = fontOptions.firstOrNull { font ->
                    if (selectedGalaxy.isEmpty()) font.packageName == null else font.packageName == selectedGalaxy
                }
                if (overlay != null) {
                    SiteButton("Apply with Shizuku", { vm.applySystemFont(overlay) },
                        enabled = shizukuGranted && !vm.fontBusy)
                } else {
                    Muted("This Galaxy font has no writable Android font overlay. Samsung’s font picker is required for system-wide selection.")
                }
                if (shizukuGranted) Muted("System font size, bold and available Android overlays use the Shizuku shell.")
            } else if (fontOptions.isEmpty()) {
                Muted("Font families are available here when the phone exposes Android font overlays. Other fonts are managed in the phone’s settings.")
            }
            if (!hasAccess) Muted("Grant Shizuku or root on Home to change system typography from Toolkit.")
            SiteButton(if (isSamsung) "Open Samsung font picker" else "Open phone font settings", { vm.openFontSettings(context) },
                enabled = !vm.fontBusy && (vm.target.isLocal || hasAccess), modifier = Modifier.fillMaxWidth())
        }

        GlassCard(title = "System font size") {
            val presets = listOf("Small" to 0.85f, "Default" to 1f, "Large" to 1.15f, "Extra large" to 1.3f)
            ChoiceRow("Presets", presets, presets.firstOrNull { it.second == vm.fontScale.toFloatOrNull() } ?: ("Custom" to 0f),
                { it.first }, enabled = canEdit) { vm.applyFontScale(it.second.toString()) }
            if (hasAccess) {
                SliderSetting(
                    title = "Custom size",
                    valueText = "${vm.fontScale}×",
                    value = (vm.fontScale.toFloatOrNull() ?: 1f).coerceIn(0.5f, 2.0f),
                    range = 0.5f..2.0f,
                    onChange = { vm.fontScale = String.format(java.util.Locale.US, "%.2f", it) }
                )
                SiteButton("Apply size", { vm.applyFontScale(vm.fontScale) }, enabled = canEdit)
            }
            if (vm.target.isLocal && settings.showDescriptions) Text(sample, style = MaterialTheme.typography.bodyLarge)
            SiteButton("Refresh phone settings", vm::refreshSystemFonts,
                enabled = !vm.fontBusy && (vm.target.isLocal || hasAccess))
        }
        if (vm.fontLog.isNotEmpty()) {
            LogCard("Output", vm.fontLog, settings.terminalFontSize, onClear = { vm.fontLog.clear() }, maxHeight = 220.dp)
        }
    }
}
