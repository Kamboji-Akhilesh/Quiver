package com.kamboji.quiver.move

import com.kamboji.quiver.move.data.MoveEntity

/**
 * Every personal record for an activity type, with its history: walking the
 * activities oldest first, each time one beats the best so far it becomes the
 * record, so the list shows when each record fell and what it beat. Pure
 * (unit-tested).
 */
object Records {

    enum class Metric(val higherIsBetter: Boolean) {
        /** Fastest effort over [Record.distanceM]; value is ms. */
        Effort(false),
        /** Whole-activity average pace, activities of 1 km or more; value is seconds per km. */
        BestPace(false),
        LongestDistance(true),
        LongestTime(true),
        MostClimb(true),
        MostCalories(true),
        MostSteps(true),
        /** Distance on ground no earlier activity covered; value is metres. */
        MostNewGround(true),
    }

    /** One record as it stood after [move]: its value and the activity it came from. */
    data class Entry(val value: Double, val move: MoveEntity)

    /** A record and its history, newest first: [history].first() is the current record. */
    data class Record(val metric: Metric, val distanceM: Int, val history: List<Entry>) {
        val current: Entry get() = history.first()
        val key: String get() = if (metric == Metric.Effort) "effort$distanceM" else metric.name
    }

    /**
     * All records for [type] from [moves] (any order; other types and auto-logged
     * activities are skipped). [newGroundM] gives each activity's new-ground
     * metres, when known.
     */
    fun all(type: MoveType, moves: List<MoveEntity>, newGroundM: Map<Long, Double> = emptyMap()): List<Record> {
        val list = moves.filter { it.moveType == type && !it.auto && it.endedAt != null }.sortedBy { it.startedAt }
        val out = mutableListOf<Record>()
        BestEfforts.distances(type).forEach { d ->
            progression(list, false) { m -> BestEfforts.decode(m.bests).firstOrNull { it.distanceM == d }?.ms?.toDouble() }
                .takeIf { it.isNotEmpty() }?.let { out += Record(Metric.Effort, d, it) }
        }
        fun add(metric: Metric, value: (MoveEntity) -> Double?) {
            progression(list, metric.higherIsBetter, value).takeIf { it.isNotEmpty() }?.let { out += Record(metric, 0, it) }
        }
        add(Metric.BestPace) { m -> if (m.distanceM >= 1_000 && m.movingMs > 0) m.movingMs / 1000.0 / (m.distanceM / 1000) else null }
        add(Metric.LongestDistance) { m -> m.distanceM.takeIf { it > 0 } }
        add(Metric.LongestTime) { m -> m.movingMs.toDouble().takeIf { it > 0 } }
        add(Metric.MostClimb) { m -> m.elevationGainM.takeIf { it >= 1 } }
        add(Metric.MostCalories) { m -> m.calories.toDouble().takeIf { it > 0 } }
        add(Metric.MostSteps) { m -> m.steps.toDouble().takeIf { it > 0 } }
        add(Metric.MostNewGround) { m -> newGroundM[m.id]?.takeIf { it >= 50 } }
        return out
    }

    /** The improving sequence of [value] over [chronological] activities, newest record first. */
    private fun progression(chronological: List<MoveEntity>, higherIsBetter: Boolean, value: (MoveEntity) -> Double?): List<Entry> {
        val out = mutableListOf<Entry>()
        chronological.forEach { m ->
            val v = value(m) ?: return@forEach
            val best = out.lastOrNull()?.value
            if (best == null || (if (higherIsBetter) v > best else v < best)) out += Entry(v, m)
        }
        return out.reversed()
    }
}
