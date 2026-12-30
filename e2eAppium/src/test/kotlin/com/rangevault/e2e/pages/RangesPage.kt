package com.rangevault.e2e.pages

import com.rangevault.e2e.config.TargetPlatform
import io.appium.java_client.AppiumDriver

class RangesPage(
    driver: AppiumDriver,
    platform: TargetPlatform
) : BasePage(driver, platform) {

    fun openAddRangeDialog() {
        tapTag(E2eTags.RANGE_ADD_BTN)
        waitTag(E2eTags.RANGE_NAME_INPUT)
    }

    fun addRange(name: String, notes: String = "") {
        openAddRangeDialog()
        typeIntoTag(E2eTags.RANGE_NAME_INPUT, name, hideKeyboardAfter = platform != TargetPlatform.IOS)
        if (platform == TargetPlatform.IOS) {
            // RANGE_NAME_INPUT uses ImeAction.Done -> focusManager.clearFocus(); sending "\n" dismisses
            // the keyboard across iOS 15–26 regardless of the Return/Done key label or glyph.
            runCatching { waitTag(E2eTags.RANGE_NAME_INPUT, timeoutSec = 3).sendKeys("\n") }
            Thread.sleep(250)
            hideKeyboardSafe()
            val kbShown = runCatching { (driver as? io.appium.java_client.ios.IOSDriver)?.isKeyboardShown }.getOrNull()
            println("[e2eAppium] RangesPage after name input: iosKeyboardShown=$kbShown")
        }
        if (notes.isNotBlank()) {
            // Keyboard is now dismissed; drag inside the scrollable dialog Column (xRatio = 0.50)
            // until rv_range_notes_input is cleanly above the pinned Save Range footer.
            repeat(6) {
                val notesEl = runCatching { waitTag(E2eTags.RANGE_NOTES_INPUT, timeoutSec = 2) }.getOrNull()
                val saveEl = runCatching { waitTag(E2eTags.RANGE_SAVE_BTN, timeoutSec = 2) }.getOrNull()
                if (notesEl != null && saveEl != null && notesEl.rect.y + notesEl.rect.height < saveEl.rect.y - 8) {
                    return@repeat
                }
                swipeVertical(startRatio = 0.68, endRatio = 0.26, durationMs = 300, xRatio = 0.50)
                Thread.sleep(200)
            }
            typeIntoTag(E2eTags.RANGE_NOTES_INPUT, notes)
        }
        tapTag(E2eTags.RANGE_SAVE_BTN)
        waitVisible(byTextContains(name), timeoutSec = 12)
    }

    fun hasHomeLocation(): Boolean =
        runCatching { scrollToText("Home", timeoutSec = 8); true }.getOrDefault(false) ||
            runCatching { scrollToText("Casa", timeoutSec = 4); true }.getOrDefault(false)

    fun hasRange(name: String): Boolean =
        runCatching { scrollToText(name, timeoutSec = 8); true }.getOrDefault(false)
}
