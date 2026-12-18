package com.quiver.app.calendar

import org.junit.Assert.assertEquals
import org.junit.Test

class QuickTaskTest {
    private val t = "# Plan\n- [ ] call mom tomorrow 6pm\n1. buy milk\nplain"
    @Test fun stripsMarkers() {
        assertEquals("call mom tomorrow 6pm", QuickTask.lineAt(t, t.indexOf("call") + 3))
        assertEquals("buy milk", QuickTask.lineAt(t, t.indexOf("milk")))
        assertEquals("Plan", QuickTask.lineAt(t, 0))
        assertEquals("plain", QuickTask.lineAt(t, t.length))
    }
}
