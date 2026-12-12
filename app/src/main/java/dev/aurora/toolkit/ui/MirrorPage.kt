package dev.aurora.toolkit.ui

import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.aurora.toolkit.ToolkitViewModel
import dev.aurora.toolkit.core.MirrorQuality
import dev.aurora.toolkit.core.Target
import kotlinx.coroutines.CancellationException

@Composable
fun MirrorPage(vm: ToolkitViewModel) {
    val backend by vm.activeBackend.collectAsStateWithLifecycle()
    var quality by rememberSaveable { mutableStateOf(MirrorQuality.BALANCED) }
    var session by remember { mutableStateOf<Target?>(null) }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { session = null }

    PageColumn("Screen mirror", "View a connected Android phone with scrcpy") {
        TargetCard(vm)
        GlassCard(title = "Video") {
            ChoiceRow("Quality", MirrorQuality.entries, quality, { it.label }) { quality = it }
            if (vm.target.isLocal) {
                Muted("Connect another phone through ADB, then select it above.")
            }
            if (backend == null) Muted("Grant Shizuku or root access on this phone to run ADB.")
            SiteButton("Start mirroring", { session = vm.target }, enabled = backend != null && !vm.target.isLocal)
        }
    }
    session?.let { MirrorDialog(vm, it, quality) { session = null } }
}

@Composable
private fun MirrorDialog(vm: ToolkitViewModel, target: Target, quality: MirrorQuality, onClose: () -> Unit) {
    var surface by remember { mutableStateOf<Surface?>(null) }
    var resolution by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var failure by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(surface) {
        val output = surface ?: return@LaunchedEffect
        failure = null
        resolution = null
        try {
            vm.mirrorScreen(target, quality, output) { width, height -> resolution = width to height }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            failure = error.message ?: "The mirror connection ended"
        }
    }

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(target.label, style = MaterialTheme.typography.titleMedium)
                    Muted(resolution?.let { "${it.first} × ${it.second} · ${quality.label}" } ?: quality.label)
                }
                SiteButton("Close", onClose)
            }
            BoxWithConstraints(
                Modifier.fillMaxWidth().weight(1f).background(Color.Black),
                contentAlignment = Alignment.Center
            ) {
                val aspect = resolution?.let { it.first.toFloat() / it.second } ?: (9f / 16f)
                val width = minOf(maxWidth, maxHeight * aspect)
                AndroidView(
                    modifier = Modifier.size(width, width / aspect),
                    factory = { context ->
                        SurfaceView(context).apply {
                            holder.addCallback(object : SurfaceHolder.Callback {
                                override fun surfaceCreated(holder: SurfaceHolder) { surface = holder.surface }
                                override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = Unit
                                override fun surfaceDestroyed(holder: SurfaceHolder) { surface = null }
                            })
                        }
                    }
                )
                if (failure != null || resolution == null) {
                    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface), contentAlignment = Alignment.Center) {
                        Text(failure ?: "Connecting to ${target.label}…", modifier = Modifier.padding(20.dp))
                    }
                }
            }
        }
    }
}
