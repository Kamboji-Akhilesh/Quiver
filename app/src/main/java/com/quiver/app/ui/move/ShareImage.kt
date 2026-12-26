package com.quiver.app.ui.move

import com.quiver.app.move.Streets
import com.quiver.app.move.LL
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import com.quiver.app.R
import com.quiver.app.move.Fix
import com.quiver.app.move.MoveFormat
import com.quiver.app.move.MoveSummary
import com.quiver.app.move.MoveType
import com.quiver.app.move.data.MoveEntity
import com.quiver.app.ui.locale.tr
import java.io.File
import kotlin.math.cos

/**
 * Share pictures of an activity, drawn on the phone: the trail alone (no
 * roads) on a dark card sized for stories, optionally with the stats. Handed to other apps through the
 * system share sheet, so WhatsApp, Instagram stories and the rest all work.
 */
object ShareImage {
    private const val W = 1080
    private const val H = 1920

    /** The trail on a story-sized card. */
    fun trail(context: Context, move: MoveEntity, track: List<Fix>, accent: Int, stats: Boolean): Bitmap {
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawPaint(Paint().apply { shader = LinearGradient(0f, 0f, 0f, H.toFloat(), 0xFF16181C.toInt(), 0xFF0B0C0E.toInt(), Shader.TileMode.CLAMP) })
        // The trail fills the upper part, keeping its real shape.
        val box = if (stats) floatArrayOf(110f, 260f, W - 110f, 1250f) else floatArrayOf(110f, 360f, W - 110f, 1560f)
        val path = trailPath(track, box)
        if (path != null) {
            val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE; strokeWidth = 34f; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
                color = accent; alpha = 60
            }
            val line = Paint(glow).apply { strokeWidth = 16f; alpha = 255 }
            c.drawPath(path.first, glow)
            c.drawPath(path.first, line)
            val (sx, sy) = path.second
            val (ex, ey) = path.third
            c.drawCircle(sx, sy, 16f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
            c.drawCircle(ex, ey, 20f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent })
            c.drawCircle(ex, ey, 9f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
        }
        if (stats) drawStats(context, c, move, accent, shadow = false)
        drawMark(context, c, shadow = false)
        return bmp
    }

