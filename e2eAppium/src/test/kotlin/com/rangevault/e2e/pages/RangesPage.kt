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
        // iOS 26 WDA can report isKeyboardShown=false even with the software keyboard visibly open,
        // so directly tap the visible "return" / "Done" keyboard button first.
        for (keyName in listOf("return", "Return", "done", "Done")) {
            val tappedKey = runCatching {
                val btn = driver.findElements(AppiumBy.accessibilityId(keyName))
                    .firstOrNull { runCatching { it.isDisplayed }.getOrDefault(false) }
                if (btn != null) {
                    btn.click()
                    true
                } else false
            }.getOrDefault(false)
            if (tappedKey) {
                Thread.sleep(250)
                break
            }
        }
        runCatching { ios?.hideKeyboard("return") }
        runCatching { ios?.hideKeyboard("done") }
        runCatching {
            val titleEl = driver.findElements(byTextContains(titleHint))
                .firstOrNull { runCatching { it.isDisplayed }.getOrDefault(false) }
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
            repeat(10) { attempt ->
                val notesEl = runCatching { waitTag(E2eTags.RANGE_NOTES_INPUT, timeoutSec = 2) }.getOrNull()
                val saveEl = runCatching { waitTag(E2eTags.RANGE_SAVE_BTN, timeoutSec = 2) }.getOrNull()
                val notesBottom = notesEl?.let { runCatching { it.rect.y + it.rect.height }.getOrNull() }
                val saveTop = saveEl?.let { runCatching { it.rect.y }.getOrNull() }
                if (notesBottom != null && saveTop != null && notesBottom < saveTop - 8) {
                    return@repeat
                }
                if (attempt == 3 && platform == TargetPlatform.IOS) {
                    dismissDialogKeyboardOnIos("Add Shooting Range")
                }
                // Compute drag start strictly ABOVE Save Range so an open iOS keyboard never pushes drags onto the footer buttons.
                val winH = driver.manage().window().size.height.coerceAtLeast(1)
                val startRatio = if (saveTop != null && saveTop > 220) {
                    ((saveTop - 55).toDouble() / winH).coerceIn(0.38, 0.72)
                } else {
                    0.50
                }
                val endRatio = (startRatio - 0.28).coerceAtLeast(0.18)
                swipeVertical(startRatio = startRatio, endRatio = endRatio, durationMs = 300, xRatio = 0.50)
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
        val nameY = runCatching { nameEl.rect.y }.getOrDefault(
            runCatching { waitVisible(byTextContains(name), timeoutSec = 4).rect.y }.getOrDefault(0)
        )
        if (nameY > (winHeight * 0.50).toInt()) {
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
        runCatching { editEl.click() }.onFailure {
            val retry = requireNotNull(findNearestBelow(editLocator, name)) {
                "Could not re-locate Edit button below range '$name'."
            }
            retry.click()
        }
        waitTag(E2eTags.RANGE_NAME_INPUT, timeoutSec = 8)
    }

    fun deleteRange(name: String) {
        val nameEl = scrollToText(name, timeoutSec = 10)
        val winHeight = driver.manage().window().size.height
        val nameY = runCatching { nameEl.rect.y }.getOrDefault(
            runCatching { waitVisible(byTextContains(name), timeoutSec = 4).rect.y }.getOrDefault(0)
        )
        if (nameY > (winHeight * 0.50).toInt()) {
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
        runCatching { delEl.click() }.onFailure {
            val retry = requireNotNull(findNearestBelow(deleteLocator, name)) {
                "Could not re-locate Delete range button below range '$name'."
            }
            retry.click()
        }
        waitVisible(byExactText("Remove"), timeoutSec = 6).click()
        val deadline = System.currentTimeMillis() + 6_000L
        while (System.currentTimeMillis() < deadline && isVisible(byExactText("Remove"), timeoutSec = 1)) {
            Thread.sleep(200)
        }
        Thread.sleep(300)
    }

    private fun findNearestBelow(locator: org.openqa.selenium.By, anchorText: String): WebElement? {
        val anchorY = runCatching {
            driver.findElements(byTextContains(anchorText))
                .firstOrNull { runCatching { it.isDisplayed }.getOrDefault(false) }
                ?.let { runCatching { it.rect.y }.getOrNull() }
        }.getOrNull() ?: return null
        return driver.findElements(locator)
            .mapNotNull { el ->
                val ok = runCatching { el.isDisplayed }.getOrDefault(false)
                val y = if (ok) runCatching { el.rect.y }.getOrNull() else null
                if (ok && y != null && y >= anchorY - 10) el to y else null
            }
            .minByOrNull { it.second }
            ?.first
    }

    fun scrollToVisitFeeInDialog(): WebElement {
        repeat(10) {
            val feeEl = runCatching { waitTag(E2eTags.RANGE_FEE_INPUT, timeoutSec = 2) }.getOrNull()
            val saveEl = runCatching { waitTag(E2eTags.RANGE_SAVE_BTN, timeoutSec = 2) }.getOrNull()
            val feeBottom = feeEl?.let { runCatching { it.rect.y + it.rect.height }.getOrNull() }
            val saveTop = saveEl?.let { runCatching { it.rect.y }.getOrNull() }
            if (feeBottom != null && saveTop != null && feeBottom < saveTop - 8) {
                return feeEl
            }
            val winH = driver.manage().window().size.height.coerceAtLeast(1)
            val startRatio = if (saveTop != null && saveTop > 220) {
                ((saveTop - 55).toDouble() / winH).coerceIn(0.38, 0.72)
            } else {
                0.50
            }
            val endRatio = (startRatio - 0.28).coerceAtLeast(0.18)
            swipeVertical(startRatio = startRatio, endRatio = endRatio, durationMs = 300, xRatio = 0.50)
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
