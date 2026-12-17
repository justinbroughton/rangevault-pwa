package com.rangevault.e2e.pages

import com.rangevault.e2e.config.TargetPlatform
import io.appium.java_client.AppiumDriver

class DryFireTimerPage(
    driver: AppiumDriver,
    platform: TargetPlatform
) : BasePage(driver, platform) {

    fun waitOpen() {
        waitTag(E2eTags.DRY_FIRE_START_BTN)
    }

    fun isSafetyBannerVisible(): Boolean =
        isTextVisible("DRY-FIRE SAFETY CHECK", timeoutSec = 4) ||
            isTextVisible("SEGURIDAD EN TIRO EN SECO", timeoutSec = 2)

    fun toggleMicDetection() {
        scrollToTag(E2eTags.DRY_FIRE_MIC_SWITCH).click()
    }

    fun tapStart() {
        scrollToTag(E2eTags.DRY_FIRE_START_BTN).click()
    }

    fun isSafetyDialogVisible(): Boolean =
        isTagVisible(E2eTags.DRY_FIRE_SAFETY_CONFIRM_BTN, timeoutSec = 5)

    fun confirmSafetyDialog() {
        tapTag(E2eTags.DRY_FIRE_SAFETY_CONFIRM_BTN)
    }

    fun cancelSafetyDialog() {
        tapTag(E2eTags.DRY_FIRE_SAFETY_CANCEL_BTN)
    }

    fun waitForRunningAndStopRep() {
        val stopBtn = waitTag(E2eTags.DRY_FIRE_STOP_REP_BTN, timeoutSec = 10)
        // On slower cloud emulators, the 1.50s par may elapse between locating and clicking the
        // button (auto-completing Rep #1 into REST/DONE), which throws StaleElementReferenceException.
        runCatching { stopBtn.click() }
    }

    fun tapEndString() {
        if (isTagVisible(E2eTags.DRY_FIRE_END_BTN, timeoutSec = 5)) {
            tapTag(E2eTags.DRY_FIRE_END_BTN)
            Thread.sleep(300)
        }
    }

    fun tapSaveToSession() {
        val btn = if (isTagVisible(E2eTags.DRY_FIRE_SAVE_SESSION_BTN, timeoutSec = 2)) {
            waitTag(E2eTags.DRY_FIRE_SAVE_SESSION_BTN, timeoutSec = 5)
        } else {
            scrollToTag(E2eTags.DRY_FIRE_SAVE_SESSION_BTN, timeoutSec = 10)
        }
        btn.click()
        if (isTagVisible(E2eTags.DRY_FIRE_SAVE_SESSION_BTN, timeoutSec = 1)) {
            waitTag(E2eTags.DRY_FIRE_SAVE_SESSION_BTN, timeoutSec = 3).click()
        }
    }

    fun close() {
        tapTag(E2eTags.DRY_FIRE_CLOSE_BTN)
    }
}
