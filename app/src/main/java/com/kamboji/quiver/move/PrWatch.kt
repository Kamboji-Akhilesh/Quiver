package com.kamboji.quiver.move

/**
 * Nudges during a recording when a record is in reach, so there's time to find
 * a little more. Projects the current pace over each best-effort distance
 * (from the start of the activity) and compares it with the record. Each alert
 * fires once per recording. Pure (unit-tested).
 */
object PrWatch {

    sealed interface Alert {
        val key: String

        /** Projected to beat the [distanceM] record by [aheadMs]. */
        data class OnTrack(val distanceM: Int, val aheadMs: Long) : Alert { override val key = "on$distanceM" }

        /** Projected [behindMs] slower than the [distanceM] record: close enough to push for. */
        data class InReach(val distanceM: Int, val behindMs: Long) : Alert { override val key = "reach$distanceM" }

        /** [toGoM] metres from the longest ever for this type. */
        data class NearLongest(val toGoM: Double) : Alert { override val key = "nearLongest" }

        /** Past the longest ever. */
        data object NewLongest : Alert { override val key = "newLongest" }
    }

    /** Only speak up in the last quarter of a distance: earlier, the projection is guesswork. */
    private const val FROM_SHARE = 0.75

    /** "In reach" = at most this much slower than the record, as a share of it. */
    private const val REACH_SHARE = 0.05

    /**
     * Alerts due at [distanceM] after [movingMs], given [records] (distance → record ms)
     * and the [longestM] activity so far, leaving out the [said] keys.
     */
    fun check(distanceM: Double, movingMs: Long, records: Map<Int, Long>, longestM: Double?, said: Set<String>): List<Alert> {
        if (distanceM <= 0 || movingMs <= 0) return emptyList()
        val out = mutableListOf<Alert>()
        records.forEach { (d, prMs) ->
            if (distanceM < d * FROM_SHARE || distanceM >= d) return@forEach
            val projected = (movingMs * d / distanceM).toLong()
            val alert = when {
                projected < prMs -> Alert.OnTrack(d, prMs - projected)
                projected - prMs <= prMs * REACH_SHARE -> Alert.InReach(d, projected - prMs)
                else -> null
            }
            // Once on track, don't also say "in reach" for the same distance (and the other way round).
            if (alert != null && "on$d" !in said && "reach$d" !in said) out += alert
        }
        if (longestM != null && longestM >= 1_000) {
            when {
                distanceM > longestM -> Alert.NewLongest
                longestM - distanceM <= 300 -> Alert.NearLongest(longestM - distanceM)
                else -> null
            }?.takeIf { it.key !in said && !(it is Alert.NearLongest && Alert.NewLongest.key in said) }?.let { out += it }
        }
        return out
    }
}
