package com.rangevault.e2e.pages

import com.rangevault.e2e.config.TargetPlatform
import io.appium.java_client.AppiumBy
import io.appium.java_client.AppiumDriver
import io.appium.java_client.android.AndroidDriver
import org.openqa.selenium.By
import org.openqa.selenium.WebElement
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
        val escaped = text.replace("\"", "\\\"")
        return when (platform) {
            TargetPlatform.ANDROID -> {
                val uiScroll = AppiumBy.androidUIAutomator(
                    "new UiScrollable(new UiSelector().scrollable(true)).scrollIntoView(" +
                        "new UiSelector().textContains(\"$escaped\"))"
                )
                waitVisible(uiScroll, timeoutSec)
            }
            TargetPlatform.IOS -> {
                runCatching {
                    driver.executeScript(
                        "mobile: scroll",
                        mapOf("direction" to "down", "predicateString" to "label CONTAINS[c] '$escaped'")
                    )
                }
                waitVisible(byTextContains(text), timeoutSec)
            }
        }
    }

    fun scrollToTag(tag: String, timeoutSec: Long = 12): WebElement {
        return when (platform) {
            TargetPlatform.ANDROID -> {
                val uiScroll = AppiumBy.androidUIAutomator(
                    "new UiScrollable(new UiSelector().scrollable(true)).scrollIntoView(" +
                        "new UiSelector().resourceId(\"$tag\"))"
                )
                waitVisible(uiScroll, timeoutSec)
            }
            TargetPlatform.IOS -> {
                runCatching {
                    driver.executeScript(
                        "mobile: scroll",
                        mapOf("direction" to "down", "name" to tag)
                    )
                }
                waitTag(tag, timeoutSec)
            }
        }
    }

    fun hideKeyboardSafe() {
        runCatching {
            if (driver is AndroidDriver) {
                driver.hideKeyboard()
            }
        }
    }
}
