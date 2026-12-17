package com.rangevault.e2e.pages

import com.rangevault.e2e.config.TargetPlatform
import io.appium.java_client.AppiumDriver
import org.openqa.selenium.By

class TargetAnalyzerPage(
    driver: AppiumDriver,
    platform: TargetPlatform
) : BasePage(driver, platform) {

    fun waitOpen(timeoutSec: Long = 20) {
        waitTag(E2eTags.TARGET_SAVE_BTN, timeoutSec)
        waitTag(E2eTags.TARGET_CANVAS, timeoutSec)
    }

    fun waitReadOnlyOpen(timeoutSec: Long = 20) {
        waitTag(E2eTags.TARGET_CLOSE_BTN, timeoutSec)
        waitTag(E2eTags.TARGET_CANVAS, timeoutSec)
    }

    /** Parses the current shot count from the `Mark (N)` / `Marcar (N)` chip label. */
    fun readMarkedShotCount(): Int {
        val el = scrollToTagNative(E2eTags.TARGET_MODE_MARK, timeoutSec = 10)
        val combinedText = buildString {
            append(el.text.orEmpty())
            append(" ")
            runCatching { append(el.getAttribute("label").orEmpty()) }
            append(" ")
            runCatching { append(el.getAttribute("value").orEmpty()) }
            val childClass = when (platform) {
                TargetPlatform.ANDROID -> "android.widget.TextView"
                TargetPlatform.IOS -> "XCUIElementTypeStaticText"
            }
            runCatching {
                el.findElements(By.className(childClass)).forEach { child ->
                    append(" ")
                    append(child.text.orEmpty())
                    append(" ")
                    runCatching { append(child.getAttribute("label").orEmpty()) }
                }
            }
        }
        val match = Regex("""\((\d+)\)""").find(combinedText)
        if (match != null) {
            return match.groupValues[1].toIntOrNull() ?: 0
        }
        // Fallback: read from "Mark (" or "Marcar (" text node directly
        val fallbackEl = runCatching { waitVisible(byTextContains("Mark ("), timeoutSec = 2) }.getOrNull()
            ?: runCatching { waitVisible(byTextContains("Marcar ("), timeoutSec = 2) }.getOrNull()
        val fbText = buildString {
            append(fallbackEl?.text.orEmpty())
            append(" ")
            runCatching { append(fallbackEl?.getAttribute("label").orEmpty()) }
        }
        val fbMatch = Regex("""\((\d+)\)""").find(fbText)
        return fbMatch?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
    }

    fun tapRedetect() {
        scrollToTagNative(E2eTags.TARGET_REDETECT_BTN, timeoutSec = 8).click()
    }

    /** Taps a relative point (normX, normY in 0..1) inside the interactive target canvas to add a shot. */
    fun tapCanvasRelative(normX: Double, normY: Double) {
        val canvas = waitTag(E2eTags.TARGET_CANVAS, timeoutSec = 10)
        val rect = canvas.rect
        val tx = rect.x + (rect.width * normX).toInt()
        val ty = rect.y + (rect.height * normY).toInt()
        tapAt(tx, ty)
    }

    fun openTwoPointRulerMode() {
        scrollToTagNative(E2eTags.TARGET_MODE_RULER, timeoutSec = 8).click()
        scrollToTagNative(E2eTags.TARGET_RULER_DONE_BTN, timeoutSec = 8)
    }

    fun finishTwoPointRulerMode() {
        scrollToTagNative(E2eTags.TARGET_RULER_DONE_BTN, timeoutSec = 8).click()
        scrollToTagNative(E2eTags.TARGET_MODE_MARK, timeoutSec = 8)
    }

    fun tapSaveMetrics() {
        tapTag(E2eTags.TARGET_SAVE_BTN)
    }

    fun tapClose() {
        tapTag(E2eTags.TARGET_CLOSE_BTN)
    }
}
