package com.rangevault.e2e.pages

import com.rangevault.e2e.config.TargetPlatform
import io.appium.java_client.AppiumDriver

class SessionLoggerPage(
    driver: AppiumDriver,
    platform: TargetPlatform
) : BasePage(driver, platform) {

    fun waitOpen() {
        waitTag(E2eTags.SESSION_SAVE_BTN)
    }

    fun selectLiveFire() = tapTag(E2eTags.SESSION_TYPE_LIVE_FIRE)
    fun selectDryFire() = tapTag(E2eTags.SESSION_TYPE_DRY_FIRE)

    fun setDurationMinutes(minutes: String) {
        typeIntoTag(E2eTags.SESSION_DURATION_INPUT, minutes)
    }

    fun setNotes(notes: String) {
        scrollToTag(E2eTags.SESSION_NOTES_INPUT)
        typeIntoTag(E2eTags.SESSION_NOTES_INPUT, notes)
    }

    fun openDryFireTimerFromSession() {
        tapTag(E2eTags.SESSION_DRY_FIRE_TIMER_BTN)
        waitTag(E2eTags.DRY_FIRE_START_BTN)
    }

    fun tapClose() = tapTag(E2eTags.SESSION_CLOSE_BTN)
    fun tapSave() = tapTag(E2eTags.SESSION_SAVE_BTN)

    fun isUnsavedPromptVisible(): Boolean =
        isTagVisible(E2eTags.SESSION_UNSAVED_SAVE_BTN, timeoutSec = 5) &&
            isTagVisible(E2eTags.SESSION_UNSAVED_DISCARD_BTN, timeoutSec = 2)

    fun tapUnsavedKeepEditing() = tapTag(E2eTags.SESSION_UNSAVED_KEEP_BTN)
    fun tapUnsavedDiscard() = tapTag(E2eTags.SESSION_UNSAVED_DISCARD_BTN)
    fun tapUnsavedSave() = tapTag(E2eTags.SESSION_UNSAVED_SAVE_BTN)
}
