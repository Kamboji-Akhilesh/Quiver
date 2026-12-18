package com.quiver.app.screenshots

import com.quiver.app.screenshots.data.models.DelayUnit
import com.quiver.app.screenshots.data.models.DeleteDelay

/**
 * Picks a better auto-delete time from what the screenshot says: codes vanish fast (they're sensitive
 * and useless in minutes), receipts and tickets stay for two days, and images with no text go quickly.
 * Never touches a time the user shortened or lengthened by hand.
 */
object SmartTimer {
    private val OTP = Regex("\\b(otp|one[- ]time (password|code)|verification code|password|passcode|cvv|pin)\\b", RegexOption.IGNORE_CASE)
    private val KEEP = Regex("\\b(receipt|invoice|order (id|no|number|confirmed)|booking|pnr|ticket|boarding|transaction id|reference (no|number)|tracking|confirmation|e-?ticket|payment (successful|received))\\b", RegexOption.IGNORE_CASE)

    private fun minutes(d: DeleteDelay) = d.value * when (d.unit) { DelayUnit.MINUTES -> 1; DelayUnit.HOURS -> 60; DelayUnit.DAYS -> 1440 }

    /** The delay to use for a screenshot reading [text], given the user's default [base]; [base] itself if nothing applies. */
    fun pick(text: String, base: DeleteDelay): DeleteDelay {
        val short = DeleteDelay(5, DelayUnit.MINUTES)
        val long = DeleteDelay(2, DelayUnit.DAYS)
        return when {
            OTP.containsMatchIn(text) -> if (minutes(base) > minutes(short)) short else base
            KEEP.containsMatchIn(text) -> if (minutes(base) < minutes(long)) long else base
            text.trim().length < 12 -> if (minutes(base) > minutes(short)) short else base
            else -> base
        }
    }
}
