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
        waitTag(E2eTags.DRY_FIRE_STOP_REP_BTN, timeoutSec = 8).click()
    }

    fun tapEndString() {
        if (isTagVisible(E2eTags.DRY_FIRE_END_BTN, timeoutSec = 3)) {
            tapTag(E2eTags.DRY_FIRE_END_BTN)
        }
    }

    fun close() {
        tapTag(E2eTags.DRY_FIRE_CLOSE_BTN)
    }
}
