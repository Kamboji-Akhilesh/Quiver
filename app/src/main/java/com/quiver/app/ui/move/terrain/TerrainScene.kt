package com.quiver.app.ui.move.terrain

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.quiver.app.move.Fix
import com.quiver.app.move.PaceColours
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Elevation over a lat/lon box, from AWS's open "terrarium" tiles (no key). Tiles are cached in
 * the app cache, so a route replayed once works offline afterwards.
 */
class Dem private constructor(
    private val z: Int,
    private val tx0: Int,
    private val ty0: Int,
    private val w: Int,
    private val h: Int,
    private val m: FloatArray,
) {
    /** Metres above sea level at a point, bilinear, clamped to the loaded tiles. */
    fun at(lat: Double, lon: Double): Float {
        val px = (lonToTile(lon, z) - tx0) * 256 - 0.5
        val py = (latToTile(lat, z) - ty0) * 256 - 0.5
        val x = px.coerceIn(0.0, w - 1.001)
        val y = py.coerceIn(0.0, h - 1.001)
        val x0 = x.toInt()
        val y0 = y.toInt()
        val fx = (x - x0).toFloat()
        val fy = (y - y0).toFloat()
        val i = y0 * w + x0
        return (m[i] * (1 - fx) + m[i + 1] * fx) * (1 - fy) + (m[i + w] * (1 - fx) + m[i + w + 1] * fx) * fy
    }

    companion object {
        fun lonToTile(lon: Double, z: Int) = (lon + 180) / 360 * (1 shl z)
        fun latToTile(lat: Double, z: Int): Double {
            val r = Math.toRadians(lat)
            return (1 - ln(tan(r) + 1 / cos(r)) / PI) / 2 * (1 shl z)
        }

        /** Terrarium encoding: metres = R*256 + G + B/256 - 32768. */
        fun decode(argb: Int): Float =
            ((argb shr 16 and 0xFF) * 256 + (argb shr 8 and 0xFF) + (argb and 0xFF) / 256f) - 32768f

        /** Null if any tile can't be had (offline and not cached yet). */
        suspend fun load(ctx: Context, south: Double, north: Double, west: Double, east: Double): Dem? = withContext(Dispatchers.IO) {
            // Finest zoom (up to 13, ~19 m/px) that still needs at most 20 tiles.
            var z = 13
            var box: IntArray
            while (true) {
                box = intArrayOf(
                    lonToTile(west, z).toInt(), latToTile(north, z).toInt(),
                    lonToTile(east, z).toInt(), latToTile(south, z).toInt(),
                )
                if ((box[2] - box[0] + 1) * (box[3] - box[1] + 1) <= 20 || z <= 6) break
                z--
            }
            val tw = box[2] - box[0] + 1
            val th = box[3] - box[1] + 1
            val zoom = z
            val tiles = coroutineScope {
                (0 until tw * th).map { k ->
                    async { runCatching { tilePixels(ctx, zoom, box[0] + k % tw, box[1] + k / tw) }.getOrNull() }
                }.awaitAll()
            }
            if (tiles.any { it == null }) return@withContext null
            val w = tw * 256
            val m = FloatArray(w * th * 256)
            tiles.forEachIndexed { k, px ->
                val ox = k % tw * 256
                val oy = k / tw * 256
                for (y in 0 until 256) for (x in 0 until 256) m[(oy + y) * w + ox + x] = decode(px!![y * 256 + x])
            }
            Dem(zoom, box[0], box[1], w, th * 256, m)
        }

        private fun tilePixels(ctx: Context, z: Int, x: Int, y: Int): IntArray? {
            val f = File(ctx.cacheDir, "dem/$z/$x/$y.png")
            if (!f.exists()) {
                f.parentFile?.mkdirs()
                val part = File(f.path + ".part")
                val c = URL("https://s3.amazonaws.com/elevation-tiles-prod/terrarium/$z/$x/$y.png").openConnection() as HttpURLConnection
                c.connectTimeout = 8_000
                c.readTimeout = 8_000
                try {
                    if (c.responseCode != 200) return null
                    c.inputStream.use { i -> part.outputStream().use { i.copyTo(it) } }
                    part.renameTo(f)
                } finally {
                    c.disconnect()
                }
            }
            val bmp = BitmapFactory.decodeFile(f.path) ?: return null
            val px = IntArray(256 * 256)
            bmp.getPixels(px, 0, 256, 0, 0, 256, 256)
            bmp.recycle()
            return px
        }
    }
}

