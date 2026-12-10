package com.quiver.app

import android.app.Application
import com.quiver.app.focus.FocusGate
import com.quiver.app.move.steps.Steps
import com.quiver.app.ui.locale.Strings
import com.quiver.app.ui.theme.ThemeSettings

/**
 * Runs before any activity, service, receiver or widget: makes string
 * resources ([com.quiver.app.ui.locale.tr]) available everywhere, including
 * notifications and widgets that render while no screen is open.
 */
class QuiverApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        Strings.attach(this)
        ThemeSettings.init(this)
        if (Edition.full) FocusGate.sync(this)
        Steps.start(this)
    }
}
