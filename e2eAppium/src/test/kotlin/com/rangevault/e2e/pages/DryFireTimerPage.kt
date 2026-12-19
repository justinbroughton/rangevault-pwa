package com.rangevault.e2e.pages

import com.rangevault.e2e.config.TargetPlatform
import io.appium.java_client.AppiumDriver
import io.appium.java_client.ios.IOSDriver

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
        if (!isTagVisible(E2eTags.DRY_FIRE_START_BTN, timeoutSec = 1)) {
            scrollToTop()
        }
        scrollToTag(E2eTags.DRY_FIRE_START_BTN).click()
    }

    fun selectDrillPreset(index: Int) {
        val tag = E2eTags.dryFireDrillPreset(index)
        scrollToTag(tag, timeoutSec = 10).click()
        Thread.sleep(250)
        // Return near the top so timer controls are immediately visible
        scrollToTop()
    }

    fun isSafetyDialogVisible(): Boolean =
        isTagVisible(E2eTags.DRY_FIRE_SAFETY_CONFIRM_BTN, timeoutSec = 5)

    fun confirmSafetyDialog() {
        tapTag(E2eTags.DRY_FIRE_SAFETY_CONFIRM_BTN)
    }

    fun cancelSafetyDialog() {
        tapTag(E2eTags.DRY_FIRE_SAFETY_CANCEL_BTN)
    }

    fun waitForRunningAndStopRep(expectedRepCount: Int = 1) {
        val deadline = System.currentTimeMillis() + 12_000L
        while (System.currentTimeMillis() < deadline) {
            if (isTagVisible(E2eTags.DRY_FIRE_STOP_REP_BTN, timeoutSec = 1)) {
                // On slower cloud emulators, the 1.50s par may elapse between locate and click
                runCatching { waitTag(E2eTags.DRY_FIRE_STOP_REP_BTN, timeoutSec = 1).click() }
                return
            }
            // If the 1.50s par already auto-completed this rep while Appium was polling, we're done!
            if (isTextVisible("Completed Reps ($expectedRepCount)", timeoutSec = 1) ||
                isTextVisible("Repeticiones completadas ($expectedRepCount)", timeoutSec = 1)
            ) {
                return
            }
            Thread.sleep(200)
        }
        // Final attempt / clear failure if neither running nor completed
        runCatching { waitTag(E2eTags.DRY_FIRE_STOP_REP_BTN, timeoutSec = 2).click() }
            .onFailure {
                if (!isTextVisible("Completed Reps ($expectedRepCount)", timeoutSec = 1) &&
                    !isTextVisible("Repeticiones completadas ($expectedRepCount)", timeoutSec = 1)
                ) {
                    throw it
                }
            }
    }

    fun tapSkipRest() {
        if (isTagVisible(E2eTags.DRY_FIRE_SKIP_REST_BTN, timeoutSec = 3)) {
            runCatching { waitTag(E2eTags.DRY_FIRE_SKIP_REST_BTN, timeoutSec = 1).click() }
            Thread.sleep(200)
        }
    }

    fun tapEndString() {
        if (isTagVisible(E2eTags.DRY_FIRE_END_BTN, timeoutSec = 5)) {
            tapTag(E2eTags.DRY_FIRE_END_BTN)
            Thread.sleep(300)
        }
    }

    fun readCompletedRepsCount(timeoutSec: Long = 5): Int {
        val deadline = System.currentTimeMillis() + (timeoutSec * 1000L)
        while (System.currentTimeMillis() < deadline) {
            val el = runCatching {
                driver.findElements(byTextContains("Completed Reps (")).firstOrNull { it.isDisplayed }
                    ?: driver.findElements(byTextContains("Repeticiones completadas (")).firstOrNull { it.isDisplayed }
            }.getOrNull()
            if (el != null) {
                val txt = listOfNotNull(
                    runCatching { el.text }.getOrNull(),
                    runCatching { el.getAttribute("label") }.getOrNull(),
                    runCatching { el.getAttribute("value") }.getOrNull()
                ).firstOrNull { it.isNotBlank() }.orEmpty()
                val n = Regex("""\((\d+)\)""").find(txt)?.groupValues?.getOrNull(1)?.toIntOrNull()
                if (n != null) return n
            }
            Thread.sleep(150)
        }
        return 0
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

    fun removeSavedStringAt(index: Int) {
        val tag = E2eTags.dryFireSavedStringRemove(index)
        val el = if (isTagVisible(tag, timeoutSec = 2)) waitTag(tag, timeoutSec = 4) else scrollToTag(tag, timeoutSec = 8)
        el.click()
        Thread.sleep(300)
    }

    fun isCloseGuardDialogVisible(): Boolean =
        isTagVisible(E2eTags.DRY_FIRE_CLOSE_SAVE_BTN, timeoutSec = 5) &&
            isTagVisible(E2eTags.DRY_FIRE_CLOSE_STAY_BTN, timeoutSec = 3)

    fun tapCloseGuardStay() {
        tapTag(E2eTags.DRY_FIRE_CLOSE_STAY_BTN)
        Thread.sleep(250)
    }

    fun tapCloseGuardSaveAndClose() {
        tapTag(E2eTags.DRY_FIRE_CLOSE_SAVE_BTN)
    }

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

    fun isTopFirearmSelectorVisible(): Boolean =
        isTagVisible(E2eTags.DRY_FIRE_FIREARM_SELECTOR, timeoutSec = 5)

    fun tapCalibrateButton() {
        val tag = E2eTags.DRY_FIRE_CALIBRATE_BTN
        val el = if (isTagVisible(tag, timeoutSec = 2)) waitTag(tag, timeoutSec = 4) else scrollToTag(tag, timeoutSec = 6)
        el.click()
    }

    fun selectLockoutChip(tag: String) {
        val el = if (isTagVisible(tag, timeoutSec = 2)) waitTag(tag, timeoutSec = 4) else scrollToTag(tag, timeoutSec = 8)
        el.click()
        Thread.sleep(200)
    }

    fun isCalibrationDialogVisible(): Boolean =
        isTagVisible(E2eTags.CALIBRATION_DIALOG, timeoutSec = 6) &&
            isTagVisible(E2eTags.CALIBRATION_STEP_TITLE, timeoutSec = 4) &&
            isTagVisible(E2eTags.CALIBRATION_ARM_BTN, timeoutSec = 4)

    fun closeCalibrationDialog() {
        acceptIosMicrophoneAlertIfPresent(maxWaitMs = 600)
        tapTag(E2eTags.CALIBRATION_CLOSE_BTN)
        Thread.sleep(300)
        acceptIosMicrophoneAlertIfPresent(maxWaitMs = 1500)
    }

    /**
     * On iOS, opening TriggerCalibrationDialog requests Microphone permission asynchronously via
     * AVAudioEngine/AVAudioSession. With autoAcceptAlerts=false in CI, accept the SpringBoard
     * prompt so it cannot block subsequent taps on the calibration modal or bottom navigation bar.
     */
    fun acceptIosMicrophoneAlertIfPresent(maxWaitMs: Long = 1500) {
        if (platform != TargetPlatform.IOS) return
        val ios = driver as? IOSDriver ?: return
        val deadline = System.currentTimeMillis() + maxWaitMs
        do {
            val accepted = runCatching {
                ios.executeScript("mobile: alert", mapOf("action" to "accept"))
                true
            }.getOrDefault(false)
            if (accepted) {
                Thread.sleep(250)
                return
            }
            if (System.currentTimeMillis() + 250 < deadline) {
                Thread.sleep(250)
            } else {
                break
            }
        } while (System.currentTimeMillis() < deadline)
    }
}