/**
 * Everything the 3D replay needs, in local metres (x east, y north, z up) around the route's
 * centre: a square height grid with room for the hills either side, a shaded-relief texture, and
 * the route lying on the terrain.
 */
class TerrainScene(
    /** Grid cells per side; the mesh has (n+1)² vertices, row j = south→north, column i = west→east. */
    val n: Int,
    /** Metres across the square. */
    val side: Float,
    val vz: FloatArray,
    /** Route points: metres, ground height, and distance along the route. */
    val rx: FloatArray,
    val ry: FloatArray,
    val rz: FloatArray,
    val rd: FloatArray,
    /** Climbed so far at each route point (metres, 3 m hysteresis like the stats). */
    val gain: FloatArray,
    /** Pace along the route, 0 slow … 1 fast (the same colours as the map's trail). */
    val rl: FloatArray,
    private val texSize: Int,
    private val shade: FloatArray,
    private val tint: FloatArray,
) {
    val total: Float get() = rd.last()
    val half: Float get() = side / 2

    /** Terrain height under a point (clamped to the square). */
    fun ground(x: Float, y: Float): Float {
        val cell = side / n
        val fx = ((x + half) / cell).coerceIn(0f, n - 0.001f)
        val fy = ((y + half) / cell).coerceIn(0f, n - 0.001f)
        val i = fx.toInt()
        val j = fy.toInt()
        val a = fx - i
        val b = fy - j
        val k = j * (n + 1) + i
        return (vz[k] * (1 - a) + vz[k + 1] * a) * (1 - b) + (vz[k + n + 1] * (1 - a) + vz[k + n + 2] * a) * b
    }

    private val textures = arrayOfNulls<Bitmap>(2)

    /** Hypsometric tint × hillshade, light or dark. Cached per theme. */
    @Synchronized
    fun texture(dark: Boolean): Bitmap = textures[if (dark) 1 else 0] ?: run {
        val stops = if (dark) DARK else LIGHT
        val px = IntArray(texSize * texSize)
        for (k in px.indices) {
            val t = (tint[k] * (stops.size - 1)).coerceIn(0f, stops.size - 1.001f)
            val a = stops[t.toInt()]
            val b = stops[t.toInt() + 1]
            val f = t - t.toInt()
            val s = 0.3f + 0.7f * shade[k]
            fun ch(sh: Int) = (((a shr sh and 0xFF) * (1 - f) + (b shr sh and 0xFF) * f) * s).toInt().coerceIn(0, 255)
            px[k] = (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
        }
        Bitmap.createBitmap(px, texSize, texSize, Bitmap.Config.ARGB_8888).also { textures[if (dark) 1 else 0] = it }
    }

    companion object {
        private const val N = 96
        private const val TEX = 512
        private val LIGHT = intArrayOf(0xB9CDB0.toInt(), 0xD9DDBF.toInt(), 0xE6D9B5.toInt(), 0xCDB79A.toInt(), 0xF2F0EC.toInt())
        private val DARK = intArrayOf(0x24414A, 0x3F6568, 0x8A9578, 0xC4BDA0, 0xF1F1EA)

        /** Null if the elevation tiles aren't available (offline, never fetched): callers fall back to the flat flyover. */
        /** Downloads (and so caches) the elevation tiles for [track], so 3D works later with no signal. */
        suspend fun prefetch(ctx: Context, track: List<Fix>) {
            if (track.size < 2) return
            val lat0 = (track.minOf { it.lat } + track.maxOf { it.lat }) / 2
            val lon0 = (track.minOf { it.lon } + track.maxOf { it.lon }) / 2
            val mx = 111_320.0 * cos(Math.toRadians(lat0))
            val span = max((track.maxOf { it.lon } - track.minOf { it.lon }) * mx, (track.maxOf { it.lat } - track.minOf { it.lat }) * 110_574.0).toFloat()
            if (span > 80_000f) return
            val side = span + 2 * max(span * 0.4f, 700f)
            val halfLat = side / 2 / 110_574.0 * 1.03
            val halfLon = side / 2 / mx * 1.03
            Dem.load(ctx, lat0 - halfLat, lat0 + halfLat, lon0 - halfLon, lon0 + halfLon)
        }

        suspend fun load(ctx: Context, track: List<Fix>): TerrainScene? {
            if (track.size < 2) return null
            val stride = max(1, track.size / 1200)
            val idx = track.indices.filter { it % stride == 0 || it == track.lastIndex }
            val pts = idx.map { track[it] }
            val levels = PaceColours.levels(track)
            val rl = FloatArray(pts.size) { levels.getOrElse(min(idx[it], levels.size - 1)) { 0.5 }.toFloat() }
            val lat0 = (pts.minOf { it.lat } + pts.maxOf { it.lat }) / 2
            val lon0 = (pts.minOf { it.lon } + pts.maxOf { it.lon }) / 2
            val mx = 111_320.0 * cos(Math.toRadians(lat0))
            val my = 110_574.0
            val xs = pts.map { ((it.lon - lon0) * mx).toFloat() }
            val ys = pts.map { ((it.lat - lat0) * my).toFloat() }
            val span = max(xs.max() - xs.min(), ys.max() - ys.min())
            // A stray GPS fix far away (or a cross-country trip) would make a meaningless scene: use the flat flyover.
            if (span > 80_000f) return null
            // Hills either side of the route: a third of its size, at least 700 m.
            val side = span + 2 * max(span * 0.4f, 700f)
            val halfLat = side / 2 / my * 1.03
            val halfLon = side / 2 / mx * 1.03
            val dem = Dem.load(ctx, lat0 - halfLat, lat0 + halfLat, lon0 - halfLon, lon0 + halfLon) ?: run { android.util.Log.w("Terrain", "elevation tiles unavailable"); return null }
            return withContext(Dispatchers.Default) { build(dem, side, lat0, lon0, mx, my, pts, xs, ys, rl) }
        }

        private fun build(dem: Dem, side: Float, lat0: Double, lon0: Double, mx: Double, my: Double, pts: List<Fix>, xs: List<Float>, ys: List<Float>, rl: FloatArray): TerrainScene {
            fun elev(x: Float, y: Float) = dem.at(lat0 + y / my, lon0 + x / mx)
            val half = side / 2
            val cell = side / N
            val vz = FloatArray((N + 1) * (N + 1))
            for (j in 0..N) for (i in 0..N) vz[j * (N + 1) + i] = elev(-half + i * cell, -half + j * cell)
            val lo = vz.min()
            val hi = vz.max()

            // Shaded relief: sun from the north-west, 45° up, slopes drawn a little steeper than real.
            val shade = FloatArray(TEX * TEX)
            val tint = FloatArray(TEX * TEX)
            val px = side / TEX
            for (v in 0 until TEX) for (u in 0 until TEX) {
                val x = -half + (u + 0.5f) * px
                val y = half - (v + 0.5f) * px
                val dzdx = (elev(x + px, y) - elev(x - px, y)) / (2 * px) * 2.5f
                val dzdy = (elev(x, y + px) - elev(x, y - px)) / (2 * px) * 2.5f
                val len = sqrt(dzdx * dzdx + dzdy * dzdy + 1f)
                val lambert = (-dzdx * -0.5f + -dzdy * 0.5f + 0.7071f) / len
                shade[v * TEX + u] = (lambert / 0.7071f).coerceIn(0f, 1.5f) / 1.5f
                tint[v * TEX + u] = ((elev(x, y) - lo) / max(hi - lo, 1f)).coerceIn(0f, 1f)
            }

            // The route sits on the terrain (GPS altitude is too noisy to match the mesh); smoothed over 5 points.
            val raw = FloatArray(pts.size) { elev(xs[it], ys[it]) }
            val rz = FloatArray(pts.size) { i -> (max(0, i - 2)..min(pts.lastIndex, i + 2)).map { raw[it] }.average().toFloat() }
            val rd = FloatArray(pts.size)
            for (i in 1 until pts.size) rd[i] = rd[i - 1] + Math.hypot((xs[i] - xs[i - 1]).toDouble(), (ys[i] - ys[i - 1]).toDouble()).toFloat()
            val gain = FloatArray(pts.size)
            var base = rz[0]
            for (i in 1 until pts.size) {
                gain[i] = gain[i - 1]
                if (rz[i] < base) base = rz[i] else if (rz[i] - base >= 3f) { gain[i] += rz[i] - base; base = rz[i] }
            }
            return TerrainScene(N, side, vz, xs.toFloatArray(), ys.toFloatArray(), rz, rd, gain, rl, TEX, shade, tint)
        }
    }
}
