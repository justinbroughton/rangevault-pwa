package com.rangevault.e2e.pages

import com.rangevault.e2e.config.TargetPlatform
import io.appium.java_client.AppiumBy
import io.appium.java_client.AppiumDriver
import io.appium.java_client.android.AndroidDriver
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
        WebDriverWait(driver, Duration.ofSeconds(seconds))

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
        val el = waitTag(tag)
        el.click()
        if (clearFirst) {
            runCatching { el.clear() }
        }
        el.sendKeys(value)
        if (hideKeyboardAfter) {
            hideKeyboardSafe()
        }
    }

    fun scrollToText(text: String, timeoutSec: Long = 12): WebElement {
        val locator = byTextContains(text)
        return scrollToLocator(locator, timeoutSec) {
            val escaped = text.replace("\"", "\\\"")
            runCatching {
                driver.executeScript(
                    "mobile: scroll",
                    mapOf("direction" to "down", "predicateString" to "label CONTAINS[c] '$escaped'")
                )
            }
        }
    }

    fun scrollToTag(tag: String, timeoutSec: Long = 12): WebElement {
        val locator = byTag(tag)
        return scrollToLocator(locator, timeoutSec) {
            runCatching {
                driver.executeScript(
                    "mobile: scroll",
                    mapOf("direction" to "down", "name" to tag)
                )
            }
        }
    }

    private fun scrollToLocator(
        locator: By,
        timeoutSec: Long,
        iosScrollAction: () -> Unit
    ): WebElement {
        findVisibleNow(locator)?.let { return it }
        return when (platform) {
            TargetPlatform.ANDROID -> {
                val deadline = System.currentTimeMillis() + (timeoutSec * 1000L).coerceAtLeast(30_000L)
                // Sweep downward with smooth non-flinging drags (fast & deterministic even on 30+ item lists)
                var swipesDown = 0
                while (swipesDown < 22 && System.currentTimeMillis() < deadline) {
                    swipeVertical(startRatio = 0.74, endRatio = 0.22, durationMs = 320)
                    Thread.sleep(100)
                    findVisibleNow(locator)?.let { return it }
                    swipesDown++
                }
                // Sweep upward in case the element was scrolled above the viewport
                var swipesUp = 0
                while (swipesUp < 22 && System.currentTimeMillis() < deadline) {
                    swipeVertical(startRatio = 0.24, endRatio = 0.76, durationMs = 320)
                    Thread.sleep(100)
                    findVisibleNow(locator)?.let { return it }
                    swipesUp++
                }
                waitVisible(locator, timeoutSec = 3)
            }
            TargetPlatform.IOS -> {
                iosScrollAction()
                waitVisible(locator, timeoutSec)
            }
        }
    }

    /** Uses Android UiScrollable directly (ideal inside dialogs whose center is an interactive Canvas). */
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
            TargetPlatform.IOS -> scrollToTag(tag, timeoutSec)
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

    fun hideKeyboardSafe() {
        runCatching {
            if (driver is AndroidDriver) {
                driver.hideKeyboard()
                Thread.sleep(350)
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
        val size = driver.manage().window().size
        val cx = size.width / 2
        val startY = (size.height * 0.65).toInt()
        val endY = (size.height * 0.35).toInt()
        val finger = PointerInput(PointerInput.Kind.TOUCH, "finger")
        val swipe = Sequence(finger, 1).apply {
            addAction(finger.createPointerMove(Duration.ZERO, PointerInput.Origin.viewport(), cx, startY))
            addAction(finger.createPointerDown(PointerInput.MouseButton.LEFT.asArg()))
            addAction(finger.createPointerMove(Duration.ofMillis(300), PointerInput.Origin.viewport(), cx, endY))
            addAction(finger.createPointerUp(PointerInput.MouseButton.LEFT.asArg()))
        }
        driver.perform(listOf(swipe))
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
                repeat(3) {
                    runCatching {
                        driver.executeScript("mobile: scroll", mapOf("direction" to "up"))
                    }
                }
            }
        }
    }

    fun getTextOfTag(tag: String, timeoutSec: Long = 10): String {
        val el = waitTag(tag, timeoutSec)
        return el.text.orEmpty()
    }
}
