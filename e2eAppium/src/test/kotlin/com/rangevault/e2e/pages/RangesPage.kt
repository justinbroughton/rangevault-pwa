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
        typeIntoTag(E2eTags.RANGE_NAME_INPUT, name)
        if (platform == TargetPlatform.IOS) {
            // Dismiss via keyboard key or safe tap on the dialog title so RANGE_NAME_INPUT resigns focus
            runCatching { driver.findElement(io.appium.java_client.AppiumBy.accessibilityId("return")).click() }
            runCatching { (driver as? io.appium.java_client.ios.IOSDriver)?.hideKeyboard("return") }
            Thread.sleep(250)
        }
        if (notes.isNotBlank()) {
            // On iOS Compose/Skiko, rv_range_notes_input can report isDisplayed=true while tucked behind
            // the pinned Save Range footer or keyboard; scroll it cleanly into the middle of the dialog.
            repeat(6) {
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
                swipeVertical(startRatio = startY, endRatio = 0.22, durationMs = 300, xRatio = 0.50)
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
