package com.rangevault.e2e.pages

import com.rangevault.e2e.config.TargetPlatform
import io.appium.java_client.AppiumBy
import io.appium.java_client.AppiumDriver
import io.appium.java_client.android.AndroidDriver
import io.appium.java_client.ios.IOSDriver
import org.openqa.selenium.By
import java.io.File
import java.util.Base64

class SessionLoggerPage(
    driver: AppiumDriver,
    platform: TargetPlatform
) : BasePage(driver, platform) {

    fun waitOpen() {
        waitTag(E2eTags.SESSION_SAVE_BTN)
    }

    fun selectLiveFire() {
        scrollToTop()
        tapTag(E2eTags.SESSION_TYPE_LIVE_FIRE)
    }

    fun selectDryFire() {
        scrollToTop()
        tapTag(E2eTags.SESSION_TYPE_DRY_FIRE)
    }

    fun setDurationMinutes(minutes: String) {
        scrollToTag(E2eTags.SESSION_DURATION_INPUT)
        typeIntoTag(E2eTags.SESSION_DURATION_INPUT, minutes)
    }

    fun readDurationMinutes(): String {
        val el = scrollToTag(E2eTags.SESSION_DURATION_INPUT)
        return el.text.orEmpty().filter(Char::isDigit)
    }

    fun setRoundsFired(rounds: String) {
        scrollToTag(E2eTags.SESSION_ROUNDS_INPUT)
        typeIntoTag(E2eTags.SESSION_ROUNDS_INPUT, rounds)
    }

    fun readRoundsFired(): String {
        val el = scrollToTag(E2eTags.SESSION_ROUNDS_INPUT)
        return el.text.orEmpty().filter(Char::isDigit)
    }

    fun setNotes(notes: String) {
        scrollToTag(E2eTags.SESSION_NOTES_INPUT)
        typeIntoTag(E2eTags.SESSION_NOTES_INPUT, notes)
    }

    fun openDryFireTimerFromSession() {
        scrollToTag(E2eTags.SESSION_DRY_FIRE_TIMER_BTN).click()
        waitTag(E2eTags.DRY_FIRE_START_BTN)
    }

    fun attachSampleTargetPhoto(sampleFile: File) {
        val bytes = sampleFile.readBytes()
        when (platform) {
            TargetPlatform.ANDROID -> {
                val android = driver as AndroidDriver
                val remotePath = "/sdcard/Pictures/rv_e2e_target.png"
                android.pushFile(remotePath, bytes)
                runCatching {
                    android.executeScript(
                        "mobile: shell",
                        mapOf(
                            "command" to "am",
                            "args" to listOf(
                                "broadcast",
                                "-a", "android.intent.action.MEDIA_SCANNER_SCAN_FILE",
                                "-d", "file://$remotePath"
                            )
                        )
                    )
                }
                Thread.sleep(1000)
                val attachBtn = scrollToTag(E2eTags.SESSION_ATTACH_PHOTO_BTN)
                attachBtn.click()
                // Wait briefly for Android Photo Picker to take focus; retry tap once if keyboard animation swallowed it
                Thread.sleep(1200)
                if (runCatching { android.currentPackage }.getOrNull() == "com.rangevault.app" &&
                    isTagVisible(E2eTags.SESSION_ATTACH_PHOTO_BTN, timeoutSec = 1)
                ) {
                    waitTag(E2eTags.SESSION_ATTACH_PHOTO_BTN, timeoutSec = 3).click()
                }
                selectFirstPhotoInAndroidPicker()
            }
            TargetPlatform.IOS -> {
                val ios = driver as IOSDriver
                val b64 = Base64.getEncoder().encodeToString(bytes)
                ios.executeScript(
                    "mobile: setPasteboard",
                    mapOf("content" to b64, "encoding" to "image/png")
                )
                scrollToTag(E2eTags.SESSION_PASTE_PHOTO_BTN).click()
                // Accept iOS 16+ "Allow Paste" system dialog if it appears
                val allowPaste = runCatching {
                    waitVisible(
                        AppiumBy.iOSNsPredicateString("label CONTAINS[c] 'Allow Paste'"),
                        timeoutSec = 3
                    )
                }.getOrNull()
                allowPaste?.click()
            }
        }
    }

    private fun selectFirstPhotoInAndroidPicker() {
        // Android 13-17 Photo Picker (both classic View-based and Compose-based Media Module)
        val candidateLocators = listOf(
            By.xpath("(//*[contains(@resource-id, 'icon_thumbnail') or contains(@resource-id, 'media_thumbnail')])[1]"),
            By.xpath("(//*[contains(@content-desc, 'Photo taken') or contains(@content-desc, 'Taken on') or contains(@content-desc, 'Image')])[1]"),
            By.xpath("(//android.widget.ImageView[@clickable='true'])[1]"),
            AppiumBy.androidUIAutomator(
                "new UiSelector().descriptionContains(\"Photo\")"
            ),
            AppiumBy.androidUIAutomator(
                "new UiSelector().className(\"android.widget.ImageView\").instance(0)"
            )
        )
        var clicked = false
        val deadline = System.currentTimeMillis() + 15_000L
        while (!clicked && System.currentTimeMillis() < deadline) {
            for (loc in candidateLocators) {
                val el = runCatching { driver.findElements(loc).firstOrNull { it.isDisplayed } }.getOrNull()
                if (el != null) {
                    runCatching { el.click(); clicked = true }
                    if (clicked) break
                }
            }
            if (!clicked) {
                // Compose Photo Picker fallback (Android 15-17): tap the top-left grid tile directly
                val pkg = runCatching { (driver as? AndroidDriver)?.currentPackage }.getOrNull()
                if (pkg != null && pkg != "com.rangevault.app") {
                    val size = driver.manage().window().size
                    tapAt((size.width * 0.17).toInt(), (size.height * 0.42).toInt())
                    Thread.sleep(1000)
                    if (isTagVisible(E2eTags.TARGET_SAVE_BTN, timeoutSec = 3)) {
                        clicked = true
                        break
                    }
                }
                Thread.sleep(500)
            }
        }
        if (!clicked) {
            throw AssertionError("Could not locate a photo tile inside Android Photo Picker.")
        }
        // Some Android pickers show an "Add" / "Done" confirm button; tap if Target Analyzer hasn't opened yet
        if (!isTagVisible(E2eTags.TARGET_SAVE_BTN, timeoutSec = 3)) {
            val confirmBtn = runCatching {
                waitVisible(
                    AppiumBy.androidUIAutomator(
                        "new UiSelector().textMatches(\"(?i)(Add|Done|Select).*\")"
                    ),
                    timeoutSec = 2
                )
            }.getOrNull()
            confirmBtn?.click()
        }
    }

    fun tapClose() = tapTag(E2eTags.SESSION_CLOSE_BTN)
    fun tapSave() = tapTag(E2eTags.SESSION_SAVE_BTN)

    fun isUnsavedPromptVisible(): Boolean =
        isTagVisible(E2eTags.SESSION_UNSAVED_SAVE_BTN, timeoutSec = 5) &&
            isTagVisible(E2eTags.SESSION_UNSAVED_DISCARD_BTN, timeoutSec = 2)

    fun tapUnsavedKeepEditing() = tapTag(E2eTags.SESSION_UNSAVED_KEEP_BTN)
    fun tapUnsavedDiscard() = tapTag(E2eTags.SESSION_UNSAVED_DISCARD_BTN)
    fun tapUnsavedSave() = tapTag(E2eTags.SESSION_UNSAVED_SAVE_BTN)
}
