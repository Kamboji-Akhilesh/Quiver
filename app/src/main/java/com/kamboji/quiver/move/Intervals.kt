package com.kamboji.quiver.move

/**
 * Interval workouts: reps of work (a distance or a time) with timed rests in
 * between, spoken as they change. Time counts while recording isn't paused,
 * not moving time: during a rest you may stand still. Pure (unit-tested).
 */
object Intervals {

    /** [reps] × ([workM] metres or [workS] seconds), [restS] seconds between. */
    data class Plan(val reps: Int, val workM: Int? = null, val workS: Int? = null, val restS: Int) {
        init { require((workM == null) != (workS == null) && reps > 0 && restS >= 0) }

        /** "8|d400|90" / "5|t180|120", stored on the activity. */
        fun encode(): String = "$reps|${workM?.let { "d$it" } ?: "t$workS"}|$restS"
    }

    fun decode(s: String): Plan? = runCatching {
        val (reps, work, rest) = s.split('|')
        val n = work.drop(1).toInt()
        if (work[0] == 'd') Plan(reps.toInt(), workM = n, restS = rest.toInt()) else Plan(reps.toInt(), workS = n, restS = rest.toInt())
    }.getOrNull()

    val presets = listOf(
        Plan(8, workM = 400, restS = 90),
        Plan(6, workM = 800, restS = 120),
        Plan(4, workM = 1000, restS = 120),
        Plan(10, workS = 60, restS = 60),
        Plan(5, workS = 180, restS = 120),
    )

    /** One work rep as run: [ms] of active time over [metres]. */
    data class Lap(val ms: Long, val metres: Double)

    fun encodeLaps(laps: List<Lap>): String = laps.joinToString(";") { "${it.ms}:${"%.1f".format(java.util.Locale.ROOT, it.metres)}" }

    fun decodeLaps(s: String): List<Lap> = s.split(';').mapNotNull { p ->
        val (ms, m) = p.split(':').takeIf { it.size == 2 } ?: return@mapNotNull null
        Lap(ms.toLongOrNull() ?: return@mapNotNull null, m.toDoubleOrNull() ?: return@mapNotNull null)
    }

    sealed interface Cue {
        data class Work(val rep: Int, val reps: Int) : Cue
        /** Rep [rep] done in [lap]; rest [restS]. */
        data class Rest(val rep: Int, val lap: Lap, val restS: Int) : Cue
        data class Done(val laps: List<Lap>) : Cue
    }

    /** Where the workout is: rep [rep] of [reps], working or resting, and what's left of this part. */
    data class Status(val rep: Int, val reps: Int, val working: Boolean, val leftM: Double?, val leftMs: Long?, val done: Boolean)

    /** A workout in progress, fed the activity's distance and active time. */
    class Session(val plan: Plan) {
        private var rep = 1
        private var working = true
        private var started = false
        private var fromM = 0.0
        private var fromMs = 0L
        val laps = mutableListOf<Lap>()
        var done = false
            private set

        /** The cue due now, if the workout moved on (at most one step per call). */
        fun update(distanceM: Double, activeMs: Long): Cue? {
            if (done) return null
            if (!started) {
                started = true
                fromM = distanceM; fromMs = activeMs
                return Cue.Work(1, plan.reps)
            }
            val s = status(distanceM, activeMs)
            if ((s.leftM ?: 1.0) > 0 && (s.leftMs ?: 1L) > 0) return null
            val doneM = distanceM - fromM
            val doneMs = activeMs - fromMs
            fromM = distanceM; fromMs = activeMs
            if (working) {
                val lap = Lap(doneMs, doneM)
                laps += lap
                if (rep == plan.reps) { done = true; return Cue.Done(laps.toList()) }
                if (plan.restS == 0) { rep++; return Cue.Work(rep, plan.reps) }
                working = false
                return Cue.Rest(rep, lap, plan.restS)
            }
            working = true
            rep++
            return Cue.Work(rep, plan.reps)
        }

        fun status(distanceM: Double, activeMs: Long): Status {
            val leftMs = if (working) plan.workS?.let { it * 1000L - (activeMs - fromMs) } else plan.restS * 1000L - (activeMs - fromMs)
            val leftM = if (working) plan.workM?.let { it - (distanceM - fromM) } else null
            return Status(rep, plan.reps, working, leftM, leftMs, done)
        }
    }
}