    private fun drawStats(context: Context, c: Canvas, move: MoveEntity, accent: Int, shadow: Boolean) {
        val display = font(context, R.font.space_grotesk_semibold)
        val mono = font(context, R.font.jetbrains_mono_bold)
        val body = font(context, R.font.inter_medium)
        val left = 110f
        text(c, MoveSummary.title(move.moveType, move.startedAt), left, 1390f, 52f, display, Color.WHITE, shadow)
        text(c, java.time.Instant.ofEpochMilli(move.startedAt).atZone(java.time.ZoneId.systemDefault())
            .format(java.time.format.DateTimeFormatter.ofPattern("EEE d MMM yyyy · h:mm a")), left, 1450f, 34f, body, if (shadow) Color.WHITE else 0xFFA3A6AD.toInt(), shadow)
        val cells = listOf(
            MoveFormat.km(move.distanceM) to tr(R.string.move_stat_distance),
            MoveFormat.duration(move.movingMs) to tr(R.string.move_moving_time),
            MoveFormat.rate(move.moveType, move.distanceM, move.movingMs) to
                if (move.moveType == MoveType.Ride) tr(R.string.move_avg_speed) else tr(R.string.move_avg_pace),
        )
        val colW = (W - 2 * left) / 3
        cells.forEachIndexed { i, (v, l) ->
            val x = left + i * colW
            text(c, v, x, 1580f, 50f, mono, Color.WHITE, shadow)
            text(c, l, x, 1630f, 30f, body, if (shadow) Color.WHITE else 0xFFA3A6AD.toInt(), shadow)
        }
        c.drawRoundRect(left, 1680f, left + 90f, 1688f, 4f, 4f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent })
    }

    private fun drawMark(context: Context, c: Canvas, shadow: Boolean) {
        text(c, "Quiver", W - 110f - 150f, 1800f, 40f, font(context, R.font.space_grotesk_semibold), if (shadow) Color.WHITE else 0x99FFFFFF.toInt(), shadow)
    }

    /** [shadow]: a soft dark halo, so a sticker's white text reads on a bright photo. */
    private fun text(c: Canvas, s: String, x: Float, y: Float, size: Float, face: Typeface?, color: Int, shadow: Boolean = false) {
        c.drawText(s, x, y, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size; typeface = face; this.color = color
            if (shadow) setShadowLayer(10f, 0f, 2f, 0x99000000.toInt())
        })
    }

    private fun font(context: Context, id: Int): Typeface? = runCatching { ResourcesCompat.getFont(context, id) }.getOrNull()

    /** The route scaled into [box] (l, t, r, b) at its real proportions, with its start and end points. */
    private fun trailPath(track: List<Fix>, box: FloatArray): Triple<Path, Pair<Float, Float>, Pair<Float, Float>>? {
        if (track.size < 2) return null
        val minLat = track.minOf { it.lat }; val maxLat = track.maxOf { it.lat }
        val minLon = track.minOf { it.lon }; val maxLon = track.maxOf { it.lon }
        val k = cos(Math.toRadians((minLat + maxLat) / 2))
        val spanX = ((maxLon - minLon) * k).coerceAtLeast(1e-9)
        val spanY = (maxLat - minLat).coerceAtLeast(1e-9)
        val w = box[2] - box[0]
        val h = box[3] - box[1]
        val scale = minOf(w / spanX, h / spanY)
        val ox = box[0] + (w - spanX * scale).toFloat() / 2
        val oy = box[1] + (h - spanY * scale).toFloat() / 2
        fun x(f: Fix) = (ox + (f.lon - minLon) * k * scale).toFloat()
        fun y(f: Fix) = (oy + (maxLat - f.lat) * scale).toFloat()
        val p = Path()
        track.forEachIndexed { i, f -> if (i == 0) p.moveTo(x(f), y(f)) else p.lineTo(x(f), y(f)) }
        return Triple(p, x(track.first()) to y(track.first()), x(track.last()) to y(track.last()))
    }

    /** Saves [bmp] for sharing and opens the share sheet. */
    /** The area's streets, the walked ones lit, with how much is done. No map tiles: only the lines. */
    fun explored(context: Context, coverage: Streets.Coverage, area: String, accent: Int): Bitmap {
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(0xFF0F1012.toInt())
        val p = coverage.pieces
        val minLat = p.minOf { it.a.lat }; val maxLat = p.maxOf { it.a.lat }
        val minLon = p.minOf { it.a.lon }; val maxLon = p.maxOf { it.a.lon }
        val k = cos(Math.toRadians(minLat))
        val scale = minOf((W - 160f) / ((maxLon - minLon) * k).coerceAtLeast(1e-6), 1200f / (maxLat - minLat).coerceAtLeast(1e-6))
        val left = (W - (maxLon - minLon) * k * scale) / 2
        fun x(q: LL) = (left + (q.lon - minLon) * k * scale).toFloat()
        fun y(q: LL) = (140 + (maxLat - q.lat) * scale).toFloat()
        val walked = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent; strokeWidth = 7f; strokeCap = Paint.Cap.ROUND }
        val rest = Paint(walked).apply { color = 0x40FFFFFF; strokeWidth = 3f }
        p.forEach { c.drawLine(x(it.a), y(it.a), x(it.b), y(it.b), if (it.walked) walked else rest) }
        val percent = "%.1f%%".format(coverage.percent)
        text(c, percent, 80f, 1540f, 150f, font(context, R.font.jetbrains_mono_bold), accent)
        text(c, tr(R.string.explore_share_line_x, area), 80f, 1620f, 44f, font(context, R.font.inter_medium), Color.WHITE)
        text(c, "© OpenStreetMap contributors", 80f, 1840f, 26f, font(context, R.font.inter_medium), 0x99FFFFFF.toInt())
        drawMark(context, c, shadow = false)
        return bmp
    }

    fun share(context: Context, bmp: Bitmap, name: String) {
        val dir = File(context.cacheDir, "share").apply { mkdirs() }
        val file = File(dir, "$name.png")
        file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        send(context, FileProvider.getUriForFile(context, "${context.packageName}.share", file), "image/png")
    }

    /** Opens the share sheet for [uri] (an image or the saved replay video). */
    fun send(context: Context, uri: Uri, mime: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, tr(R.string.move_share)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
