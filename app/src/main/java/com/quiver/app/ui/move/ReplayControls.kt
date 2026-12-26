package com.quiver.app.ui.move

import com.quiver.app.ui.components.buzz
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quiver.app.R
import com.quiver.app.move.PaceColours
import com.quiver.app.ui.locale.tr
import com.quiver.app.ui.theme.Accents
import com.quiver.app.ui.theme.Mono
import com.quiver.app.ui.theme.Quiver
import com.quiver.app.ui.components.glass
import kotlin.math.roundToInt

/** A card in the right-hand control column, like the layer buttons on a map app. */
@Composable
fun ControlStack(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.width(66.dp).glass(Quiver.colors, RoundedCornerShape(18.dp)).padding(5.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        content = content,
    )
}

/** Icon with its name underneath; filled with the accent when [on]. */
@Composable
fun ControlButton(icon: ImageVector, label: String, on: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    val ac = Accents.Move
    val tint = if (on) ac.on else Quiver.colors.text
    Column(
        Modifier.width(56.dp).alpha(if (enabled) 1f else 0.35f).clip(RoundedCornerShape(13.dp))
            .background(if (on) ac.a else Color.Transparent).clickable(enabled, onClick = onClick).padding(vertical = 7.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(21.dp))
        Text(label, fontSize = 10.sp, fontWeight = FontWeight.Medium, color = tint, maxLines = 1)
    }
}

/**
 * Everything about playing the replay, in one card: the live readout, play/pause,
 * and a timeline that is the route's elevation profile in pace colours. Drag it to scrub.
 */
@Composable
fun ReplayDock(replay: ReplayState, modifier: Modifier = Modifier) {
    val ac = Accents.Move
    val colors = Quiver.colors
    val track = replay.track
    val at = replay.at
    Column(modifier.fillMaxWidth().glass(colors, RoundedCornerShape(24.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(replay.label(at ?: (track.size - 1f)), fontSize = 13.sp, fontFamily = Mono, fontWeight = FontWeight.Bold, color = colors.text)
                val alt = track[(at ?: (track.size - 1f)).toInt().coerceIn(0, track.lastIndex)].altM
                if (alt != null) Text("${alt.roundToInt()} m", fontSize = 11.sp, fontFamily = Mono, color = colors.dim)
            }
            Box(
                Modifier.clip(RoundedCornerShape(10.dp)).background(colors.text.copy(alpha = 0.08f))
                    .clickable { replay.speed = if (replay.speed >= 4f) 1f else replay.speed * 2 }.padding(horizontal = 12.dp, vertical = 8.dp),
            ) { Text("${replay.speed.toInt()}×", fontSize = 13.sp, fontFamily = Mono, fontWeight = FontWeight.Bold, color = colors.text) }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val playLabel = tr(if (replay.playing) R.string.move_replay_stop else R.string.move_replay)
            Box(
                Modifier.size(52.dp).clip(CircleShape).background(ac.a).clickable { replay.toggle() }.semantics { contentDescription = playLabel },
                contentAlignment = Alignment.Center,
            ) { Icon(if (replay.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, null, tint = ac.on, modifier = Modifier.size(28.dp)) }
            Timeline(replay, Modifier.weight(1f).height(52.dp))
        }
        PaceLegend()
    }
}

@Composable
private fun Timeline(replay: ReplayState, modifier: Modifier) {
    val view = androidx.compose.ui.platform.LocalView.current
    val colors = Quiver.colors
    val track = replay.track
    // Per fix: how far along (0..1), bar height (elevation, 0..1) and pace colour.
    val bars = remember(track) {
        val levels = PaceColours.levels(track)
        val alts = track.mapNotNull { it.altM }
        val lo = alts.minOrNull() ?: 0.0
        val span = ((alts.maxOrNull() ?: 0.0) - lo).coerceAtLeast(20.0)
        track.indices.map { i ->
            Triple(
                replay.distFracOf(i),
                (((track[i].altM ?: lo) - lo) / span).toFloat(),
                Color(PaceColours.colour(levels.getOrElse(i) { 0.5 })),
            )
        }
    }
    Canvas(
        modifier.pointerInput(replay) {
            awaitEachGesture {
                val down = awaitFirstDown()
                var bar = (down.position.x / size.width * 40).toInt()
                view.buzz()
                replay.seek(down.position.x / size.width)
                down.consume()
                do {
                    val event = awaitPointerEvent()
                    event.changes.forEach {
                        if (!it.pressed) return@forEach
                        // A tick every fortieth of the route, like a dial.
                        val at = (it.position.x / size.width * 40).toInt().coerceIn(0, 40)
                        if (at != bar) { bar = at; view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK) }
                        replay.seek(it.position.x / size.width)
                        it.consume()
                    }
                } while (event.changes.any { it.pressed })
            }
        },
    ) {
        val head = replay.progress ?: 1f
        val stroke = 3.dp.toPx()
        // 64 columns: enough to read the shape, cheap for any length of track.
        var i = 0
        for (c in 0 until 64) {
            val f = (c + 0.5f) / 64
            while (i < bars.lastIndex && bars[i].first < f) i++
            val (_, h, colour) = bars[i]
            val x = f * size.width
            val tall = size.height * (0.25f + 0.65f * h)
            drawLine(
                if (f <= head) colour else colors.text.copy(alpha = 0.18f),
                Offset(x, size.height), Offset(x, size.height - tall), stroke, StrokeCap.Round,
            )
        }
        val x = head * size.width
        drawLine(colors.text, Offset(x, 0f), Offset(x, size.height), 2.dp.toPx(), StrokeCap.Round)
        drawCircle(colors.text, 5.dp.toPx(), Offset(x, 4.dp.toPx()))
    }
}
