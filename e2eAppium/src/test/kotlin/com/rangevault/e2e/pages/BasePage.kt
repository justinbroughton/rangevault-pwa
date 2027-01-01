package com.rangevault.e2e.pages

import com.rangevault.e2e.config.TargetPlatform
import io.appium.java_client.AppiumBy
import io.appium.java_client.AppiumDriver
import io.appium.java_client.android.AndroidDriver
import io.appium.java_client.ios.IOSDriver
import org.openqa.selenium.By
import org.openqa.selenium.WebElement
import org.openqa.selenium.interactions.PointerInput
import org.openqa.selenium.interactions.Sequence
import org.openqa.selenium.support.ui.ExpectedConditions
import org.openqa.selenium.support.ui.WebDriverWait
import java.time.Duration

open class BasePage(
    protected val driver: AppiumDriver,
    protected val platform: TargetPlatform
) {
    protected fun wait(seconds: Long = 15): WebDriverWait =
        WebDriverWait(driver, Duration.ofSeconds(seconds)).apply {
            ignoring(org.openqa.selenium.StaleElementReferenceException::class.java)
        }

    fun byTag(tag: String): By = when (platform) {
        TargetPlatform.ANDROID -> AppiumBy.id(tag)
        TargetPlatform.IOS -> AppiumBy.accessibilityId(tag)
    }

    fun byTextContains(text: String): By {
        val escaped = text.replace("\"", "\\\"")
        return when (platform) {
            TargetPlatform.ANDROID -> AppiumBy.androidUIAutomator(
                "new UiSelector().textContains(\"$escaped\")"
            )
            TargetPlatform.IOS -> AppiumBy.iOSNsPredicateString(
                "label CONTAINS[c] '$escaped' OR name CONTAINS[c] '$escaped' OR value CONTAINS[c] '$escaped'"
            )
        }
    }

    fun byExactText(text: String): By {
        val escaped = text.replace("\"", "\\\"")
        return when (platform) {
            TargetPlatform.ANDROID -> AppiumBy.androidUIAutomator(
                "new UiSelector().text(\"$escaped\")"
            )
            TargetPlatform.IOS -> AppiumBy.iOSNsPredicateString(
                "label == '$escaped' OR name == '$escaped'"
            )
        }
    }

    fun waitVisible(locator: By, timeoutSec: Long = 15): WebElement =
        wait(timeoutSec).until(ExpectedConditions.visibilityOfElementLocated(locator))

    fun waitTag(tag: String, timeoutSec: Long = 15): WebElement =
        waitVisible(byTag(tag), timeoutSec)

    fun tapTag(tag: String, timeoutSec: Long = 15) {
        waitTag(tag, timeoutSec).click()
    }

    fun tapText(text: String, timeoutSec: Long = 15) {
        waitVisible(byTextContains(text), timeoutSec).click()
    }

    fun isVisible(locator: By, timeoutSec: Long = 3): Boolean =
        runCatching { waitVisible(locator, timeoutSec); true }.getOrDefault(false)

    fun isTagVisible(tag: String, timeoutSec: Long = 3): Boolean =
        isVisible(byTag(tag), timeoutSec)

    fun isTextVisible(text: String, timeoutSec: Long = 4): Boolean =
        isVisible(byTextContains(text), timeoutSec)

    fun typeIntoTag(tag: String, value: String, clearFirst: Boolean = true, hideKeyboardAfter: Boolean = true) {
        waitTag(tag).click()
        Thread.sleep(250)
        var lastErr: Throwable? = null
        for (attempt in 1..2) {
            val res = runCatching {
                val el = waitTag(tag, timeoutSec = 6)
                if (clearFirst) {
                    runCatching { el.clear() }
                    if (platform == TargetPlatform.IOS) {
                        val remaining = runCatching {
                            el.text.orEmpty().ifBlank { el.getAttribute("value").orEmpty() }
                        }.getOrDefault("")
                        if (remaining.isNotEmpty()) {
                            // Tap near the right edge so the caret is at the end, then backspace every character
                            runCatching {
                                val r = el.rect
                                tapAt(r.x + (r.width * 0.62).toInt(), r.y + r.height / 2)
                                Thread.sleep(100)
                                el.sendKeys("\u0008".repeat(remaining.length + 4))
                            }
                        }
                    }
                }
                el.sendKeys(value)
            }
            if (res.isSuccess) {
                lastErr = null
                break
            }
            lastErr = res.exceptionOrNull()
            Thread.sleep(300)
            runCatching { waitTag(tag, timeoutSec = 4).click() }
            Thread.sleep(200)
        }
        lastErr?.let { throw it }
        if (hideKeyboardAfter) {
            hideKeyboardSafe()
        }
    }

    fun scrollToText(text: String, timeoutSec: Long = 12): WebElement =
        scrollToLocator(byTextContains(text), timeoutSec)

    fun scrollToExactText(text: String, timeoutSec: Long = 12): WebElement =
        scrollToLocator(byExactText(text), timeoutSec)

    fun scrollToTag(tag: String, timeoutSec: Long = 12, xRatio: Double = 0.5): WebElement =
        scrollToLocator(byTag(tag), timeoutSec, xRatio)

    private fun scrollToLocator(
        locator: By,
        timeoutSec: Long,
        xRatio: Double = 0.5
    ): WebElement {
        findVisibleNow(locator)?.let { return it }
        // Compose Multiplatform renders into a Skiko canvas on iOS (not a native UIScrollView),
        // so W3C pointer drags work reliably on BOTH Android and iOS.
        val deadline = System.currentTimeMillis() + (timeoutSec * 1000L).coerceAtLeast(30_000L)
        val maxSwipes = if (platform == TargetPlatform.ANDROID) 22 else 6
        val iosKeyboardUp = platform == TargetPlatform.IOS &&
            runCatching { (driver as? IOSDriver)?.isKeyboardShown == true }.getOrDefault(false)
        val downStart = if (iosKeyboardUp) 0.48 else 0.72
        val downEnd = if (iosKeyboardUp) 0.20 else 0.24
        val upStart = if (iosKeyboardUp) 0.22 else 0.26
        val upEnd = if (iosKeyboardUp) 0.48 else 0.76
        var swipesDown = 0
        while (swipesDown < maxSwipes && System.currentTimeMillis() < deadline) {
            swipeVertical(startRatio = downStart, endRatio = downEnd, durationMs = 320, xRatio = xRatio)
            Thread.sleep(120)
            findVisibleNow(locator)?.let { return it }
            swipesDown++
        }
        var swipesUp = 0
        while (swipesUp < maxSwipes && System.currentTimeMillis() < deadline) {
            swipeVertical(startRatio = upStart, endRatio = upEnd, durationMs = 320, xRatio = xRatio)
            Thread.sleep(120)
            findVisibleNow(locator)?.let { return it }
            swipesUp++
        }
        return waitVisible(locator, timeoutSec = 3)
    }

    /**
     * Scrolls inside dialogs whose center is an interactive Canvas (e.g. TargetAnalyzerDialog):
     * uses Android UiScrollable on Android and left-margin W3C drags (`xRatio = 0.04`) on iOS
     * so scrolling never accidentally drags a shot on the canvas.
     */
    fun scrollToTagNative(tag: String, timeoutSec: Long = 12): WebElement {
        findVisibleNow(byTag(tag))?.let { return it }
        return when (platform) {
            TargetPlatform.ANDROID -> {
                val uiScroll = AppiumBy.androidUIAutomator(
                    "new UiScrollable(new UiSelector().scrollable(true)).setAsVerticalList().setMaxSearchSwipes(15).scrollIntoView(" +
                        "new UiSelector().resourceId(\"$tag\"))"
                )
                waitVisible(uiScroll, timeoutSec)
                waitTag(tag, timeoutSec = 5)
            }
            TargetPlatform.IOS -> scrollToLocator(byTag(tag), timeoutSec, xRatio = 0.04)
        }
    }

    private fun findVisibleNow(locator: By): WebElement? =
        runCatching { driver.findElements(locator).firstOrNull { it.isDisplayed } }.getOrNull()

    fun swipeVertical(startRatio: Double, endRatio: Double, durationMs: Long = 320, xRatio: Double = 0.5) {
        val size = driver.manage().window().size
        val cx = (size.width * xRatio).toInt().coerceIn(8, size.width - 8)
        val startY = (size.height * startRatio).toInt()
        val endY = (size.height * endRatio).toInt()
        val finger = PointerInput(PointerInput.Kind.TOUCH, "finger")
        val swipe = Sequence(finger, 1).apply {
            addAction(finger.createPointerMove(Duration.ZERO, PointerInput.Origin.viewport(), cx, startY))
            addAction(finger.createPointerDown(PointerInput.MouseButton.LEFT.asArg()))
            addAction(finger.createPointerMove(Duration.ofMillis(durationMs), PointerInput.Origin.viewport(), cx, endY))
            // Brief pause at endY kills fling velocity so the next tap always clicks instead of stopping inertia
            addAction(finger.createPointerMove(Duration.ofMillis(70), PointerInput.Origin.viewport(), cx, endY))
            addAction(finger.createPointerUp(PointerInput.MouseButton.LEFT.asArg()))
        }
        driver.perform(listOf(swipe))
    }

    fun swipeHorizontal(y: Int, startRatio: Double = 0.85, endRatio: Double = 0.15, durationMs: Long = 300) {
        val size = driver.manage().window().size
        val safeY = y.coerceIn(8, size.height - 8)
        val startX = (size.width * startRatio).toInt().coerceIn(8, size.width - 8)
        val endX = (size.width * endRatio).toInt().coerceIn(8, size.width - 8)
        val finger = PointerInput(PointerInput.Kind.TOUCH, "finger")
        val swipe = Sequence(finger, 1).apply {
            addAction(finger.createPointerMove(Duration.ZERO, PointerInput.Origin.viewport(), startX, safeY))
            addAction(finger.createPointerDown(PointerInput.MouseButton.LEFT.asArg()))
            addAction(finger.createPointerMove(Duration.ofMillis(durationMs), PointerInput.Origin.viewport(), endX, safeY))
            addAction(finger.createPointerMove(Duration.ofMillis(60), PointerInput.Origin.viewport(), endX, safeY))
            addAction(finger.createPointerUp(PointerInput.MouseButton.LEFT.asArg()))
        }
        driver.perform(listOf(swipe))
    }

    fun hideKeyboardSafe() {
        runCatching {
            when (val d = driver) {
                is AndroidDriver -> {
                    d.hideKeyboard()
                    Thread.sleep(350)
                }
                is IOSDriver -> {
                    if (runCatching { d.isKeyboardShown }.getOrDefault(false)) {
                        runCatching { d.hideKeyboard("Done") }
                        if (runCatching { d.isKeyboardShown }.getOrDefault(false)) {
                            // Never tap "Return" (inserts newlines in multi-line fields); tap top header bar to clear focus
                            val size = driver.manage().window().size
                            tapAt((size.width * 0.45).toInt(), (size.height * 0.10).toInt())
                        }
                        Thread.sleep(250)
                    }
                }
            }
        }
    }

    fun tapAt(x: Int, y: Int) {
        val finger = PointerInput(PointerInput.Kind.TOUCH, "finger")
        val tap = Sequence(finger, 1).apply {
            addAction(finger.createPointerMove(Duration.ZERO, PointerInput.Origin.viewport(), x, y))
            addAction(finger.createPointerDown(PointerInput.MouseButton.LEFT.asArg()))
            addAction(finger.createPointerUp(PointerInput.MouseButton.LEFT.asArg()))
        }
        driver.perform(listOf(tap))
    }

    fun swipeUpSmall() {
        // Gentle 15% non-flinging nudge so cards near the bottom FAB clear cleanly without flying off the top
        swipeVertical(startRatio = 0.60, endRatio = 0.45, durationMs = 320)
    }

    fun scrollToTop() {
        when (platform) {
            TargetPlatform.ANDROID -> {
                runCatching {
                    driver.findElement(
                        AppiumBy.androidUIAutomator(
                            "new UiScrollable(new UiSelector().scrollable(true)).setAsVerticalList().scrollToBeginning(15)"
                        )
                    )
                }
            }
            TargetPlatform.IOS -> {
                repeat(6) {
                    swipeVertical(startRatio = 0.26, endRatio = 0.78, durationMs = 240)
                    Thread.sleep(100)
                }
            }
        }
    }

    fun getTextOfTag(tag: String, timeoutSec: Long = 10): String {
        val el = waitTag(tag, timeoutSec)
        return el.text.orEmpty()
    }
}
