package com.quiver.app.move

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos

/** A point on the ground. */
data class LL(val lat: Double, val lon: Double)

/**
 * Which streets you've been down, and where the ones you haven't are. A "walked" test is the
 * same as [NewGround]'s: within a cell or so of an earlier track. Pure (unit-tested).
 */
object Streets {
    private const val PIECE_M = 25.0

    data class Piece(val a: LL, val b: LL, val metres: Double, val walked: Boolean)

    data class Coverage(val pieces: List<Piece>) {
        val totalM = pieces.sumOf { it.metres }
        val walkedM = pieces.sumOf { if (it.walked) it.metres else 0.0 }
        val percent: Double get() = if (totalM > 0) walkedM / totalM * 100 else 0.0
    }

    /** [ways] cut into short pieces, each marked walked or not. [inside] drops pieces outside the area measured. */
    fun coverage(ways: List<List<LL>>, visited: Set<Long>, inside: (LL) -> Boolean = { true }): Coverage {
        val out = ArrayList<Piece>()
        ways.forEach { way ->
            way.zipWithNext().forEach { (a, b) ->
                val d = dist(a, b)
                val n = maxOf(1, ceil(d / PIECE_M).toInt())
                for (k in 0 until n) {
                    val p = lerp(a, b, k.toDouble() / n)
                    val q = lerp(a, b, (k + 1.0) / n)
                    val mid = lerp(p, q, 0.5)
                    if (inside(mid)) out += Piece(p, q, d / n, NewGround.covered(mid.lat, mid.lon, visited))
                }
            }
        }
        return Coverage(out)
    }

    enum class Side { Left, Right }

    data class Turn(val side: Side, val junction: LL)

    /** The street network as a graph: each point and the points it's joined to. */
    class Graph(ways: List<List<LL>>) {
        val links = HashMap<LL, MutableSet<LL>>()

        init {
            ways.forEach { way ->
                way.zipWithNext().forEach { (a, b) ->
                    if (a != b) {
                        links.getOrPut(a) { HashSet() }.add(b)
                        links.getOrPut(b) { HashSet() }.add(a)
                    }
                }
            }
        }

        private val junctions = links.filterValues { it.size >= 3 }.keys.toList()

        /**
         * A junction coming up (10–45 m ahead) where turning left or right leads somewhere new while
         * carrying straight on doesn't. Null when there's nothing worth saying.
         */
        fun turn(at: LL, heading: Double, visited: Set<Long>): Turn? {
            val near = junctions.filter { dist(at, it) in 10.0..45.0 && abs(diff(bearing(at, it), heading)) < 40 }
                .minByOrNull { dist(at, it) } ?: return null
            var right: LL? = null
            var left: LL? = null
            var straightIsNew = false
            links.getValue(near).forEach { next ->
                val turn = diff(bearing(near, next), heading)
                val fresh = isNew(near, next, visited)
                if (abs(turn) <= 40) straightIsNew = straightIsNew || fresh
                else if (fresh && turn in 45.0..135.0) right = next
                else if (fresh && turn in -135.0..-45.0) left = next
            }
            if (straightIsNew) return null
            return if (right != null) Turn(Side.Right, near) else if (left != null) Turn(Side.Left, near) else null
        }

        /** Whether the street leaving [from] via [next] is mostly unwalked between 50 and 110 m out. */
        private fun isNew(from: LL, next: LL, visited: Set<Long>): Boolean {
            var prev = from
            var here = next
            var gone = 0.0
            var tested = 0
            var fresh = 0
            while (gone < 110) {
                val d = dist(prev, here)
                var s = 50.0 - gone // closer in, the street you're on already "covers" it (cells reach ~50 m)
                if (s < 0) s = (10 - gone % 10) % 10
                while (s <= d && gone + s <= 110) {
                    val p = lerp(prev, here, (s / d).coerceIn(0.0, 1.0))
                    tested++
                    if (!NewGround.covered(p.lat, p.lon, visited)) fresh++
                    s += 10
                }
                gone += d
                val onward = links[here].orEmpty().filter { it != prev }
                    .minByOrNull { abs(diff(bearing(here, it), bearing(prev, here))) } ?: break
                prev = here
                here = onward
            }
            return tested >= 3 && fresh >= tested * 0.8
        }
    }

    private val COMPASS = listOf("north", "north-east", "east", "south-east", "south", "south-west", "west", "north-west")

    /** The compass direction from [from] with the most unwalked street within a kilometre, as (index 0..7, metres). */
    fun freshDirection(coverage: Coverage, from: LL): Pair<Int, Double>? {
        val metres = DoubleArray(8)
        coverage.pieces.forEach { p ->
            if (!p.walked) {
                val d = dist(from, p.a)
                if (d in 100.0..1_000.0) metres[((bearing(from, p.a) + 360 + 22.5) % 360 / 45).toInt()] += p.metres
            }
        }
        val best = metres.indices.maxBy { metres[it] }
        return (best to metres[best]).takeIf { metres[best] >= 200 }
    }

    fun compass(index: Int) = COMPASS[index]

    fun dist(a: LL, b: LL) = TrackMath.distanceM(a.lat, a.lon, b.lat, b.lon)

    /** Degrees clockwise from north. */
    fun bearing(a: LL, b: LL): Double =
        atan2((b.lon - a.lon) * cos(a.lat * PI / 180), b.lat - a.lat) * 180 / PI

    /** [a] minus [b], in -180..180. */
    private fun diff(a: Double, b: Double) = ((a - b) % 360 + 540) % 360 - 180

    private fun lerp(a: LL, b: LL, f: Double) = LL(a.lat + (b.lat - a.lat) * f, a.lon + (b.lon - a.lon) * f)
}
