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
        val deadline = System.currentTimeMillis() + 12_000L
        while (System.currentTimeMillis() < deadline) {
            if (isTagVisible(E2eTags.DRY_FIRE_STOP_REP_BTN, timeoutSec = 1)) {
                // On slower cloud emulators, the 1.50s par may elapse between locate and click
                runCatching { waitTag(E2eTags.DRY_FIRE_STOP_REP_BTN, timeoutSec = 1).click() }
                return
            }
            // If the 1.50s par already auto-completed Rep #1 while Appium was polling, we're done!
            if (isTextVisible("Completed Reps (1)", timeoutSec = 1) ||
                isTextVisible("Repeticiones completadas (1)", timeoutSec = 1)
            ) {
                return
            }
            Thread.sleep(200)
        }
        // Final attempt / clear failure if neither running nor completed
        runCatching { waitTag(E2eTags.DRY_FIRE_STOP_REP_BTN, timeoutSec = 2).click() }
            .onFailure {
                if (!isTextVisible("Completed Reps (", timeoutSec = 1) &&
                    !isTextVisible("Repeticiones completadas (", timeoutSec = 1)
                ) {
                    throw it
                }
            }
    }

    fun tapEndString() {
        if (isTagVisible(E2eTags.DRY_FIRE_END_BTN, timeoutSec = 5)) {
            tapTag(E2eTags.DRY_FIRE_END_BTN)
            Thread.sleep(300)
        }
    }

    fun tapRepChip(index: Int) {
        val tag = E2eTags.dryFireRepChip(index)
        val el = if (isTagVisible(tag, timeoutSec = 2)) waitTag(tag, timeoutSec = 4) else scrollToTag(tag, timeoutSec = 8)
        el.click()
        Thread.sleep(250)
    }

    fun tapSaveString() {
        val el = if (isTagVisible(E2eTags.DRY_FIRE_SAVE_STRING_BTN, timeoutSec = 2)) {
            waitTag(E2eTags.DRY_FIRE_SAVE_STRING_BTN, timeoutSec = 5)
        } else {
            scrollToTag(E2eTags.DRY_FIRE_SAVE_STRING_BTN, timeoutSec = 8)
        }
        el.click()
        Thread.sleep(300)
    }

    fun tapDiscardString() {
        val el = if (isTagVisible(E2eTags.DRY_FIRE_DISCARD_STRING_BTN, timeoutSec = 2)) {
            waitTag(E2eTags.DRY_FIRE_DISCARD_STRING_BTN, timeoutSec = 5)
        } else {
            scrollToTag(E2eTags.DRY_FIRE_DISCARD_STRING_BTN, timeoutSec = 8)
        }
        el.click()
        Thread.sleep(300)
    }

    fun isSavedStringsCardVisible(): Boolean =
        isTagVisible(E2eTags.DRY_FIRE_SAVED_STRINGS_CARD, timeoutSec = 4) ||
            runCatching { scrollToTag(E2eTags.DRY_FIRE_SAVED_STRINGS_CARD, timeoutSec = 4); true }.getOrDefault(false)

    fun tapSaveToSession() {
        val btn = if (isTagVisible(E2eTags.DRY_FIRE_SAVE_SESSION_BTN, timeoutSec = 2)) {
            waitTag(E2eTags.DRY_FIRE_SAVE_SESSION_BTN, timeoutSec = 5)
        } else {
            scrollToTag(E2eTags.DRY_FIRE_SAVE_SESSION_BTN, timeoutSec = 10)
        }
        btn.click()
    }

    fun close() {
        tapTag(E2eTags.DRY_FIRE_CLOSE_BTN)
    }
}
