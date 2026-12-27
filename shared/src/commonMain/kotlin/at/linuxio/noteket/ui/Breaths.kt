package at.linuxio.noteket.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import at.linuxio.noteket.logic.COUNTING
import at.linuxio.noteket.logic.breaths
import at.linuxio.noteket.logic.count
import kotlinx.coroutines.delay

/**
 * Counts breaths: a tap for each of them, and the eyes stay on the pet instead of on a clock. The first tap starts the time,
 * and when it is over [onCount] gets how many there are in a minute.
 */
@Composable
fun BreathCounter(onCount: (Double) -> Unit) {
    val haptic = LocalHapticFeedback.current
    val tell by rememberUpdatedState(onCount)
    // each count is another one, so that a new one never goes on with the time of the last
    var round by remember { mutableIntStateOf(0) }
    var running by remember { mutableStateOf(false) }
    var taps by remember { mutableStateOf(emptyList<Long>()) }
    var seconds by remember { mutableIntStateOf(0) }
    /** The time is over, and a finger that still taps along does not begin anew. */
    var over by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    // read by a tap only: nothing is drawn anew for each picture
    val gone = remember { longArrayOf(0) }
    if (running) LaunchedEffect(round) {
        val start = withFrameMillis { it }
        while (gone[0] < COUNTING) {
            gone[0] = withFrameMillis { it } - start
            seconds = (gone[0] / 1000).toInt()
        }
        over = true
        val found = breaths(taps)
        failed = found == null
        if (found != null) tell(found)
        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
        delay(2500)
        running = false
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(
            Modifier.fillMaxWidth().heightIn(min = 132.dp).tap(RoundedCornerShape(Sizes.card), look.accentSoft) {
                if (running && over) return@tap
                if (!running) {
                    over = false
                    gone[0] = 0
                    seconds = 0
                    taps = emptyList()
                    round++
                    running = true
                }
                taps = taps + gone[0]
                haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
            }.padding(Sizes.pad),
            Arrangement.spacedBy(8.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
        ) {
            Text(if (running) "${taps.size}" else "Tap with every breath", color = look.accentText, style = if (running) Type.figure else Type.heading, textAlign = TextAlign.Center)
            if (running) {
                val left = (COUNTING / 1000).toInt() - seconds
                Bar(1 - left * 1000f / COUNTING)
                Muted(if (over) "Done" else "${count(left.coerceAtLeast(0), "second")} left", color = look.accentText)
            } else Muted(
                if (failed) "Those were too few taps. Begin again with the next breath." else "For 30 seconds while it sleeps. In and out is one breath, and the first tap starts the time.",
                color = look.accentText, align = TextAlign.Center,
            )
        }
        if (running && !over) TextButton("Stop") { running = false }
    }
}
