package com.rangevault.e2e.pages

import com.rangevault.e2e.config.TargetPlatform
import io.appium.java_client.AppiumBy
import io.appium.java_client.AppiumDriver
import org.openqa.selenium.WebElement

class RangesPage(
    driver: AppiumDriver,
    platform: TargetPlatform
) : BasePage(driver, platform) {

    fun openAddRangeDialog() {
        tapTag(E2eTags.RANGE_ADD_BTN)
        waitTag(E2eTags.RANGE_NAME_INPUT)
    }

    private fun dismissDialogKeyboardOnIos(titleHint: String = "Add Shooting Range") {
        if (platform != TargetPlatform.IOS) {
            hideKeyboardSafe()
            return
        }
        val ios = driver as? io.appium.java_client.ios.IOSDriver
        runCatching { ios?.hideKeyboard("return") }
        runCatching { ios?.hideKeyboard("done") }
        runCatching {
            val titleEl = driver.findElements(byTextContains(titleHint)).firstOrNull { it.isDisplayed }
            titleEl?.click()
        }
        Thread.sleep(250)
        // Do NOT call generic hideKeyboardSafe() here on iOS dialogs because tapping top screen can hit the modal scrim.
    }

    fun addRange(name: String, notes: String = "", visitFee: String = "") {
        openAddRangeDialog()
        typeIntoTag(E2eTags.RANGE_NAME_INPUT, name, hideKeyboardAfter = platform != TargetPlatform.IOS)
        if (platform == TargetPlatform.IOS) {
            val ios = driver as? io.appium.java_client.ios.IOSDriver
            // iOS 26 WDA can report isKeyboardShown=false with the floating keyboard visibly open;
            // RANGE_NAME_INPUT has ImeAction.Done -> send "\n" first to invoke focusManager.clearFocus().
            runCatching { waitTag(E2eTags.RANGE_NAME_INPUT, timeoutSec = 3).sendKeys("\n") }
            Thread.sleep(250)
            dismissDialogKeyboardOnIos("Add Shooting Range")
            val kbShown = runCatching { ios?.isKeyboardShown }.getOrNull()
            println("[e2eAppium] RangesPage after name input: iosKeyboardShown=$kbShown")
        }
        if (visitFee.isNotBlank()) {
            setVisitFeeInDialog(visitFee, titleHint = "Add Shooting Range")
        }
        if (notes.isNotBlank()) {
            repeat(8) {
                val notesEl = runCatching { waitTag(E2eTags.RANGE_NOTES_INPUT, timeoutSec = 2) }.getOrNull()
                val saveEl = runCatching { waitTag(E2eTags.RANGE_SAVE_BTN, timeoutSec = 2) }.getOrNull()
                if (notesEl != null && saveEl != null && notesEl.rect.y + notesEl.rect.height < saveEl.rect.y - 8) {
                    return@repeat
                }
                swipeVertical(startRatio = 0.72, endRatio = 0.28, durationMs = 300, xRatio = 0.50)
                Thread.sleep(250)
            }
            typeIntoTag(E2eTags.RANGE_NOTES_INPUT, notes, hideKeyboardAfter = platform != TargetPlatform.IOS)
            dismissDialogKeyboardOnIos("Add Shooting Range")
        }
        tapTag(E2eTags.RANGE_SAVE_BTN)
        waitVisible(byTextContains(name), timeoutSec = 12)
    }

    fun openEditRange(name: String) {
        val nameEl = scrollToText(name, timeoutSec = 10)
        val winHeight = driver.manage().window().size.height
        if (nameEl.rect.y > (winHeight * 0.50).toInt()) {
            swipeVertical(startRatio = 0.65, endRatio = 0.28, durationMs = 300)
            Thread.sleep(250)
        }
        val editLocator = byExactText("Edit")
        var editEl = findNearestBelow(editLocator, name)
        if (editEl == null) {
            swipeVertical(startRatio = 0.70, endRatio = 0.35, durationMs = 280)
            Thread.sleep(250)
            editEl = findNearestBelow(editLocator, name)
        }
        requireNotNull(editEl) { "Could not find Edit button below range '$name'." }
        editEl.click()
        waitTag(E2eTags.RANGE_NAME_INPUT, timeoutSec = 8)
    }

    fun deleteRange(name: String) {
        val nameEl = scrollToText(name, timeoutSec = 10)
        val winHeight = driver.manage().window().size.height
        if (nameEl.rect.y > (winHeight * 0.50).toInt()) {
            swipeVertical(startRatio = 0.65, endRatio = 0.28, durationMs = 300)
            Thread.sleep(250)
        }
        val deleteLocator = AppiumBy.accessibilityId("Delete range")
        var delEl = findNearestBelow(deleteLocator, name)
        if (delEl == null) {
            swipeVertical(startRatio = 0.70, endRatio = 0.35, durationMs = 280)
            Thread.sleep(250)
            delEl = findNearestBelow(deleteLocator, name)
        }
        requireNotNull(delEl) { "Could not find Delete range button below range '$name'." }
        delEl.click()
        tapText("Remove", timeoutSec = 6)
        Thread.sleep(400)
    }

    private fun findNearestBelow(locator: org.openqa.selenium.By, anchorText: String): WebElement? {
        val anchorY = runCatching {
            driver.findElements(byTextContains(anchorText)).firstOrNull { it.isDisplayed }?.rect?.y
        }.getOrNull() ?: return null
        return driver.findElements(locator)
            .filter { it.isDisplayed && it.rect.y >= anchorY - 10 }
            .minByOrNull { it.rect.y }
    }

    fun scrollToVisitFeeInDialog(): WebElement {
        repeat(8) {
            val feeEl = runCatching { waitTag(E2eTags.RANGE_FEE_INPUT, timeoutSec = 2) }.getOrNull()
            val saveEl = runCatching { waitTag(E2eTags.RANGE_SAVE_BTN, timeoutSec = 2) }.getOrNull()
            if (feeEl != null && saveEl != null && feeEl.rect.y + feeEl.rect.height < saveEl.rect.y - 8) {
                return feeEl
            }
            swipeVertical(startRatio = 0.72, endRatio = 0.28, durationMs = 300, xRatio = 0.50)
            Thread.sleep(220)
        }
        return waitTag(E2eTags.RANGE_FEE_INPUT, timeoutSec = 6)
    }

    fun setVisitFeeInDialog(fee: String, titleHint: String = "Edit") {
        scrollToVisitFeeInDialog()
        typeIntoTag(E2eTags.RANGE_FEE_INPUT, fee, hideKeyboardAfter = platform != TargetPlatform.IOS)
        dismissDialogKeyboardOnIos(titleHint)
    }

    fun readVisitFeeInDialog(): String {
        val el = scrollToVisitFeeInDialog()
        return el.text.orEmpty().ifBlank { el.getAttribute("value").orEmpty() }
    }

    fun saveRangeDialog(expectName: String) {
        tapTag(E2eTags.RANGE_SAVE_BTN)
        val deadline = System.currentTimeMillis() + 8_000L
        while (System.currentTimeMillis() < deadline && isTagVisible(E2eTags.RANGE_SAVE_BTN, timeoutSec = 1)) {
            Thread.sleep(200)
        }
        waitVisible(byTextContains(expectName), timeoutSec = 10)
    }

    fun cancelRangeDialog() {
        tapTag(E2eTags.RANGE_CANCEL_BTN)
    }

    fun hasHomeLocation(): Boolean =
        runCatching { scrollToText("Home", timeoutSec = 8); true }.getOrDefault(false) ||
            runCatching { scrollToText("Casa", timeoutSec = 4); true }.getOrDefault(false)

    fun hasRange(name: String): Boolean =
        runCatching { scrollToText(name, timeoutSec = 8); true }.getOrDefault(false)
}
