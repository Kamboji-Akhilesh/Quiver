package com.kamboji.quiver

import com.kamboji.quiver.ui.theme.AppKey

/**
 * Which edition this build is (Gradle flavor): "full" has every mini-app; "play"
 * (for Google Play) leaves out Expenses, Focus and Screenshots, whose bank-SMS,
 * accessibility-service and all-files permissions Play restricts. The code is
 * shared; the play manifest just doesn't declare their permissions or services,
 * and these checks keep them out of the UI and away from start-up.
 */
object Edition {
    val full: Boolean = BuildConfig.FLAVOR == "full"

    private val fullOnly = setOf(AppKey.Expenses, AppKey.Focus, AppKey.Screenshots)

    fun has(app: AppKey): Boolean = full || app !in fullOnly
}
