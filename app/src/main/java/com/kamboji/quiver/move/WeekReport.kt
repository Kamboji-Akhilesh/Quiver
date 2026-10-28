package com.kamboji.quiver.move

import com.kamboji.quiver.move.data.MoveEntity
import java.time.Instant
import java.time.ZoneId

/**
 * The weekly report card: a week's totals next to the week before, the
 * records broken and the new ground covered. Pure (unit-tested).
 */
object WeekReport {

    data class Totals(val count: Int, val distanceM: Double, val movingMs: Long, val climbM: Double, val activeDays: Int)

    data class Report(
        val week: Totals,
        val previous: Totals,
        /** Records that beat an earlier one, set during the week (first-ever records don't count). */
        val records: Int,
        /** Metres of new ground, or null while it's still being worked out. */
        val newGroundM: Double?,
    )

    /**
     * The week starting [start] (and the one starting [previousStart]) from
     * [moves]; [newGroundM] is each activity's new ground when known.
     */
    fun of(moves: List<MoveEntity>, start: Long, previousStart: Long, end: Long, newGroundM: Map<Long, Double>?, zone: ZoneId = ZoneId.systemDefault()): Report {
        fun totals(from: Long, until: Long): Totals {
            val w = moves.filter { it.endedAt != null && it.startedAt in from until until }
            return Totals(
                w.size, w.sumOf { it.distanceM }, w.sumOf { it.movingMs }, w.sumOf { it.elevationGainM },
                w.map { Instant.ofEpochMilli(it.startedAt).atZone(zone).toLocalDate() }.distinct().size,
            )
        }
        val records = MoveType.entries.sumOf { type ->
            Records.all(type, moves, newGroundM.orEmpty()).sumOf { r ->
                r.history.dropLast(1).count { it.move.startedAt in start until end }
            }
        }
        val ground = newGroundM?.let { g -> moves.filter { it.startedAt in start until end }.sumOf { g[it.id] ?: 0.0 } }
        return Report(totals(start, end), totals(previousStart, start), records, ground)
    }

    /** Change from [before] to [now] as a whole percentage, or null when there's nothing to compare with. */
    fun change(now: Double, before: Double): Int? = if (before <= 0) null else Math.round((now - before) / before * 100).toInt()
}
