package dev.aurora.toolkit.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.aurora.toolkit.ToolkitViewModel
import dev.aurora.toolkit.WidgetMetric
import dev.aurora.toolkit.core.BatterySnapshot
import dev.aurora.toolkit.core.DeviceTelemetry
import dev.aurora.toolkit.core.HardwareSnapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DashboardWidgets(openBattery: () -> Unit) {
    val context = LocalContext.current.applicationContext
    var selected by remember { mutableStateOf(WidgetMetric.selection(context)) }
    var editing by rememberSaveable { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { refresh++ }
    val battery by produceState<BatterySnapshot?>(null, refresh) {
        value = withContext(Dispatchers.IO) { DeviceTelemetry.battery(context) }
    }

    GlassCard {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("My widgets", style = MaterialTheme.typography.titleLarge)
            SiteButton(if (editing) "Done" else "Customize", { editing = !editing })
        }
        if (editing) {
            Muted("Choose the readings shown here and on your Android home screen widgets.")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WidgetMetric.entries.forEach { metric ->
                    FilterChip(
                        selected = metric in selected, enabled = metric !in selected || selected.size > 1,
                        onClick = {
                            selected = if (metric in selected) selected - metric else selected + metric
                            WidgetMetric.save(context, selected)
                        },
                        label = { Text(metric.label) }
                    )
                }
            }
        }
        battery?.let { snapshot ->
            WidgetMetric.entries.filter { it in selected }.chunked(2).forEach { pair ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (metric in pair) {
                        Column(
                            Modifier.weight(1f).clip(shape(0.75f))
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.10f))
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Text(metric.label, style = MaterialTheme.typography.labelMedium, color = Base.muted)
                            Text(metric.display(snapshot), style = MaterialTheme.typography.titleMedium, preserveCase = true)
                        }
                    }
                }
            }
        }
        SiteButton("Battery details", openBattery)
    }
}

@Composable
fun BatteryPage(vm: ToolkitViewModel) {
    var refresh by remember { mutableIntStateOf(0) }
    val target = vm.target
    val backend by vm.activeBackend.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { refresh++ }
    val battery by produceState<Result<BatterySnapshot>?>(null, target, refresh, backend) {
        value = null
        try {
            value = Result.success(vm.readBattery(target))
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            value = Result.failure(error)
        }
    }
    PageColumn("Battery", "Charge, battery condition and device-reported health") {
        TargetCard(vm)
        SiteButton("Refresh battery", { refresh++ }, enabled = battery != null)
        val snapshot = battery?.getOrNull()
        if (snapshot == null) {
            GlassCard { Muted(if (battery == null) "Reading battery data…" else "Could not read battery data. Check the connection and try again.") }
        } else {
            GlassCard(title = "Charge") {
                snapshot.percent?.let { percent ->
                    Text("$percent%", style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.primary)
                    val motion = LocalInterfaceMotion.current
                    val progress = remember { Animatable(if (motion) 0f else percent / 100f) }
                    LaunchedEffect(percent, motion) {
                        if (motion) progress.animateTo(percent / 100f, tween(450))
                        else progress.snapTo(percent / 100f)
                    }
                    LinearProgressIndicator(progress = { progress.value }, modifier = Modifier.fillMaxWidth())
                }
                InfoRow("Status", snapshot.charging ?: "Not reported")
                InfoRow("Temperature", snapshot.temperature?.let { "$it °C" } ?: "not reported", preserveCase = true)
                InfoRow("Voltage", snapshot.millivolts?.let { "$it mV" } ?: "not reported", preserveCase = true)
                InfoRow("Charge remaining", snapshot.chargeMicroAh?.let { "${it / 1000} mAh" } ?: "not reported", preserveCase = true)
                InfoRow("Battery current", snapshot.currentMicroAmps?.let { "${it / 1000} mA" } ?: "not reported", preserveCase = true)
                InfoRow("Average current", snapshot.averageMicroAmps?.let { "${it / 1000} mA" } ?: "not reported", preserveCase = true)
            }
            GlassCard(title = "Battery health") {
                InfoRow("Condition", snapshot.condition ?: "Not reported")
                InfoRow("Estimated capacity retained", snapshot.healthPercent?.let { "$it%" } ?: "Not reported")
                InfoRow("Charge cycles", snapshot.cycles?.toString() ?: "Not reported")
                if (snapshot.cycles == null) snapshot.samsungUsage?.let { InfoRow("Samsung usage counter", it.toString()) }
                InfoRow("Full charge capacity", snapshot.fullMicroAh?.let { "${it / 1000} mAh" } ?: "not reported", preserveCase = true)
                InfoRow("Design capacity", snapshot.designMicroAh?.let { "${it / 1000} mAh" } ?: "not reported", preserveCase = true)
                InfoRow("Battery chemistry", snapshot.technology ?: "Not reported")
                snapshot.healthSource?.let { InfoRow("Health reading from", it) }
                Muted("Readings checked through ${snapshot.diagnostics}.")
                if (target.isLocal && backend == null && (snapshot.healthPercent == null || snapshot.cycles == null)) {
                    Muted("Grant Shizuku or root on Home to check additional battery diagnostics, then refresh.")
                }
            }
        }
    }
}

@Composable
fun HardwareCard(vm: ToolkitViewModel) {
    val target = vm.target
    var refresh by remember { mutableIntStateOf(0) }
    val hardware by produceState<Result<HardwareSnapshot>?>(null, target, refresh) {
        value = null
        try {
            value = Result.success(vm.readHardware(target))
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            value = Result.failure(error)
        }
    }
    GlassCard(title = "Hardware · ${target.label}") {
        val snapshot = hardware?.getOrNull()
        if (snapshot != null) {
            snapshot.rows.forEach { (label, value) -> InfoRow(label, value, preserveCase = value != "Not reported") }
        } else {
            Muted(if (hardware == null) "Reading hardware…" else "Could not read hardware. Check the connection and try again.")
        }
        SiteButton("Refresh hardware", { refresh++ }, enabled = hardware != null)
    }
}
