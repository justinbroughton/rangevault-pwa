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
        // Dry-Fire Par Timer card sits near the top of Dashboard — sweep upward directly if needed
        if (!isTagVisible(E2eTags.DASH_DRY_FIRE_TIMER_BTN, timeoutSec = 1)) {
            if (platform == TargetPlatform.ANDROID) {
                repeat(28) {
                    if (isTagVisible(E2eTags.DASH_DRY_FIRE_TIMER_BTN, timeoutSec = 1)) return@repeat
                    swipeVertical(startRatio = 0.24, endRatio = 0.80, durationMs = 260)
                    Thread.sleep(90)
                }
            } else {
                scrollToTop()
            }
        }
        waitTag(E2eTags.DASH_DRY_FIRE_TIMER_BTN, timeoutSec = 8).click()
    }

    fun openSessionDetailByNote(noteText: String) {
        val el = scrollToText(noteText, timeoutSec = 18)
        Thread.sleep(250)
        // If card sits near the bottom where the "+ Log Session" FAB lives, nudge up slightly
        val winHeight = driver.manage().window().size.height
        if (el.rect.y > (winHeight * 0.74).toInt()) {
            swipeUpSmall()
            Thread.sleep(250)
        }
        waitVisible(byTextContains(noteText), timeoutSec = 6).click()
        if (!isTagVisible(E2eTags.SESSION_DETAIL_EDIT_BTN, timeoutSec = 3)) {
            waitVisible(byTextContains(noteText), timeoutSec = 5).click()
        }
        waitTag(E2eTags.SESSION_DETAIL_EDIT_BTN, timeoutSec = 10)
        Thread.sleep(300)
    }

    fun tapDetailEdit() = tapTag(E2eTags.SESSION_DETAIL_EDIT_BTN)
    fun tapDetailDelete() {
        tapTag(E2eTags.SESSION_DETAIL_DELETE_BTN)
        // Retry once if the AlertDialog entrance animation swallowed the first tap
        if (isTagVisible(E2eTags.SESSION_DETAIL_DELETE_BTN, timeoutSec = 3)) {
            tapTag(E2eTags.SESSION_DETAIL_DELETE_BTN)
        }
    }
    fun tapDetailClose() = tapTag(E2eTags.SESSION_DETAIL_CLOSE_BTN)

    fun waitSnackbarMessage(timeoutSec: Long = 5): String {
        val byId = runCatching { waitTag(E2eTags.SNACKBAR_MESSAGE, timeoutSec = 2).text.orEmpty() }
            .getOrDefault("")
        if (byId.isNotBlank()) return byId
        return runCatching { waitVisible(byTextContains("dry fire time"), timeoutSec = timeoutSec).text.orEmpty() }
            .getOrElse {
                waitVisible(byTextContains("tiro en seco"), timeoutSec = 2).text.orEmpty()
            }
    }

    fun tapSnackbarAction(timeoutSec: Long = 4) {
        if (isTagVisible(E2eTags.SNACKBAR_ACTION_BTN, timeoutSec = 2)) {
            tapTag(E2eTags.SNACKBAR_ACTION_BTN, timeoutSec)
        } else {
            runCatching { tapText("Undo", timeoutSec = timeoutSec) }
                .onFailure { tapText("Deshacer", timeoutSec = 2) }
        }
    }

    fun signOut() {
        tapTag(E2eTags.TOP_SIGN_OUT_BTN)
        waitTag(E2eTags.AUTH_DEMO_BTN, timeoutSec = 15)
    }
}
