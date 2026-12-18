package com.quiver.app.calendar

import android.content.Context

/** Minutes it takes to get to an event: the reminder fires that much earlier, as "time to leave". Kept per entry id. */
object TravelBuffer {
    val OPTIONS = listOf(0, 10, 15, 30, 45, 60)

    /** Set by the editor just before it saves; the view model files it under the saved entry's id. */
    @Volatile var pending: Int? = null

    private fun prefs(c: Context) = c.getSharedPreferences("travel_buffer", Context.MODE_PRIVATE)
    fun get(c: Context, id: Long): Int = prefs(c).getInt("t$id", 0)
    fun set(c: Context, id: Long, minutes: Int) = prefs(c).edit().apply { if (minutes <= 0) remove("t$id") else putInt("t$id", minutes) }.apply()

    /** The next fire time given a buffer: shifts the normal alert earlier, never into the past. Pure. */
    fun shift(nextAfter: (Long) -> Long?, now: Long, bufferMin: Int): Long? {
        val ms = bufferMin * 60_000L
        return nextAfter(now + ms)?.minus(ms)
    }
}
