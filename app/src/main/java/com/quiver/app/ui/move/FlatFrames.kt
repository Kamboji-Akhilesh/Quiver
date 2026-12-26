package com.quiver.app.ui.move

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import com.quiver.app.move.Fix
import com.quiver.app.move.PaceColours
import com.quiver.app.ui.move.terrain.Dem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.MapTileIndex
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * The 2D replay as video frames: the same street map as on screen (with or without place names),
 * drawn once, and the route filling in over it in its pace colours.
 */
class FlatFrames private constructor(
    private val map: Bitmap,
    private val x: FloatArray,
    private val y: FloatArray,
    private val colour: IntArray,
    private val accent: Int,
    private val indexAt: (Float) -> Float,
    private val label: (Float) -> String,
) {
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD); color = -1; textSize = 26f }

    /** The frame at [p], a fraction of the distance. */
    fun draw(p: Float, into: Bitmap) {
        val c = Canvas(into)
        c.drawBitmap(map, 0f, 0f, null)
        val f = indexAt(p)
        val i = f.toInt().coerceIn(0, x.lastIndex)
        val j = minOf(i + 1, x.lastIndex)
        val hx = x[i] + (x[j] - x[i]) * (f - i)
        val hy = y[i] + (y[j] - y[i]) * (f - i)
        line.strokeWidth = 8f
        line.color = 0x66808080
        val whole = Path().apply { moveTo(x[0], y[0]); for (k in 1 until x.size) lineTo(x[k], y[k]) }
        c.drawPath(whole, line)
        line.strokeWidth = 11f
        for (k in 1..i) {
            line.color = colour[k]
            c.drawLine(x[k - 1], y[k - 1], x[k], y[k], line)
        }
        line.color = colour[j]
        c.drawLine(x[i], y[i], hx, hy, line)
        fill.color = accent or 0xFF000000.toInt()
        c.drawCircle(hx, hy, 17f, fill)
        fill.color = -1
        c.drawCircle(hx, hy, 10f, fill)

        val l = label(p)
        fill.color = 0xD90F1012.toInt()
        c.drawRoundRect(RectF(20f, 100f, 60f + text.measureText(l), 156f), 18f, 18f, fill)
        c.drawText(l, 40f, 137f, text)
    }

    companion object {
        private const val W = 720
        private const val H = 1280
        /** Tiles are drawn twice their size, so street names stay readable on a phone. */
        private const val SCALE = 2

        /** Null if the map tiles can't be had. */
        suspend fun load(context: Context, track: List<Fix>, dark: Boolean, accent: Int, labels: Boolean, replay: ReplayState): FlatFrames? = withContext(Dispatchers.IO) {
            val source = if (labels) TileSourceFactory.MAPNIK else quietTiles(dark)
            val west = track.minOf { it.lon }; val east = track.maxOf { it.lon }
            val south = track.minOf { it.lat }; val north = track.maxOf { it.lat }
            // The closest zoom at which the route still fits, with room round it.
            var z = 16
            while (z > 3 && ((Dem.lonToTile(east, z) - Dem.lonToTile(west, z)) * 256 * SCALE > W * 0.8 ||
                    (Dem.latToTile(south, z) - Dem.latToTile(north, z)) * 256 * SCALE > H * 0.6)
            ) z--
            val size = 256.0 * SCALE
            val left = (Dem.lonToTile(west, z) + Dem.lonToTile(east, z)) / 2 * size - W / 2
            val top = (Dem.latToTile(north, z) + Dem.latToTile(south, z)) / 2 * size - H / 2
            val map = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
            val c = Canvas(map)
            val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply { if (labels && dark) colorFilter = DARK_TILES }
            for (ty in floor(top / size).toInt()..floor((top + H) / size).toInt()) {
                for (tx in floor(left / size).toInt()..floor((left + W) / size).toInt()) {
                    val tile = tile(context, source.name(), source.getTileURLString(MapTileIndex.getTileIndex(z, tx, ty)), "$z-$tx-$ty")
                        ?: return@withContext null
                    val px = (tx * size - left).roundToInt()
                    val py = (ty * size - top).roundToInt()
                    c.drawBitmap(tile, null, Rect(px, py, px + size.toInt(), py + size.toInt()), paint)
                }
            }
            // The map providers require the credit wherever their map appears.
            val credit = if (labels) "© OpenStreetMap contributors" else "Esri · © OpenStreetMap contributors"
            val small = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 20f; color = -1 }
            c.drawRect(W - small.measureText(credit) - 24f, H - 36f, W.toFloat(), H.toFloat(), Paint().apply { color = 0x99000000.toInt() })
            c.drawText(credit, W - small.measureText(credit) - 12f, H - 11f, small)

            val levels = PaceColours.levels(track)
            FlatFrames(
                map,
                FloatArray(track.size) { (Dem.lonToTile(track[it].lon, z) * size - left).toFloat() },
                FloatArray(track.size) { (Dem.latToTile(track[it].lat, z) * size - top).toFloat() },
                IntArray(track.size) { PaceColours.colour(levels.getOrElse(it) { 0.5 }) },
                accent, replay::indexAt,
            ) { p -> replay.label(replay.indexAt(p)) }
        }

        private fun tile(context: Context, source: String, url: String, name: String): Bitmap? = runCatching {
            val file = File(context.cacheDir, "videotiles/$source/$name")
            if (!file.exists()) {
                val c = URL(url).openConnection() as HttpURLConnection
                try {
                    c.connectTimeout = 8_000
                    c.readTimeout = 8_000
                    // OpenStreetMap's tile policy requires an identifying user agent.
                    c.setRequestProperty("User-Agent", context.packageName)
                    check(c.responseCode == 200)
                    file.parentFile?.mkdirs()
                    val bytes = c.inputStream.use { it.readBytes() }
                    file.writeBytes(bytes)
                } finally {
                    c.disconnect()
                }
            }
            BitmapFactory.decodeFile(file.path)
        }.getOrNull()
    }
}
