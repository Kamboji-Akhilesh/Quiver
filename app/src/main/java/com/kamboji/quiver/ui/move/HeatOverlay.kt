package com.kamboji.quiver.ui.move

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Point
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.Projection
import org.osmdroid.views.overlay.Overlay
import java.nio.ByteBuffer

/**
 * A glowing density heatmap: every route is drawn soft and faint into one
 * layer where overlaps add up, then that density is coloured, deep red where
 * you've been once through orange and yellow to white-hot on the paths you
 * take most. Drawn at a third of screen resolution and scaled up, which is
 * both quick enough to redraw while panning and what makes the glow smooth.
 */
class HeatOverlay(private val routes: List<List<GeoPoint>>, private val density: Float) : Overlay() {

    private var densityMap: Bitmap? = null
    private var colour: Bitmap? = null
    private var bytes: ByteBuffer? = null
    private var pixels = IntArray(0)
    private val point = Point()
    private val path = Path()
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD)
        alpha = 46 // ~6 passes over the same path reach white-hot
        strokeWidth = 5f * density / SCALE
        maskFilter = BlurMaskFilter(4f * density / SCALE, BlurMaskFilter.Blur.NORMAL)
    }
    private val blit = Paint(Paint.FILTER_BITMAP_FLAG)
    private val dst = Rect()

    override fun draw(c: Canvas, pj: Projection) {
        val w = c.width / SCALE
        val h = c.height / SCALE
        if (w <= 0 || h <= 0 || routes.isEmpty()) return
        val a = densityMap?.takeIf { it.width == w && it.height == h } ?: Bitmap.createBitmap(w, h, Bitmap.Config.ALPHA_8).also { densityMap = it }
        val out = colour?.takeIf { it.width == w && it.height == h } ?: Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { colour = it }
        a.eraseColor(0)
        val layer = Canvas(a)
        routes.forEach { r ->
            path.rewind()
            r.forEachIndexed { i, g ->
                pj.toPixels(g, point)
                val x = point.x / SCALE.toFloat()
                val y = point.y / SCALE.toFloat()
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            layer.drawPath(path, stroke)
        }
        // Density → colour through the palette, one byte per pixel.
        val buf = bytes?.takeIf { it.capacity() == a.rowBytes * h } ?: ByteBuffer.allocate(a.rowBytes * h).also { bytes = it }
        buf.rewind()
        a.copyPixelsToBuffer(buf)
        if (pixels.size != w * h) pixels = IntArray(w * h)
        val raw = buf.array()
        for (y in 0 until h) {
            val row = y * a.rowBytes
            val o = y * w
            for (x in 0 until w) pixels[o + x] = PALETTE[raw[row + x].toInt() and 0xFF]
        }
        out.setPixels(pixels, 0, w, 0, 0, w, h)
        dst.set(0, 0, c.width, c.height)
        c.drawBitmap(out, null, dst, blit)
    }

    override fun onDetach(mapView: MapView?) {
        densityMap?.recycle(); colour?.recycle()
        densityMap = null; colour = null
    }

    companion object {
        private const val SCALE = 3

        /** Density 0…255 → colour: transparent, a deep red glow, orange, yellow, white-hot. */
        private val PALETTE = IntArray(256) { i -> ramp(i / 255.0) }

        private fun ramp(d: Double): Int {
            val stops = arrayOf(
                0.00 to 0x00B91C1C, 0.10 to 0x8CB91C1C.toInt(), 0.30 to 0xD9EA580C.toInt(),
                0.55 to 0xF2F59E0B.toInt(), 0.80 to 0xFFFDE047.toInt(), 1.00 to 0xFFFFFBEB.toInt(),
            )
            val k = stops.indexOfFirst { it.first >= d }.coerceAtLeast(1)
            val (d0, c0) = stops[k - 1]
            val (d1, c1) = stops[k]
            val f = ((d - d0) / (d1 - d0)).coerceIn(0.0, 1.0)
            fun ch(s: Int) = ((((c0 ushr s) and 0xFF) + (((c1 ushr s) and 0xFF) - ((c0 ushr s) and 0xFF)) * f).toInt() and 0xFF) shl s
            return ch(24) or ch(16) or ch(8) or ch(0)
        }
    }
}
