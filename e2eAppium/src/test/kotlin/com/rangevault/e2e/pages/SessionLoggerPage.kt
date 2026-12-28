package com.rangevault.e2e.pages

import com.rangevault.e2e.config.TargetPlatform
import io.appium.java_client.AppiumDriver
import io.appium.java_client.android.AndroidDriver
import io.appium.java_client.ios.IOSDriver
import java.io.File
import java.util.Base64

class SessionLoggerPage(
    driver: AppiumDriver,
    platform: TargetPlatform
) : BasePage(driver, platform) {

    fun waitOpen() {
        waitTag(E2eTags.SESSION_SAVE_BTN)
    }

    fun selectLiveFire() {
        scrollToTop()
        tapTag(E2eTags.SESSION_TYPE_LIVE_FIRE)
    }

    fun selectDryFire() {
        scrollToTop()
        tapTag(E2eTags.SESSION_TYPE_DRY_FIRE)
    }

    fun setDurationMinutes(minutes: String) {
        scrollToTag(E2eTags.SESSION_DURATION_INPUT)
        typeIntoTag(E2eTags.SESSION_DURATION_INPUT, minutes)
    }

    fun readDurationMinutes(): String {
        val el = scrollToTag(E2eTags.SESSION_DURATION_INPUT)
        return el.text.orEmpty().filter(Char::isDigit)
    }

    fun setRoundsFired(rounds: String) {
        scrollToTag(E2eTags.SESSION_ROUNDS_INPUT)
        typeIntoTag(E2eTags.SESSION_ROUNDS_INPUT, rounds)
    }

    fun readRoundsFired(): String {
        val el = scrollToTag(E2eTags.SESSION_ROUNDS_INPUT)
        return el.text.orEmpty().filter(Char::isDigit)
    }

    fun setNotes(notes: String) {
        scrollToTag(E2eTags.SESSION_NOTES_INPUT)
        typeIntoTag(E2eTags.SESSION_NOTES_INPUT, notes)
    }

    fun openDryFireTimerFromSession() {
        scrollToTag(E2eTags.SESSION_DRY_FIRE_TIMER_BTN).click()
        waitTag(E2eTags.DRY_FIRE_START_BTN)
    }

    fun attachSampleTargetPhoto(
        sampleFile: File,
        pasteButtonTag: String = E2eTags.SESSION_PASTE_PHOTO_BTN
    ) {
        val bytes = sampleFile.readBytes()
        val b64 = Base64.getEncoder().encodeToString(bytes)
        when (platform) {
            TargetPlatform.ANDROID -> {
                val android = driver as AndroidDriver
                android.setClipboardText("data:image/png;base64,$b64")
                scrollToTag(pasteButtonTag).click()
            }
            TargetPlatform.IOS -> {
                val ios = driver as IOSDriver
                ios.setClipboardText("data:image/png;base64,$b64")
                scrollToTag(pasteButtonTag).click()
                // Accept iOS 16+ SpringBoard "Allow Paste" permission alert if it appears
                val deadline = System.currentTimeMillis() + 6_000L
                while (System.currentTimeMillis() < deadline) {
                    if (isTagVisible(E2eTags.TARGET_SAVE_BTN, timeoutSec = 1)) break
                    val accepted = runCatching {
                        ios.executeScript(
                            "mobile: alert",
                            mapOf("action" to "accept", "buttonLabel" to "Allow Paste")
                        )
                        true
                    }.getOrDefault(false)
                    if (accepted) break
                    Thread.sleep(350)
                }
            }
        }
    }

    fun readFirearmsUsedCount(): Int {
        val el = scrollToTag(E2eTags.SESSION_FIREARMS_HEADER)
        val raw = el.text.orEmpty().ifBlank { el.getAttribute("label").orEmpty() }
        return Regex("\\((\\d+)\\)").find(raw)?.groupValues?.get(1)?.toIntOrNull() ?: -1
    }

    fun openAddFirearmMenu() {
        val el = scrollToTag(E2eTags.SESSION_ADD_FIREARM_BTN)
        val winHeight = driver.manage().window().size.height
        if (el.rect.y > (winHeight * 0.72).toInt()) {
            swipeUpSmall()
            Thread.sleep(200)
        }
        waitTag(E2eTags.SESSION_ADD_FIREARM_BTN, timeoutSec = 8).click()
    }

    fun isAddFirearmOptionVisible(firearmName: String, timeoutSec: Long = 2): Boolean =
        isTagVisible(E2eTags.sessionAddFirearmOption(firearmName), timeoutSec)

    fun tapAddFirearmOption(firearmName: String) {
        tapTag(E2eTags.sessionAddFirearmOption(firearmName), timeoutSec = 8)
    }

    fun tapAddNewRentedFirearm() {
        tapTag(E2eTags.SESSION_ADD_RENTED_FIREARM_BTN, timeoutSec = 8)
        waitTag(E2eTags.FIREARM_NICKNAME_INPUT, timeoutSec = 8)
    }

    fun openEntrySwitchMenu(firearmName: String) {
        val tag = E2eTags.sessionEntrySwitchBtn(firearmName)
        val el = scrollToTag(tag)
        val winHeight = driver.manage().window().size.height
        if (el.rect.y > (winHeight * 0.72).toInt()) {
            swipeUpSmall()
            Thread.sleep(200)
        }
        waitTag(tag, timeoutSec = 8).click()
    }

    fun isEntrySwitchOptionVisible(firearmName: String, timeoutSec: Long = 2): Boolean =
        isTagVisible(E2eTags.sessionEntrySwitchOption(firearmName), timeoutSec)

    fun tapEntrySwitchOption(firearmName: String) {
        tapTag(E2eTags.sessionEntrySwitchOption(firearmName), timeoutSec = 8)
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
