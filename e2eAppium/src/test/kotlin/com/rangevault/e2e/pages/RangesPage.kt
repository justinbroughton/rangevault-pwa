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
            // Drag along the dialog's inner left margin (xRatio = 0.135) so touch events scroll the
            // AlertDialog column instead of getting captured by Street Address / URL TextFields.
            val scrollX = if (platform == TargetPlatform.IOS) 0.135 else 0.50
            repeat(8) {
                val notesEl = runCatching { waitTag(E2eTags.RANGE_NOTES_INPUT, timeoutSec = 2) }.getOrNull()
                val saveEl = runCatching { waitTag(E2eTags.RANGE_SAVE_BTN, timeoutSec = 2) }.getOrNull()
                if (notesEl != null && saveEl != null && notesEl.rect.y + notesEl.rect.height < saveEl.rect.y - 8) {
                    return@repeat
                }
                val startY = if (saveEl != null) {
                    ((saveEl.rect.y.toDouble() / driver.manage().window().size.height.toDouble()) - 0.08).coerceIn(0.35, 0.70)
                } else {
                    0.50
                }
                swipeVertical(startRatio = startY, endRatio = 0.22, durationMs = 300, xRatio = scrollX)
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
