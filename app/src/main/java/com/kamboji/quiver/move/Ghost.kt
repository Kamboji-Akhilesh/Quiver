package com.kamboji.quiver.move

import com.kamboji.quiver.move.data.MoveEntity

/**
 * Racing a saved route against your best attempt on it: the "ghost". The best
 * attempt becomes a profile of distance against moving time, so at any point
 * of a new attempt we know where the ghost was at the same moving time and how
 * far ahead or behind you are. Pure (unit-tested).
 */
object Ghost {

    /** [metres] and [ms] (moving time) at each fix of [track], both rising. */
    class Profile(val track: List<Fix>, val metres: DoubleArray, val ms: LongArray) {
        val totalM: Double get() = metres.lastOrNull() ?: 0.0
    }

    /** A gap between fixes longer than this, while hardly moving, is a stop: its time isn't moving time. */
    private const val STOP_MS = 10_000L
    private const val STOP_MPS = 0.3

    /**
     * The profile of [track] (cleaned fixes), stretched so it ends at the
     * activity's official [totalM] and [movingMs].
     */
    fun profile(track: List<Fix>, totalM: Double, movingMs: Long): Profile? {
        if (track.size < 2 || totalM <= 0 || movingMs <= 0) return null
        val d = DoubleArray(track.size)
        val t = DoubleArray(track.size)
        for (i in 1 until track.size) {
            val step = TrackMath.distanceM(track[i - 1], track[i])
            val dt = (track[i].t - track[i - 1].t).coerceAtLeast(0)
            d[i] = d[i - 1] + step
            // ponytail: stops guessed from gaps; the recorder's own pause flags would be exact, add if ghosts drift.
            t[i] = t[i - 1] + if (dt > STOP_MS && step / (dt / 1000.0) < STOP_MPS) 0 else dt
        }
        if (d.last() <= 0 || t.last() <= 0) return null
        val kd = totalM / d.last()
        val kt = movingMs / t.last()
        return Profile(track, DoubleArray(d.size) { d[it] * kd }, LongArray(t.size) { (t[it] * kt).toLong() })
    }

    /** The ghost's moving time when it had covered [distanceM], or null past the end of the route. */
    fun msAt(p: Profile, distanceM: Double): Long? {
        if (distanceM > p.totalM) return null
        val i = p.metres.indexOfFirst { it >= distanceM }.coerceAtLeast(1)
        val f = frac(p.metres[i - 1], p.metres[i], distanceM)
        return (p.ms[i - 1] + (p.ms[i] - p.ms[i - 1]) * f).toLong()
    }

    /** How far ahead of the ghost you are (negative = behind), or null once past the end of the route. */
    fun gapMs(p: Profile, distanceM: Double, movingMs: Long): Long? = msAt(p, distanceM)?.let { it - movingMs }

    /** Where the ghost is after [movingMs]: (lat, lon); at the finish once it's done. */
    fun positionAt(p: Profile, movingMs: Long): Pair<Double, Double> {
        val i = p.ms.indexOfFirst { it >= movingMs }.let { if (it < 0) return p.track.last().let { f -> f.lat to f.lon } else it.coerceAtLeast(1) }
        val f = frac(p.ms[i - 1].toDouble(), p.ms[i].toDouble(), movingMs.toDouble())
        val a = p.track[i - 1]
        val b = p.track[i]
        return (a.lat + (b.lat - a.lat) * f) to (a.lon + (b.lon - a.lon) * f)
    }

    private fun frac(a: Double, b: Double, x: Double) = if (b > a) ((x - a) / (b - a)).coerceIn(0.0, 1.0) else 0.0
}

/**
 * Saved routes and which activities count as attempts at one: the same kind
 * of activity, about as long, starting near the route's start and following
 * it most of the way. Pure (unit-tested).
 */
object Routes {
    private const val NEAR_M = 60.0
    private const val FOLLOW_SHARE = 0.85
    private const val LENGTH_SLACK = 0.15
    /** At the finish, this much of the route must be behind you (sparse GPS undercounts by up to ~20%). */
    private const val FINISH_SHARE = 0.75

    /** Does [move] follow the route [path] (lat, lon thumbnail points) of [distanceM]? */
    fun matches(path: List<Pair<Double, Double>>, distanceM: Double, type: MoveType, move: MoveEntity): Boolean {
        if (move.auto || move.moveType != type || path.size < 2) return false
        if (kotlin.math.abs(move.distanceM - distanceM) > distanceM * LENGTH_SLACK) return false
        val other = MoveSummary.parsePreview(move.preview)
        if (other.size < 2 || metres(path.first(), other.first()) > NEAR_M * 2) return false
        val near = path.count { p -> distanceToLine(p, other) <= NEAR_M }
        return near >= path.size * FOLLOW_SHARE
    }

    /**
     * Has a race on the route ([path], [distanceM]) reached its end? Past the full
     * distance, or at the finish having covered most of it: GPS cuts corners.
     */
    fun finished(path: List<Pair<Double, Double>>, distanceM: Double, coveredM: Double, at: Fix?): Boolean {
        if (coveredM >= distanceM) return true
        val end = path.lastOrNull() ?: return false
        return at != null && coveredM >= distanceM * FINISH_SHARE && metres(end, at.lat to at.lon) <= NEAR_M / 2
    }

    /** Attempts at a route, fastest first. */
    fun attempts(path: List<Pair<Double, Double>>, distanceM: Double, type: MoveType, moves: List<MoveEntity>): List<MoveEntity> =
        moves.filter { it.endedAt != null && matches(path, distanceM, type, it) }.sortedBy { timeOn(distanceM, it) }

    /**
     * [move]'s time over a route of [distanceM]: as raced, or for an activity that
     * only happened to follow it, its moving time cut to the route's share of it.
     */
    // ponytail: the cut assumes even pace beyond the route's end; the ±15% length match bounds the error.
    fun timeOn(distanceM: Double, move: MoveEntity): Long =
        move.routeMs.takeIf { it > 0 } ?: (move.movingMs * minOf(1.0, distanceM / move.distanceM.coerceAtLeast(1.0))).toLong()

    private fun metres(a: Pair<Double, Double>, b: Pair<Double, Double>) = TrackMath.distanceM(a.first, a.second, b.first, b.second)

    /** Shortest distance from [p] to the polyline [line], in metres (flat-earth over these short spans). */
    private fun distanceToLine(p: Pair<Double, Double>, line: List<Pair<Double, Double>>): Double {
        val k = kotlin.math.cos(Math.toRadians(p.first)) * 111_320.0
        fun xy(q: Pair<Double, Double>) = (q.second - p.second) * k to (q.first - p.first) * 111_320.0
        var best = Double.MAX_VALUE
        for (i in 1 until line.size) {
            val (ax, ay) = xy(line[i - 1])
            val (bx, by) = xy(line[i])
            val dx = bx - ax
            val dy = by - ay
            val len = dx * dx + dy * dy
            val f = if (len > 0) ((-ax * dx - ay * dy) / len).coerceIn(0.0, 1.0) else 0.0
            val x = ax + dx * f
            val y = ay + dy * f
            best = minOf(best, kotlin.math.sqrt(x * x + y * y))
        }
        return best
    }
}
