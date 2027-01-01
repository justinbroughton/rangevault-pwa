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
            val ios = driver as? io.appium.java_client.ios.IOSDriver
            // iOS 26 WDA can report isKeyboardShown=false with the floating keyboard visibly open;
            // RANGE_NAME_INPUT has ImeAction.Done -> send "\n" first to invoke focusManager.clearFocus().
            runCatching { waitTag(E2eTags.RANGE_NAME_INPUT, timeoutSec = 3).sendKeys("\n") }
            Thread.sleep(250)
            runCatching { ios?.hideKeyboard("return") }
            runCatching { ios?.hideKeyboard("done") }
            runCatching {
                val titleEl = driver.findElements(byTextContains("Add Shooting Range")).firstOrNull { it.isDisplayed }
                titleEl?.click()
            }
            Thread.sleep(250)
            hideKeyboardSafe()
            val kbShown = runCatching { ios?.isKeyboardShown }.getOrNull()
            println("[e2eAppium] RangesPage after name input: iosKeyboardShown=$kbShown")
        }
        if (notes.isNotBlank()) {
            // Drag along the right edge margin (xRatio = 0.88, clear of text inputs & dropdowns)
            // so Add Shooting Range scrolls smoothly past Geofence Radius to rv_range_notes_input.
            repeat(8) {
                val notesEl = runCatching { waitTag(E2eTags.RANGE_NOTES_INPUT, timeoutSec = 2) }.getOrNull()
                val saveEl = runCatching { waitTag(E2eTags.RANGE_SAVE_BTN, timeoutSec = 2) }.getOrNull()
                if (notesEl != null && saveEl != null && notesEl.rect.y + notesEl.rect.height < saveEl.rect.y - 8) {
                    return@repeat
                }
                swipeVertical(startRatio = 0.48, endRatio = 0.16, durationMs = 300, xRatio = 0.85)
                Thread.sleep(250)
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
