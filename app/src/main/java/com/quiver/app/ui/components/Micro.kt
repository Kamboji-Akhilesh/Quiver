package com.quiver.app.ui.components

import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

/** A light tap under the finger ([strong] for start and finish). Follows the phone's touch-vibration setting. */
fun View.buzz(strong: Boolean = false) {
    performHapticFeedback(if (strong) HapticFeedbackConstants.LONG_PRESS else HapticFeedbackConstants.VIRTUAL_KEY)
}

/** One short burst of dots from the middle of [modifier], with a buzz. [key] replays it. */
@Composable
fun Burst(key: Any, colour: Color, modifier: Modifier = Modifier) {
    val view = LocalView.current
    val t = remember(key) { Animatable(0f) }
    LaunchedEffect(key) {
        view.buzz(strong = true)
        t.animateTo(1f, tween(900, easing = LinearOutSlowInEasing))
    }
    Canvas(modifier) {
        val v = t.value
        if (v >= 1f) return@Canvas
        repeat(28) { i ->
            val angle = i * 2.399f // golden angle: evenly spread without looking like a clock face
            val reach = (60 + 17 * (i % 5)).dp.toPx() * v
            drawCircle(
                if (i % 3 == 0) Color.White else colour,
                radius = (2 + i % 3).dp.toPx(),
                center = Offset(center.x + cos(angle) * reach, center.y + sin(angle) * reach),
                alpha = 1f - v,
            )
        }
    }
}
