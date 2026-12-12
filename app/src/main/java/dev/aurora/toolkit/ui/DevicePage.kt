package dev.aurora.toolkit.ui

import android.os.Build
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.aurora.toolkit.ToolkitViewModel

@Composable
fun DevicePage(vm: ToolkitViewModel) {
    val ctx = LocalContext.current
    LaunchedEffect(Unit) {
        if (vm.rootReport == null && !vm.checking) vm.runChecks()
        vm.loadImei()
    }
    val settings by vm.settings.collectAsStateWithLifecycle()
    val imeis = vm.deviceImeis

    val root = vm.rootReport
    val knox = vm.knoxReport
    val props = vm.deviceProps

    PageColumn("Device", "Root, Knox and basic info for the selected phone") {
        TargetCard(vm)
        GlassCard(title = "This phone") {
            InfoRow("Manufacturer", Build.MANUFACTURER.ifBlank { "Unknown" })
            InfoRow("Brand", Build.BRAND.ifBlank { "Unknown" })
            InfoRow("Model", Build.MODEL.ifBlank { "Unknown" })
            InfoRow("Device", Build.DEVICE.ifBlank { "Unknown" })
            if (imeis.isNotEmpty()) {
                imeis.forEachIndexed { index, raw ->
                    val label = if (imeis.size > 1) "IMEI ${index + 1}" else "IMEI"
                    val display = if (settings.hideImei) {
                        if (raw.length > 4) raw.take(6) + "••••••••" else "•••••••••••••••"
                    } else {
                        raw
                    }
                    InfoRow(label, display)
                }
            } else {
                InfoRow("IMEI", vm.imeiStatus)
            }
            InfoRow("Android", Build.VERSION.RELEASE ?: "Unknown")
            InfoRow("SDK", Build.VERSION.SDK_INT.toString())
            InfoRow("Security patch", Build.VERSION.SECURITY_PATCH.ifBlank { "Unknown" })
            InfoRow("Build", Build.DISPLAY.ifBlank { "Unknown" })
            Muted("Basic details, root status and Knox indicators are shown together. Some protected values may only be available with root or on supported Samsung devices.")
        }
        SiteButton(
            text = if (vm.checking) "Checking device, root & Knox" else "Refresh all device checks",
            onClick = vm::runChecks,
            enabled = !vm.checking,
            modifier = Modifier.fillMaxWidth()
        )
        vm.checkError?.let { message ->
            GlassCard { Text(message, color = Base.error) }
        }
        if (root != null) {
            GlassCard(title = "Root") {
                StatusBadge(
                    text = if (root.granted) "Rooted, root access granted" else "Root access not granted",
                    tone = if (root.granted) Tone.GOOD else Tone.BAD
                )
                InfoRow("Root manager app", root.managers.joinToString().ifEmpty { "None found" })
                if (root.traces.isNotEmpty()) {
                    InfoRow("Found in /data/adb", root.traces.joinToString { it.substringAfterLast('/') })
                }
                if (!root.granted && root.managers.isNotEmpty()) {
                    Muted("A root manager is installed but did not grant root. Open it, allow access, then run the checks again.")
                }
            }
        }
        if (knox != null) {
            GlassCard(title = "Knox") {
                val badge = when (knox.tripped) {
                    true -> "Knox tripped" to Tone.BAD
                    false -> "Knox intact" to Tone.GOOD
                    null -> "Knox status not reported" to Tone.NEUTRAL
                }
                StatusBadge(badge.first, badge.second)
                InfoRow("Warranty bit", knox.warrantyBit ?: "Not reported")
                InfoRow("EM status", knox.emStatus ?: "Not reported")
                InfoRow("Bootloader locked", knox.bootloaderLocked ?: "Not reported")
                InfoRow("Verified boot", knox.verifiedBoot ?: "Not reported")
                InfoRow("Knox version", knox.knoxVersion ?: "Not reported")
                if (!knox.samsung) Muted("This phone does not report Samsung as manufacturer, so Knox values may be missing.")
            }
        }
        if (props.isNotEmpty()) {
            GlassCard(title = "Info") {
                InfoRow("Manufacturer", props["ro.product.manufacturer"].orEmpty().ifEmpty { "Unknown" })
                InfoRow("Model", props["ro.product.model"].orEmpty().ifEmpty { "Unknown" })
                InfoRow("Android", props["ro.build.version.release"].orEmpty().ifEmpty { "Unknown" })
                InfoRow("Security patch", props["ro.build.version.security_patch"].orEmpty().ifEmpty { "Unknown" })
                InfoRow("Bootloader", props["ro.bootloader"].orEmpty().ifEmpty { "Unknown" })
            }
        }

        val context = LocalContext.current
        var showEasterEgg by remember { mutableStateOf(false) }

        if (showEasterEgg) {
            AlertDialog(
                onDismissRequest = { showEasterEgg = false },
                containerColor = MaterialTheme.colorScheme.surface,
                shape = shape(),
                title = { Text("🐣 Easter Egg") },
                text = { Text("Android Easter Egg (com.android.egg) is not installed or available on this device.") },
                confirmButton = {
                    SiteButton("OK", onClick = { showEasterEgg = false })
                }
            )
        }

        var showDebloat by remember { mutableStateOf(false) }

        if (showDebloat) {
            DebloatDialog(vm = vm, onDismiss = { showDebloat = false })
        }

        SiteButton(
            text = "Debloat & App Manager",
            onClick = {
                vm.loadInstalledApps()
                showDebloat = true
            },
            modifier = Modifier.fillMaxWidth()
        )

        SiteButton(
            text = "Open Android Easter Egg",
            onClick = {
                if (!openAndroidEasterEgg(context)) {
                    showEasterEgg = true
                }
            },
            modifier = Modifier.fillMaxWidth()
        )
    }
}

private fun openAndroidEasterEgg(context: android.content.Context): Boolean {
    val pm = context.packageManager
    val packages = listOf("com.android.egg", "com.google.android.egg")
    for (pkg in packages) {
        val launchIntent = pm.getLaunchIntentForPackage(pkg)
        if (launchIntent != null) {
            try {
                context.startActivity(launchIntent)
                return true
            } catch (_: Exception) {
                // continue
            }
        }
        try {
            val pkgInfo = pm.getPackageInfo(pkg, android.content.pm.PackageManager.GET_ACTIVITIES)
            val activities = pkgInfo.activities
            if (activities != null) {
                val targetActivity = activities.firstOrNull { it.name.contains("PlatLogo", ignoreCase = true) || it.name.contains("Egg", ignoreCase = true) }
                    ?: activities.firstOrNull { it.exported }
                if (targetActivity != null) {
                    val intent = android.content.Intent().setClassName(pkg, targetActivity.name).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(intent)
                    return true
                }
            }
        } catch (_: Exception) {
            // continue
        }
    }
    return false
}
