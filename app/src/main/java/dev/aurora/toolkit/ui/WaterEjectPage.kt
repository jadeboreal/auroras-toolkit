package dev.aurora.toolkit.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import dev.aurora.toolkit.ToolkitViewModel
import kotlin.math.roundToInt

@Composable
fun WaterEjectPage(vm: ToolkitViewModel) {
    val context = LocalContext.current
    var isRunning by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var frequency by remember { mutableFloatStateOf(165f) }

    val ejector = remember { SpeakerWaterEjector(context) }

    DisposableEffect(Unit) {
        onDispose {
            ejector.stop()
        }
    }

    PageColumn("Water Ejector", "Eject water from speakers using 165 Hz sound waves & haptics") {
        GlassCard(title = "Ejection Instructions") {
            Muted("1. Turn phone volume to 100%\n2. Point speaker grilles facing downwards\n3. Tap Start to begin the 15-second 165 Hz audio & vibration sweep")
        }

        GlassCard(title = "Ejection Frequency") {
            SliderSetting(
                title = "Sound Frequency",
                valueText = "${frequency.roundToInt()} Hz",
                value = frequency,
                range = 140f..220f
            ) { frequency = it }
            Muted("165 Hz is the optimal frequency for ejecting trapped water from mobile speakers.")
        }

        GlassCard(title = "Water Ejection Status") {
            StatusBadge(
                text = if (isRunning) "Ejecting water... ${(progress * 100).roundToInt()}% (${frequency.roundToInt()} Hz)" else "Ready to eject water",
                tone = if (isRunning) Tone.WARN else Tone.GOOD
            )

            SiteButton(
                text = if (isRunning) "Stop Water Ejection" else "Start Water Ejection (15s)",
                onClick = {
                    if (isRunning) {
                        ejector.stop()
                        isRunning = false
                        progress = 0f
                    } else {
                        isRunning = true
                        progress = 0f
                        ejector.start(
                            frequency.toDouble(),
                            { p -> progress = p },
                            {
                                isRunning = false
                                progress = 0f
                            }
                        )
                    }
                },
                danger = isRunning,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
