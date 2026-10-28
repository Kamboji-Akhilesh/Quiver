package com.kamboji.quiver.move

/** Colours a route slow → fast for a Strava-style pace map, and its pace chart. Pure (unit-tested). */
object PaceColours {
    /**
     * A smooth 0 (slowest) … 1 (fastest) per segment, for a trail whose colour
     * flows with pace instead of stepping between bands: speeds averaged over
     * ±[window] segments, then placed between the 10th and 90th percentile.
     */
    fun levels(track: List<Fix>, window: Int = 4): DoubleArray {
        if (track.size < 2) return DoubleArray(0)
        val raw = DoubleArray(track.size - 1) { i ->
            val dt = (track[i + 1].t - track[i].t) / 1000.0
            if (dt > 0) TrackMath.distanceM(track[i], track[i + 1]) / dt else 0.0
        }
        val smooth = DoubleArray(raw.size) { i ->
            val from = maxOf(0, i - window)
            val to = minOf(raw.lastIndex, i + window)
            (from..to).sumOf { raw[it] } / (to - from + 1)
        }
        val sorted = smooth.sorted()
        val lo = sorted[(sorted.size * 0.1).toInt()]
        val hi = sorted[(sorted.size * 0.9).toInt().coerceAtMost(sorted.lastIndex)]
        return DoubleArray(smooth.size) { i -> if (hi <= lo) 0.5 else ((smooth[i] - lo) / (hi - lo)).coerceIn(0.0, 1.0) }
    }

    /** Slow → fast: soft yellow, orange, deep red. Opaque, so joins never show as darker dots. */
    val SLOW = 0xFFFDE047.toInt()
    val MID = 0xFFF97316.toInt()
    val FAST = 0xFFDC2626.toInt()

    /** The trail colour at [level] (0 slow … 1 fast), blended through [MID]. */
    fun colour(level: Double): Int {
        val l = level.coerceIn(0.0, 1.0)
        return if (l < 0.5) mix(SLOW, MID, l * 2) else mix(MID, FAST, (l - 0.5) * 2)
    }

    private fun mix(a: Int, b: Int, f: Double): Int {
        fun ch(shift: Int) = (((a shr shift) and 0xFF) + (((b shr shift) and 0xFF) - ((a shr shift) and 0xFF)) * f).toInt() and 0xFF
        return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    /**
     * Speed along the route for a pace chart: (distance from start, m/s) at
     * each fix, averaged over the trailing [windowM] so GPS jitter doesn't
     * spike it. Gaps over a minute (a pause) don't count as time.
     */
    fun profile(track: List<Fix>, windowM: Double): List<Pair<Double, Double>> {
        if (track.size < 2) return emptyList()
        val d = DoubleArray(track.size)
        val moving = DoubleArray(track.size)
        for (i in 1 until track.size) {
            d[i] = d[i - 1] + TrackMath.distanceM(track[i - 1], track[i])
            val dt = (track[i].t - track[i - 1].t) / 1000.0
            moving[i] = moving[i - 1] + if (dt in 0.0..60.0) dt else 0.0
        }
        val out = mutableListOf<Pair<Double, Double>>()
        var j = 0
        for (i in 1 until track.size) {
            while (j < i - 1 && d[i] - d[j + 1] >= windowM) j++
            val dd = d[i] - d[j]
            val dt = moving[i] - moving[j]
            if (dd >= windowM / 2 && dt > 0) out += d[i] to dd / dt
        }
        return out
    }
}
