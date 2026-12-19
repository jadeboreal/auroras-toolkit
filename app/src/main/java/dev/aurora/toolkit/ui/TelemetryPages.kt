package dev.aurora.toolkit.ui

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Size
import coil.transform.Transformation
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.aurora.toolkit.ToolkitViewModel
import dev.aurora.toolkit.WidgetMetric
import dev.aurora.toolkit.WidgetReadings
import dev.aurora.toolkit.core.BatterySnapshot
import dev.aurora.toolkit.core.CpuClocks
import dev.aurora.toolkit.core.DeviceTelemetry
import dev.aurora.toolkit.core.HardwareSnapshot
import dev.aurora.toolkit.core.ProcessorArtwork
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

@Composable
private fun rememberWidgetSelection(): Set<WidgetMetric> {
    val context = LocalContext.current.applicationContext
    var selected by remember(context) { mutableStateOf(WidgetMetric.selection(context)) }
    DisposableEffect(context) {
        val unsubscribe = WidgetMetric.observe(context) { selected = it }
        onDispose { unsubscribe() }
    }
    return selected
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WidgetSettings() {
    val context = LocalContext.current.applicationContext
    val selected = rememberWidgetSelection()
    GlassCard(title = "Widgets") {
        Muted("Choose the readings for Toolkit Home and the Android launcher widget.")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            WidgetMetric.entries.forEach { metric ->
                FilterChip(
                    selected = metric in selected,
                    enabled = metric !in selected || selected.size > 1,
                    onClick = { WidgetMetric.save(context, if (metric in selected) selected - metric else selected + metric) },
                    label = { Text(metric.label) }
                )
            }
        }
    }
}

