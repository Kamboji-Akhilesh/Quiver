package com.quiver.app.screenshots

import com.quiver.app.screenshots.data.models.DelayUnit
import com.quiver.app.screenshots.data.models.DeleteDelay
import org.junit.Assert.assertEquals
import org.junit.Test

class SmartTimerTest {
    private val base = DeleteDelay(30, DelayUnit.MINUTES)
    @Test fun receiptsStayLonger() = assertEquals(DeleteDelay(2, DelayUnit.DAYS), SmartTimer.pick("Payment successful. Order ID 1234", base))
    @Test fun codesGoFast() = assertEquals(DeleteDelay(5, DelayUnit.MINUTES), SmartTimer.pick("Your OTP is 482913", base))
    @Test fun noTextGoesFast() = assertEquals(DeleteDelay(5, DelayUnit.MINUTES), SmartTimer.pick("", base))
    @Test fun otherwiseBase() = assertEquals(base, SmartTimer.pick("see you at the cafe tomorrow evening", base))
    @Test fun neverShortensBelowAShorterBase() = assertEquals(DeleteDelay(2, DelayUnit.MINUTES), SmartTimer.pick("OTP 1234", DeleteDelay(2, DelayUnit.MINUTES)))
}
