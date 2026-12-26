package com.quiver.app.ui.move.terrain

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import com.quiver.app.move.PaceColours
import java.util.Arrays
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Draws a flyover of [scene] as a plain bitmap, so the same frames go to the screen and, one
 * after another, to the video encoder — saving a video never has to play it first.
 * A chase camera follows the head along the route over a lit, exaggerated terrain mesh.
 * Not thread-safe: one renderer per thread. Known limit: the route is painted over the
 * terrain, so a stretch hidden behind a ridge still shows through.
 */
class TerrainRenderer(
    private val s: TerrainScene,
    dark: Boolean,
    private val accent: Int,
    private val w: Int,
    private val h: Int,
    /** Straight down on the whole route (a shaded-relief map) instead of the chase camera. */
    private val topDown: Boolean = false,
    /** The readout and elevation profile drawn into the picture: for videos; on screen the replay dock does it. */
    private val hud: Boolean = true,
    /** "1.20 km · 6:40" for a fraction of the route (from the replay, so it matches the map). */
    private val label: (Float) -> String,
) {
    private val n1 = s.n + 1
    private val tex = s.texture(dark)
    private val texPaint = Paint(Paint.FILTER_BITMAP_FLAG).apply { shader = BitmapShader(tex, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }
    private val sky = Paint().apply {
        shader = if (dark) LinearGradient(0f, 0f, 0f, h * 0.6f, 0xFF080B10.toInt(), 0xFF1B2630.toInt(), Shader.TileMode.CLAMP)
        else LinearGradient(0f, 0f, 0f, h * 0.6f, 0xFFB9D6EC.toInt(), 0xFFEEF3F6.toInt(), Shader.TileMode.CLAMP)
    }
    private val dp = w / 360f
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD); color = 0xFFFFFFFF.toInt() }

    // Per-vertex data that never changes (texture position) and per-frame scratch space.
    private val tu = FloatArray(n1 * n1) { (it % n1).toFloat() / s.n * tex.width }
    private val tv = FloatArray(n1 * n1) { (1f - (it / n1).toFloat() / s.n) * tex.height }
    private val wx = FloatArray(n1 * n1) { s.axis[it % n1] }
    private val wy = FloatArray(n1 * n1) { s.axis[it / n1] }
    private val wz = FloatArray(n1 * n1) { s.vz[it] * EXAGGERATION }
    private val sx = FloatArray(n1 * n1)
    private val sy = FloatArray(n1 * n1)
    private val dep = FloatArray(n1 * n1)
    private val keys = LongArray(s.n * s.n)
    private val verts = FloatArray(s.n * s.n * 12)
    private val texs = FloatArray(s.n * s.n * 12)
    private val colors = IntArray(s.n * s.n * 6)
    private val corners = IntArray(6)

    private val segs = FloatArray(s.rx.size * 4)
    private val segCol = IntArray(s.rx.size)

    private var fx = 0f
    private var fy = 1f

    /** Where on the route, [d] metres along, as x, y, ground z. */
    private fun at(d: Float, out: FloatArray) {
        val dd = d.coerceIn(0f, s.total)
        val i = Arrays.binarySearch(s.rd, dd).let { if (it >= 0) it else -it - 2 }.coerceIn(0, s.rd.size - 2)
        val span = s.rd[i + 1] - s.rd[i]
        val f = if (span > 0) (dd - s.rd[i]) / span else 0f
        out[0] = s.rx[i] + (s.rx[i + 1] - s.rx[i]) * f
        out[1] = s.ry[i] + (s.ry[i + 1] - s.ry[i]) * f
        out[2] = s.rz[i] + (s.rz[i + 1] - s.rz[i]) * f
        out[3] = s.gain[i] + (s.gain[i + 1] - s.gain[i]) * f
    }

    fun render(p: Float, into: Bitmap) {
        val c = Canvas(into)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), sky)
        val d = p * s.total
        val head = FloatArray(4)
        at(d, head)

        // Heading: the way the route runs over the next and last few hundred metres.
        val reach = max(200f, s.total * 0.03f)
        val a = FloatArray(4)
        val b = FloatArray(4)
        at(d - reach, a)
        at(d + reach, b)
        val dx = b[0] - a[0]
        val dy = b[1] - a[1]
        val len = sqrt(dx * dx + dy * dy)
        if (len > 1f) { fx = dx / len; fy = dy / len }

        // Chase camera behind and above, looking a little ahead of the head; never inside a hill.
        val base = chaseBase(s.total)
        val back = base * 1.35f
        val look = base * 1.0f
        val cx: Float; val cy: Float; val cz: Float
        var vx: Float; var vy: Float; var vz: Float
        val rx: Float; val ry: Float; val ux: Float; val uy: Float; val uz: Float
        val focal = h * 0.87f
        if (topDown) {
            val x0 = s.rx.min(); val x1 = s.rx.max(); val y0 = s.ry.min(); val y1 = s.ry.max()
            cx = (x0 + x1) / 2; cy = (y0 + y1) / 2
            val depth = max(max((x1 - x0) * 1.25f * focal / w, (y1 - y0) * 1.25f * focal / h), 400f)
            cz = depth + s.rz.max() * EXAGGERATION + 400f
            vx = 0f; vy = 0f; vz = -1f
            rx = 1f; ry = 0f; ux = 0f; uy = 1f; uz = 0f
        } else {
            cx = head[0] - fx * back
            cy = head[1] - fy * back
            cz = max(head[2] * EXAGGERATION + base * 0.45f, s.ground(cx, cy) * EXAGGERATION + 60f)
            val tx = head[0] + fx * look
            val ty = head[1] + fy * look
            val tz = head[2] * EXAGGERATION
            vx = tx - cx; vy = ty - cy; vz = tz - cz
            val vl = sqrt(vx * vx + vy * vy + vz * vz)
            vx /= vl; vy /= vl; vz /= vl
            val rl = sqrt(vx * vx + vy * vy)
            rx = vy / rl; ry = -vx / rl
            ux = ry * vz; uy = -rx * vz; uz = rx * vy - ry * vx
        }
        val near = 15f
        val far = if (topDown) Float.MAX_VALUE else base * VIEW

        val ox = w / 2f
        val oy = h * 0.5f
        for (k in 0 until n1 * n1) {
            val ex = wx[k] - cx; val ey = wy[k] - cy; val ez = wz[k] - cz
            val zc = ex * vx + ey * vy + ez * vz
            dep[k] = zc
            if (zc >= near) {
                sx[k] = ox + (ex * rx + ey * ry) / zc * focal
                sy[k] = oy - (ex * ux + ey * uy + ez * uz) / zc * focal
            }
        }

        // Far cells first, so nearer hills cover them.
        var m = 0
        val pad = 40f
        for (j in 0 until s.n) for (i in 0 until s.n) {
            val k0 = j * n1 + i
            val k1 = k0 + 1
            val k2 = k0 + n1
            val k3 = k2 + 1
            if (dep[k0] < near || dep[k1] < near || dep[k2] < near || dep[k3] < near) continue
            val avg = (dep[k0] + dep[k1] + dep[k2] + dep[k3]) / 4f
            if (avg > far) continue
            val x0 = min(min(sx[k0], sx[k1]), min(sx[k2], sx[k3]))
            val x1 = max(max(sx[k0], sx[k1]), max(sx[k2], sx[k3]))
            val y0 = min(min(sy[k0], sy[k1]), min(sy[k2], sy[k3]))
            val y1 = max(max(sy[k0], sy[k1]), max(sy[k2], sy[k3]))
            if (x1 < -pad || x0 > w + pad || y1 < -pad || y0 > h + pad) continue
            keys[m++] = (java.lang.Float.floatToRawIntBits(avg).toLong() shl 32) or (j * s.n + i).toLong()
        }
        Arrays.sort(keys, 0, m)
        var o = 0
        var co = 0
        for (q in m - 1 downTo 0) {
            val id = (keys[q] and 0xFFFFFFFFL).toInt()
            val j = id / s.n
            val i = id % s.n
            val k0 = j * n1 + i
            val k1 = k0 + 1
            val k2 = k0 + n1
            val k3 = k2 + 1
            val avg = java.lang.Float.intBitsToFloat((keys[q] shr 32).toInt())
            // Fade into the sky with distance.
            val t = ((avg - far * 0.45f) / (far * 0.55f)).coerceIn(0f, 1f)
            val col = (((1f - t * t * (3 - 2 * t)) * 255).toInt() shl 24) or 0xFFFFFF
            corners[0] = k0; corners[1] = k1; corners[2] = k2; corners[3] = k1; corners[4] = k3; corners[5] = k2
            for (kk in corners) {
                verts[o] = sx[kk]; verts[o + 1] = sy[kk]
                texs[o] = tu[kk]; texs[o + 1] = tv[kk]
                o += 2
                colors[co++] = col
            }
        }
        if (m > 0) c.drawVertices(Canvas.VertexMode.TRIANGLES, o, verts, 0, texs, 0, colors, 0, null, 0, 0, texPaint)

        drawRoute(c, d, head, cx, cy, cz, vx, vy, vz, rx, ry, ux, uy, uz, focal, near, ox, oy)
        if (hud) drawHud(c, p, head)
    }

    private fun drawRoute(
        c: Canvas, d: Float, head: FloatArray, cx: Float, cy: Float, cz: Float,
        vx: Float, vy: Float, vz: Float, rx: Float, ry: Float, ux: Float, uy: Float, uz: Float,
        focal: Float, near: Float, ox: Float, oy: Float,
    ) {
        val width = 3.2f * dp
        val ahead = Path()
        val done = Path()
        var prevOk = false
        var drewHead = false
        var ns = 0
        var lx = 0f
        var ly = 0f
        val pt = FloatArray(2)
        fun project(x: Float, y: Float, z: Float): Boolean {
            val ex = x - cx; val ey = y - cy; val ez = z * EXAGGERATION + 4f - cz
            val zc = ex * vx + ey * vy + ez * vz
            if (zc < near) return false
            pt[0] = ox + (ex * rx + ey * ry) / zc * focal
            pt[1] = oy - (ex * ux + ey * uy + ez * uz) / zc * focal
            return true
        }
        for (i in s.rx.indices) {
            val isDone = s.rd[i] <= d
            if (!isDone && !drewHead) {
                drewHead = true
                if (project(head[0], head[1], head[2])) { if (prevOk) done.lineTo(pt[0], pt[1]) else done.moveTo(pt[0], pt[1]); ahead.moveTo(pt[0], pt[1]) }
                prevOk = false
            }
            val ok = project(s.rx[i], s.ry[i], s.rz[i])
            val path = if (isDone) done else ahead
            if (ok) {
                if (prevOk) {
                    path.lineTo(pt[0], pt[1])
                    if (isDone) { segs[ns * 4] = lx; segs[ns * 4 + 1] = ly; segs[ns * 4 + 2] = pt[0]; segs[ns * 4 + 3] = pt[1]; segCol[ns++] = PaceColours.colour(s.rl[i].toDouble()) }
                } else path.moveTo(pt[0], pt[1])
                lx = pt[0]; ly = pt[1]
            }
            prevOk = ok
        }
        line.strokeWidth = width
        line.color = 0x66FFFFFF
        c.drawPath(ahead, line)
        line.strokeWidth = width * 3.2f
        line.color = (accent and 0xFFFFFF) or 0x55000000
        c.drawPath(done, line)
        // The trail where you've been, in pace colours: yellow slow, red fast.
        line.strokeWidth = width * 1.5f
        for (k in 0 until ns) {
            line.color = segCol[k]
            c.drawLine(segs[k * 4], segs[k * 4 + 1], segs[k * 4 + 2], segs[k * 4 + 3], line)
        }
        if (project(head[0], head[1], head[2])) {
            fill.color = accent or 0xFF000000.toInt()
            c.drawCircle(pt[0], pt[1], width * 3.4f, fill)
            fill.color = 0xFFFFFFFF.toInt()
            c.drawCircle(pt[0], pt[1], width * 2.2f, fill)
        }
    }

    /** Distance · time and height at the head, and the elevation profile with the head on it. */
    private fun drawHud(c: Canvas, p: Float, head: FloatArray) {
        text.textSize = 13f * dp
        val l1 = label(p)
        val l2 = "${head[2].roundToInt()} m   \u25B2 ${head[3].roundToInt()} m"
        val tw = max(text.measureText(l1), text.measureText(l2))
        val r = RectF(10f * dp, 52f * dp, 10f * dp + tw + 20f * dp, 52f * dp + 46f * dp)
        fill.color = 0xD90F1012.toInt()
        c.drawRoundRect(r, 10f * dp, 10f * dp, fill)
        c.drawText(l1, r.left + 10f * dp, r.top + 19f * dp, text)
        text.alpha = 190
        c.drawText(l2, r.left + 10f * dp, r.top + 37f * dp, text)
        text.alpha = 255

        val lo = s.rz.min()
        val hi = max(s.rz.max(), lo + 20f)
        val left = 16f * dp
        val right = w - 16f * dp
        val bottom = h - 34f * dp
        val top = bottom - 56f * dp
        val prof = Path()
        val progress = Path()
        val px = { dist: Float -> left + (right - left) * dist / s.total }
        val py = { z: Float -> bottom - (bottom - top) * (z - lo) / (hi - lo) }
        prof.moveTo(left, bottom)
        progress.moveTo(left, bottom)
        val d = p * s.total
        for (i in s.rz.indices) {
            prof.lineTo(px(s.rd[i]), py(s.rz[i]))
            if (s.rd[i] <= d) progress.lineTo(px(s.rd[i]), py(s.rz[i]))
        }
        prof.lineTo(right, bottom); prof.close()
        progress.lineTo(px(d), py(head[2])); progress.lineTo(px(d), bottom); progress.close()
        fill.color = 0x55FFFFFF
        c.drawPath(prof, fill)
        fill.color = (accent and 0xFFFFFF) or 0xBB000000.toInt()
        c.drawPath(progress, fill)
        fill.color = 0xFFFFFFFF.toInt()
        c.drawCircle(px(d), py(head[2]), 4f * dp, fill)
    }

    companion object {
        /** Hills drawn 1.5× taller than life, or a trek's climbs read as flat. */
        const val EXAGGERATION = 1.5f
    }
}
