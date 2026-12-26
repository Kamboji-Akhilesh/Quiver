package com.quiver.app.ui.move.terrain

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import com.quiver.app.ui.move.ReplayState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.withContext

/**
 * The 3D flyover on screen: frames are drawn off the main thread at a modest resolution
 * (the phone does this live, one frame behind the replay clock at worst) and scaled to fit.
 */
@Composable
fun TerrainReplayView(scene: TerrainScene, replay: ReplayState, dark: Boolean, accent: Color, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier) {
        val w = 540
        val h = (w * constraints.maxHeight.toFloat() / constraints.maxWidth).toInt().coerceAtLeast(2)
        val renderer = remember(scene, dark, w, h) {
            TerrainRenderer(scene, dark, accent.toArgb(), w, h, hud = false) { f -> replay.label(replay.indexAt(f)) }
        }
        val buffers = remember(w, h) { Array(2) { Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888) } }
        var frame by remember { mutableStateOf<ImageBitmap?>(null) }
        LaunchedEffect(renderer) {
            var flip = 0
            // conflate: while a frame is drawing, only the newest position is kept.
            snapshotFlow { replay.progress }.filterNotNull().conflate().collect { p ->
                val into = buffers[flip]
                flip = 1 - flip
                withContext(Dispatchers.Default) { renderer.render(p, into) }
                frame = into.asImageBitmap()
            }
        }
        frame?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds) }
    }
}
