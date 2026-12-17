package dev.aurora.toolkit.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlin.random.Random
import kotlinx.coroutines.delay

private enum class ArcadeGame(val title: String) {
    SWEEP("Signal Sweep"),
    MEMORY("Signal Memory")
}

@Composable
internal fun ChangelogArcade(onDismiss: () -> Unit) {
    var game by rememberSaveable { mutableStateOf<ArcadeGame?>(null) }
    fun goBack() {
        if (game == null) onDismiss() else game = null
    }

    AlertDialog(
        onDismissRequest = ::goBack,
        title = { Text(game?.title ?: "Toolkit Arcade") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                when (game) {
                    ArcadeGame.SWEEP -> SignalSweep()
                    ArcadeGame.MEMORY -> SignalMemory()
                    null -> ArcadeGame.entries.forEach { choice ->
                        SiteButton(choice.title, { game = choice }, modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        },
        confirmButton = { SiteButton(if (game == null) "Close" else "Back to games", ::goBack) }
    )
}

@Composable
private fun SignalSweep() {
    var timeLeft by rememberSaveable { mutableIntStateOf(0) }
    var score by rememberSaveable { mutableIntStateOf(0) }
    var signal by rememberSaveable { mutableIntStateOf(-1) }

    LaunchedEffect(timeLeft > 0) {
        while (timeLeft > 0) {
            delay(1000)
            timeLeft--
        }
    }

    Muted("Tap the lit square as many times as you can in 20 seconds.")
    Text("Score $score · ${timeLeft}s", style = MaterialTheme.typography.titleMedium)
    repeat(3) { row ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            repeat(3) { column ->
                val cell = row * 3 + column
                val lit = timeLeft > 0 && signal == cell
                SiteButton(
                    if (lit) "Signal" else (cell + 1).toString(),
                    {
                        if (timeLeft > 0 && signal == cell) {
                            score++
                            signal = (signal + Random.nextInt(1, 9)) % 9
                        }
                    },
                    modifier = Modifier.weight(1f),
                    enabled = timeLeft > 0,
                    danger = lit
                )
            }
        }
    }
    if (timeLeft == 0) {
        SiteButton(if (signal < 0) "Start" else "Play again", {
            score = 0
            signal = Random.nextInt(9)
            timeLeft = 20
        })
    }
}

@Composable
private fun SignalMemory() {
    val pads = listOf("Circle", "Wave", "Star", "Diamond")
    var pattern by rememberSaveable { mutableStateOf(arrayListOf<Int>()) }
    var next by rememberSaveable { mutableIntStateOf(0) }
    var failed by rememberSaveable { mutableStateOf(false) }
    var showing by rememberSaveable { mutableStateOf(false) }
    var lit by rememberSaveable { mutableIntStateOf(-1) }

    LaunchedEffect(pattern, showing) {
        if (showing) {
            lit = -1
            delay(350)
            for (pad in pattern) {
                lit = pad
                delay(520)
                lit = -1
                delay(170)
            }
            showing = false
        }
    }

    Muted("Watch the pads, then tap them in the same order.")
    val status = when {
        failed -> "You completed ${pattern.size - 1} rounds."
        showing && lit >= 0 -> pads[lit]
        showing -> "Watch"
        pattern.isEmpty() -> "Ready to play?"
        else -> "Round ${pattern.size} · ${next + 1} of ${pattern.size}"
    }
    Text(status, style = MaterialTheme.typography.titleMedium)
    repeat(2) { row ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            repeat(2) { column ->
                val pad = row * 2 + column
                SiteButton(
                    pads[pad],
                    {
                        if (!failed && !showing && next < pattern.size) {
                            if (pattern[next] != pad) {
                                failed = true
                            } else {
                                next++
                                if (next == pattern.size) {
                                    next = 0
                                    showing = true
                                    pattern = ArrayList(pattern + Random.nextInt(pads.size))
                                }
                            }
                        }
                    },
                    modifier = Modifier.weight(1f),
                    enabled = showing || (pattern.isNotEmpty() && !failed),
                    danger = lit == pad
                )
            }
        }
    }
    if (pattern.isEmpty() || failed) {
        SiteButton(if (failed) "Play again" else "Start", {
            next = 0
            failed = false
            showing = true
            pattern = arrayListOf(Random.nextInt(pads.size))
        })
    }
}
