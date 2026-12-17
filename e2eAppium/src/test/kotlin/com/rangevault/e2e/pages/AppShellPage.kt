package com.rangevault.e2e.pages

import com.rangevault.e2e.config.TargetPlatform
import io.appium.java_client.AppiumDriver

class AppShellPage(
    driver: AppiumDriver,
    platform: TargetPlatform
) : BasePage(driver, platform) {

    fun openDashboard() = tapTag(E2eTags.NAV_DASHBOARD)
    fun openAnalytics() = tapTag(E2eTags.NAV_ANALYTICS)
    fun openRanges() = tapTag(E2eTags.NAV_RANGES)
    fun openFirearms() = tapTag(E2eTags.NAV_FIREARMS)
    fun openDataSettings() = tapTag(E2eTags.NAV_DATA)

    fun openNewSessionLogger() = tapTag(E2eTags.FAB_LOG_SESSION)
    fun openDryFireTimerFromDashboard() {
        scrollToTag(E2eTags.DASH_DRY_FIRE_TIMER_BTN).click()
    }

    fun signOut() {
        tapTag(E2eTags.TOP_SIGN_OUT_BTN)
        waitTag(E2eTags.AUTH_DEMO_BTN, timeoutSec = 15)
    }
}