@Composable
fun DashboardWidgets(vm: ToolkitViewModel, navigate: (Page) -> Unit) {
    val context = LocalContext.current.applicationContext
    val selected = rememberWidgetSelection()
    var refresh by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { refresh++ }
    val backend by vm.activeBackend.collectAsStateWithLifecycle()
    val readings by produceState<WidgetReadings?>(null, refresh, selected, backend) {
        val snapshot = withContext(Dispatchers.IO) { WidgetReadings.read(context, selected) }
        val shellBattery = if (snapshot.battery != null && backend != null) {
            vm.readBattery(dev.aurora.toolkit.core.Target.Local)
        } else snapshot.battery
        val refreshed = snapshot.copy(battery = shellBattery)
        value = refreshed
        val system = snapshot.system
        if (system != null && system.socTemperature == null && WidgetMetric.SOC_TEMPERATURE in selected) {
            value = refreshed.copy(system = system.copy(socTemperature = vm.readLocalChipTemperature()))
        }
    }

    GlassCard {
        Text("Device readings", style = MaterialTheme.typography.titleLarge)
        readings?.let { snapshot ->
            WidgetMetric.entries.filter { it in selected }.chunked(2).forEach { pair ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (metric in pair) {
                        Column(
                            Modifier.weight(1f).clip(shape())
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f))
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(metric.label, style = MaterialTheme.typography.labelMedium, color = Base.muted)
                            Text(metric.display(context, snapshot), style = MaterialTheme.typography.titleMedium, color = LocalPalette.current.link, preserveCase = true)
                        }
                    }
                }
            }
        }
        val hardware = selected.any { it.isHardware }
        SiteButton(if (hardware) "Device details" else "Battery details", {
            vm.selectTarget(dev.aurora.toolkit.core.Target.Local)
            navigate(if (hardware) Page.DEVICE else Page.BATTERY)
        })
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
                snapshot.samsungUsage?.let { InfoRow("Samsung usage counter", it.toString()) }
                InfoRow("Full charge capacity", snapshot.fullMicroAh?.let { "${it / 1000} mAh" } ?: "not reported", preserveCase = true)
                InfoRow("Design capacity", snapshot.designMicroAh?.let { "${it / 1000} mAh" } ?: "Not reported", preserveCase = true)
                snapshot.referenceCapacityMicroAh?.let {
                    InfoRow("Reference capacity", "${it / 1000} mAh", preserveCase = true)
                }
                InfoRow("Battery chemistry", snapshot.technology ?: "Not reported")
                snapshot.healthSource?.let { InfoRow("Health reading from", it) }
                Muted(snapshot.diagnostics)
                if (backend != null && (snapshot.healthPercent == null || snapshot.cycles == null || snapshot.designMicroAh == null)) {
                    Muted("Cycle count and design capacity depend on what the phone reports.")
                }
                if (target.isLocal && backend == null && (snapshot.healthPercent == null || snapshot.cycles == null)) {
                    Muted("Grant Shizuku or root on Home to check additional battery diagnostics, then refresh.")
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HardwareSection(vm: ToolkitViewModel) {
    val target = vm.target
    val clipboard = LocalClipboardManager.current
    var refresh by remember { mutableIntStateOf(0) }
    val backend by vm.activeBackend.collectAsStateWithLifecycle()
    val hardware by key(target) {
        produceState<Result<HardwareSnapshot>?>(null, refresh, backend) {
            try {
                value = Result.success(vm.readHardware(target))
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                value = Result.failure(error)
            }
        }
    }
    val snapshot = hardware?.getOrNull()
    ProcessorCard(snapshot, loading = hardware == null)
    TargetCard(vm)
    GlassCard(title = "Hardware · ${target.label}") {
        if (snapshot != null) {
            snapshot.rows.forEach { (label, value) -> InfoRow(label, value, preserveCase = true) }
        } else {
            Muted(if (hardware == null) "Reading hardware…" else "Could not read hardware. Check the connection and try again.")
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SiteButton("Refresh hardware", { refresh++ }, enabled = hardware != null)
            if (snapshot != null) {
                SiteButton("Copy hardware details", {
                    val report = buildString {
                        snapshot.rows.forEach { (label, value) -> appendLine("$label: $value") }
                        snapshot.clocks.minKHz?.let { appendLine("CPU minimum: ${CpuClocks.ghz(it)}") }
                        snapshot.clocks.maxKHz?.let { appendLine("CPU maximum: ${CpuClocks.ghz(it)}") }
                        snapshot.clocks.sampledKHz?.let { appendLine("Fastest clock at refresh: ${CpuClocks.ghz(it)}") }
                    }.trimEnd()
                    clipboard.setText(AnnotatedString(report))
                })
            }
        }
    }
}

@Composable
private fun ProcessorCard(hardware: HardwareSnapshot?, loading: Boolean) {
    val processor = hardware?.processor
    val artwork = processor?.artwork
    val context = LocalContext.current
    var imageFailed by remember(artwork) { mutableStateOf(false) }
    GlassCard {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.size(86.dp).clip(shape()).background(MaterialTheme.colorScheme.background),
                contentAlignment = Alignment.Center
            ) {
                ProcessorPlaceholder()
                if (artwork != null && !imageFailed) {
                    val request = remember(context, artwork) {
                        ImageRequest.Builder(context)
                            .data(artwork.url)
                            .size(Size.ORIGINAL)
                            .transformations(ProcessorCrop(artwork))
                            .build()
                    }
                    AsyncImage(
                        model = request,
                        contentDescription = "Manufacturer image of ${processor.name}",
                        modifier = Modifier.matchParentSize(),
                        contentScale = ContentScale.Fit,
                        onError = { imageFailed = true }
                    )
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    processor?.name ?: if (loading) "Reading processor…" else "Processor not reported",
                    style = MaterialTheme.typography.titleLarge,
                    preserveCase = processor != null
                )
                if (hardware != null) {
                    val details = listOfNotNull(
                        hardware.availableCores?.let { "$it available cores" },
                        hardware.primaryAbi
                    ).joinToString(" · ")
                    if (details.isNotEmpty()) Muted(details)
                    val clocks = hardware.clocks
                    val minimum = clocks.minKHz
                    val maximum = clocks.maxKHz
                    val speed = when {
                        minimum != null && maximum != null && minimum < maximum ->
                            "${CpuClocks.ghz(minimum)} – ${CpuClocks.ghz(maximum)}"
                        maximum != null -> "up to ${CpuClocks.ghz(maximum)}"
                        minimum != null -> "minimum ${CpuClocks.ghz(minimum)}"
                        else -> "clock range unavailable"
                    }
                    Text(speed, style = MaterialTheme.typography.bodyMedium, preserveCase = true)
                    clocks.sampledKHz?.let {
                        Text("fastest at refresh · ${CpuClocks.ghz(it)}", color = Base.muted,
                            style = MaterialTheme.typography.bodySmall, preserveCase = true)
                    }
                }
            }
        }
    }
}

private class ProcessorCrop(private val artwork: ProcessorArtwork) : Transformation {
    override val cacheKey = "processor-crop:${artwork.cropHeight}:${artwork.centerY}"

    override suspend fun transform(input: Bitmap, size: Size): Bitmap {
        val edge = (input.height * artwork.cropHeight).roundToInt()
            .coerceIn(1, minOf(input.width, input.height))
        val left = (input.width - edge) / 2
        val top = (input.height * artwork.centerY - edge / 2f).roundToInt().coerceIn(0, input.height - edge)
        return Bitmap.createBitmap(input, left, top, edge, edge)
    }
}

@Composable
private fun ProcessorPlaceholder() {
    val color = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
    Canvas(Modifier.size(42.dp)) {
        val edge = size.width
        val inset = edge * 0.22f
        val far = edge - inset
        val stroke = Stroke(2.dp.toPx())
        drawRoundRect(color, Offset(inset, inset), androidx.compose.ui.geometry.Size(far - inset, far - inset),
            CornerRadius(4.dp.toPx()), style = stroke)
        for (fraction in listOf(0.36f, 0.50f, 0.64f)) {
            val pin = edge * fraction
            drawLine(color, Offset(pin, 0f), Offset(pin, inset), stroke.width)
            drawLine(color, Offset(pin, far), Offset(pin, edge), stroke.width)
            drawLine(color, Offset(0f, pin), Offset(inset, pin), stroke.width)
            drawLine(color, Offset(far, pin), Offset(edge, pin), stroke.width)
        }
    }
}
