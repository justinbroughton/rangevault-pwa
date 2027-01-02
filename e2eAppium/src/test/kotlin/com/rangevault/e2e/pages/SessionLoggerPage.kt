package com.rangevault.e2e.pages

import com.rangevault.e2e.config.TargetPlatform
import io.appium.java_client.AppiumDriver
import io.appium.java_client.android.AndroidDriver
import io.appium.java_client.ios.IOSDriver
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

    fun selectSavedRange(name: String) {
        val header = scrollToText("Saved Ranges", timeoutSec = 8)
        val headerBottom = runCatching { header.rect.y + header.rect.height }.getOrDefault(0)
        fun tryClickChip(): Boolean {
            for (attempt in 1..2) {
                val clicked = runCatching {
                    val el = driver.findElements(byTextContains(name))
                        .firstOrNull { runCatching { it.isDisplayed }.getOrDefault(false) }
                    if (el != null) {
                        el.click()
                        true
                    } else false
                }.getOrDefault(false)
                if (clicked) return true
                Thread.sleep(150)
            }
            return false
        }
        if (tryClickChip()) return
        val winSize = driver.manage().window().size
        val chipY = if (headerBottom > 0) {
            (headerBottom + (winSize.height * 0.035).toInt()).coerceIn(10, winSize.height - 10)
        } else {
            (winSize.height * 0.45).toInt()
        }
        repeat(8) {
            swipeHorizontal(y = chipY, startRatio = 0.85, endRatio = 0.15, durationMs = 300)
            Thread.sleep(200)
            if (tryClickChip()) return
        }
        waitVisible(byTextContains(name), timeoutSec = 6).click()
    }

    fun setRangeFee(fee: String) {
        val el = scrollToTag(E2eTags.SESSION_RANGE_FEE_INPUT)
        el.click()
        Thread.sleep(200)
        val target = waitTag(E2eTags.SESSION_RANGE_FEE_INPUT, timeoutSec = 6)
        runCatching { target.clear() }
        // On Android Compose OutlinedTextField, el.clear() can occasionally leave existing digits ("25" -> "2535.00").
        val remaining = runCatching {
            target.text.orEmpty().ifBlank { target.getAttribute("value").orEmpty() }
        }.getOrDefault("")
        if (remaining.any { it.isDigit() }) {
            if (platform == TargetPlatform.ANDROID) {
                val android = driver as? AndroidDriver
                val r = runCatching { target.rect }.getOrNull()
                if (r != null) {
                    tapAt(r.x + (r.width * 0.85).toInt(), r.y + r.height / 2)
                    Thread.sleep(100)
                }
                repeat(remaining.length + 4) {
                    runCatching {
                        android?.pressKey(
                            io.appium.java_client.android.nativekey.KeyEvent(
                                io.appium.java_client.android.nativekey.AndroidKey.DEL
                            )
                        )
                    }
                }
            } else {
                val r = runCatching { target.rect }.getOrNull()
                if (r != null) {
                    tapAt(r.x + (r.width * 0.85).toInt(), r.y + r.height / 2)
                    Thread.sleep(100)
                }
                runCatching { target.sendKeys("\u0008".repeat(remaining.length + 4)) }
            }
        }
        waitTag(E2eTags.SESSION_RANGE_FEE_INPUT, timeoutSec = 6).sendKeys(fee)
        hideKeyboardSafe()
    }

    fun readRangeFee(): String =
        scrollToTag(E2eTags.SESSION_RANGE_FEE_INPUT).text.orEmpty()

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
        // On iOS, scrollToTag can stop with Notes right over the bottom home indicator bar (y ~ 841),
        // causing the click to miss focus. Nudge it safely into the middle of the viewport first.
        if (platform == com.rangevault.e2e.config.TargetPlatform.IOS) {
            val size = driver.manage().window().size
            val elY = runCatching { waitTag(E2eTags.SESSION_NOTES_INPUT, timeoutSec = 3).rect.y }.getOrDefault(0)
            if (elY > (size.height * 0.65).toInt()) {
                swipeVertical(startRatio = 0.62, endRatio = 0.30, durationMs = 300, xRatio = 0.04)
                Thread.sleep(250)
            }
        }
        typeIntoTag(E2eTags.SESSION_NOTES_INPUT, notes, hideKeyboardAfter = false)
        hideKeyboardSafe()
    }

    fun openDryFireTimerFromSession() {
        scrollToTag(E2eTags.SESSION_DRY_FIRE_TIMER_BTN).click()
        waitTag(E2eTags.DRY_FIRE_START_BTN)
    }

    fun attachSampleTargetPhoto(
        sampleFile: File,
        pasteButtonTag: String = E2eTags.SESSION_PASTE_PHOTO_BTN
    ) {
        val bytes = sampleFile.readBytes()
        val b64 = Base64.getEncoder().encodeToString(bytes)
        when (platform) {
            TargetPlatform.ANDROID -> {
                val android = driver as AndroidDriver
                android.setClipboardText("data:image/png;base64,$b64")
                val el = scrollToTag(pasteButtonTag)
                val winHeight = driver.manage().window().size.height
                if (el.rect.y > (winHeight * 0.72).toInt()) {
                    swipeUpSmall()
                    Thread.sleep(200)
                }
                waitTag(pasteButtonTag, timeoutSec = 8).click()
            }
            TargetPlatform.IOS -> {
                val ios = driver as IOSDriver
                ios.setClipboardText("data:image/png;base64,$b64")
                scrollToTag(pasteButtonTag).click()
                // Accept iOS 16+ SpringBoard "Allow Paste" permission alert if it appears
                val deadline = System.currentTimeMillis() + 6_000L
                while (System.currentTimeMillis() < deadline) {
                    if (isTagVisible(E2eTags.TARGET_SAVE_BTN, timeoutSec = 1)) break
                    val accepted = runCatching {
                        ios.executeScript(
                            "mobile: alert",
                            mapOf("action" to "accept", "buttonLabel" to "Allow Paste")
                        )
                        true
                    }.getOrDefault(false)
                    if (accepted) break
                    Thread.sleep(350)
                }
            }
        }
    }

    fun readFirearmsUsedCount(): Int {
        val el = scrollToTag(E2eTags.SESSION_FIREARMS_HEADER)
        val raw = el.text.orEmpty().ifBlank { el.getAttribute("label").orEmpty() }
        return Regex("\\((\\d+)\\)").find(raw)?.groupValues?.get(1)?.toIntOrNull() ?: -1
    }

    fun openAddFirearmMenu() {
        val el = scrollToTag(E2eTags.SESSION_ADD_FIREARM_BTN)
        val winHeight = driver.manage().window().size.height
        if (el.rect.y > (winHeight * 0.72).toInt()) {
            swipeUpSmall()
            Thread.sleep(200)
        }
        waitTag(E2eTags.SESSION_ADD_FIREARM_BTN, timeoutSec = 8).click()
    }

    fun isAddFirearmOptionVisible(firearmName: String, timeoutSec: Long = 2): Boolean =
        isTagVisible(E2eTags.sessionAddFirearmOption(firearmName), timeoutSec)

    fun tapAddFirearmOption(firearmName: String) {
        val tag = E2eTags.sessionAddFirearmOption(firearmName)
        val el = scrollToTag(tag, timeoutSec = 10, xRatio = 0.65)
        val winHeight = driver.manage().window().size.height
        if (el.rect.y > (winHeight * 0.82).toInt()) {
            swipeVertical(startRatio = 0.72, endRatio = 0.48, durationMs = 280, xRatio = 0.65)
            Thread.sleep(200)
        }
        waitTag(tag, timeoutSec = 8).click()
        // If menu remained open (e.g. tap grazed bottom gesture bar), nudge and click once more
        if (isTagVisible(tag, timeoutSec = 2)) {
            swipeVertical(startRatio = 0.70, endRatio = 0.45, durationMs = 280, xRatio = 0.65)
            Thread.sleep(200)
            waitTag(tag, timeoutSec = 6).click()
        }
    }

    fun tapAddNewRentedFirearm() {
        tapTag(E2eTags.SESSION_ADD_RENTED_FIREARM_BTN, timeoutSec = 8)
        waitTag(E2eTags.FIREARM_NICKNAME_INPUT, timeoutSec = 8)
    }

    fun openEntrySwitchMenu(firearmName: String) {
        val tag = E2eTags.sessionEntrySwitchBtn(firearmName)
        val el = scrollToTag(tag)
        val winHeight = driver.manage().window().size.height
        if (el.rect.y > (winHeight * 0.72).toInt()) {
            swipeUpSmall()
            Thread.sleep(200)
        }
        waitTag(tag, timeoutSec = 8).click()
    }

    fun isEntrySwitchOptionVisible(firearmName: String, timeoutSec: Long = 2): Boolean =
        isTagVisible(E2eTags.sessionEntrySwitchOption(firearmName), timeoutSec)

    fun tapEntrySwitchOption(firearmName: String) {
        tapTag(E2eTags.sessionEntrySwitchOption(firearmName), timeoutSec = 8)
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
