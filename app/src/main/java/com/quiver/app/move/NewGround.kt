package com.quiver.app.move

import kotlin.math.cos
import kotlin.math.floor

/**
 * "New ground": how much of an activity went where no earlier activity had
 * been. Routes are rasterised into ~25 m cells; a stretch counts as new when
 * neither its cell nor any neighbouring cell was visited before, so walking
 * the same road again (GPS wanders 5-20 m) isn't mistaken for exploring.
 * Pure (unit-tested).
 */
object NewGround {
    private const val CELL_M = 25.0
    private const val SAMPLE_M = 10.0
    private const val M_PER_DEG = 111_320.0

    /** Cells along [track], sampled every ~10 m so no cell between sparse fixes is skipped. */
    fun cells(track: List<Fix>): Set<Long> {
        val out = HashSet<Long>()
        samples(track) { lat, lon, _ -> out += cell(lat, lon) }
        return out
    }

    /** Metres of [track] outside [visited] (and its neighbours). */
    fun newMetres(track: List<Fix>, visited: Set<Long>): Double {
        var m = 0.0
        samples(track) { lat, lon, step -> if (!near(lat, lon, visited)) m += step }
        return m
    }

    /**
     * New ground for each of [activities] (id to its track), oldest first, each
     * measured against everything before it. The first ever activity is all new.
     */
    fun perActivity(activities: List<Pair<Long, List<Fix>>>): Map<Long, Double> {
        val visited = HashSet<Long>()
        val out = HashMap<Long, Double>()
        activities.forEach { (id, track) ->
            out[id] = newMetres(track, visited)
            visited += cells(track)
        }
        return out
    }

    /** Whether this spot is on ground already covered. */
    fun covered(lat: Double, lon: Double, visited: Set<Long>): Boolean = near(lat, lon, visited)

    private inline fun samples(track: List<Fix>, each: (lat: Double, lon: Double, stepM: Double) -> Unit) {
        for (i in 1 until track.size) {
            val a = track[i - 1]
            val b = track[i]
            val d = TrackMath.distanceM(a, b)
            if (d > 500) continue // a GPS jump, not ground covered
            val n = maxOf(1, (d / SAMPLE_M).toInt())
            for (k in 1..n) {
                val f = k.toDouble() / n
                each(a.lat + (b.lat - a.lat) * f, a.lon + (b.lon - a.lon) * f, d / n)
            }
        }
    }

    private fun near(lat: Double, lon: Double, visited: Set<Long>): Boolean {
        val (y, x) = index(lat, lon)
        for (dy in -1..1) for (dx in -1..1) if (key(y + dy, x + dx) in visited) return true
        return false
    }

    private fun cell(lat: Double, lon: Double): Long = index(lat, lon).let { (y, x) -> key(y, x) }

    // Longitude cells are sized at the latitude of a whole degree band, so the grid is the same for every activity in an area.
    private fun index(lat: Double, lon: Double): Pair<Long, Long> {
        val band = cos(Math.toRadians(floor(lat) + 0.5))
        return floor(lat * M_PER_DEG / CELL_M).toLong() to floor(lon * M_PER_DEG * band / CELL_M).toLong()
    }

    private fun key(y: Long, x: Long): Long = (y shl 32) xor (x and 0xFFFFFFFFL)
}

/** Says when a walk has turned off old ground onto new: true once, [AFTER_M] into the new stretch. */
class NewStretch {
    private var wasOld = false
    private var newM = 0.0
    private var cheeredAt = -GAP_MS

    fun step(isNew: Boolean, metres: Double, now: Long): Boolean {
        if (!isNew) {
            wasOld = true
            newM = 0.0
            return false
        }
        newM += metres
        if (!wasOld || newM < AFTER_M || now - cheeredAt < GAP_MS) return false
        wasOld = false
        cheeredAt = now
        return true
    }

    private companion object {
        const val AFTER_M = 40.0
        const val GAP_MS = 90_000L
    }
}
