package com.rangevault.e2e.pages

import com.rangevault.e2e.config.TargetPlatform
import io.appium.java_client.AppiumDriver
import io.appium.java_client.ios.IOSDriver

class DryFireTimerPage(
    driver: AppiumDriver,
    platform: TargetPlatform
) : BasePage(driver, platform) {

    fun waitOpen() {
        waitTag(E2eTags.DRY_FIRE_START_BTN)
    }

    fun isSafetyBannerVisible(): Boolean =
        isTagVisible(E2eTags.DRY_FIRE_SAFETY_BANNER, timeoutSec = 8) ||
            isTextVisible("DRY-FIRE SAFETY CHECK", timeoutSec = 6) ||
            isTextVisible("SEGURIDAD EN TIRO EN SECO", timeoutSec = 2)

    fun toggleMicDetection() {
        if (!isTagVisible(E2eTags.DRY_FIRE_MIC_SWITCH, timeoutSec = 1)) {
            scrollToTop()
        }
        scrollToTag(E2eTags.DRY_FIRE_MIC_SWITCH).click()
    }

    fun selectMicClickMode() {
        scrollToTag(E2eTags.DRY_FIRE_MODE_MIC_CLICK).click()
    }

    fun expandMicTuning() {
        if (!isTagVisible(E2eTags.DRY_FIRE_MODE_STANDARD, timeoutSec = 1) &&
            !isTagVisible(E2eTags.DRY_FIRE_REPORT_BTN, timeoutSec = 1)
        ) {
            scrollToTag(E2eTags.DRY_FIRE_MIC_TUNING_TOGGLE, timeoutSec = 8).click()
            Thread.sleep(200)
        }
    }

    fun tapStart() {
        if (!isTagVisible(E2eTags.DRY_FIRE_START_BTN, timeoutSec = 1)) {
            scrollToTop()
        }
        scrollToTag(E2eTags.DRY_FIRE_START_BTN).click()
    }

    fun selectDrillPreset(index: Int) {
        val tag = E2eTags.dryFireDrillPreset(index)
        scrollToTag(tag, timeoutSec = 10).click()
        Thread.sleep(250)
        // Return near the top so timer controls are immediately visible
        scrollToTop()
    }

    fun isSafetyDialogVisible(): Boolean =
        isTagVisible(E2eTags.DRY_FIRE_SAFETY_CONFIRM_BTN, timeoutSec = 5)

    fun confirmSafetyDialog() {
        tapTag(E2eTags.DRY_FIRE_SAFETY_CONFIRM_BTN)
    }

    fun cancelSafetyDialog() {
        tapTag(E2eTags.DRY_FIRE_SAFETY_CANCEL_BTN)
    }

    fun waitForRunningAndStopRep(expectedRepCount: Int = 1) {
        val deadline = System.currentTimeMillis() + 12_000L
        while (System.currentTimeMillis() < deadline) {
            if (isTagVisible(E2eTags.DRY_FIRE_STOP_REP_BTN, timeoutSec = 1)) {
                // On slower cloud emulators, the 1.50s par may elapse between locate and click
                runCatching { waitTag(E2eTags.DRY_FIRE_STOP_REP_BTN, timeoutSec = 1).click() }
                return
            }
            // If the 1.50s par already auto-completed this rep while Appium was polling, we're done!
            if (isTextVisible("Completed Reps ($expectedRepCount)", timeoutSec = 1) ||
                isTextVisible("Repeticiones completadas ($expectedRepCount)", timeoutSec = 1)
            ) {
                return
            }
            Thread.sleep(200)
        }
        // Final attempt / clear failure if neither running nor completed
        runCatching { waitTag(E2eTags.DRY_FIRE_STOP_REP_BTN, timeoutSec = 2).click() }
            .onFailure {
                if (!isTextVisible("Completed Reps ($expectedRepCount)", timeoutSec = 1) &&
                    !isTextVisible("Repeticiones completadas ($expectedRepCount)", timeoutSec = 1)
                ) {
                    throw it
                }
            }
    }

    fun tapSkipRest() {
        if (isTagVisible(E2eTags.DRY_FIRE_SKIP_REST_BTN, timeoutSec = 3)) {
            runCatching { waitTag(E2eTags.DRY_FIRE_SKIP_REST_BTN, timeoutSec = 1).click() }
            Thread.sleep(200)
        }
    }

    fun tapEndString() {
        val deadline = System.currentTimeMillis() + 10_000L
        while (System.currentTimeMillis() < deadline) {
            if (isTagVisible(E2eTags.DRY_FIRE_START_BTN, timeoutSec = 1)) {
                return
            }
            if (isTagVisible(E2eTags.DRY_FIRE_END_BTN, timeoutSec = 2)) {
                runCatching { waitTag(E2eTags.DRY_FIRE_END_BTN, timeoutSec = 1).click() }
                Thread.sleep(350)
                if (isTagVisible(E2eTags.DRY_FIRE_START_BTN, timeoutSec = 2)) {
                    return
                }
            } else {
                Thread.sleep(200)
            }
        }
        // Final check: ensure timer actually exited RUNNING/REST/STANDBY (on iOS REST->IDLE can flip right as End disappears)
        val finalDeadline = System.currentTimeMillis() + 8_000L
        while (System.currentTimeMillis() < finalDeadline) {
            if (isTagVisible(E2eTags.DRY_FIRE_START_BTN, timeoutSec = 1)) return
            val tapped = runCatching {
                val btn = driver.findElements(byTag(E2eTags.DRY_FIRE_END_BTN)).firstOrNull { it.isDisplayed }
                if (btn != null) {
                    btn.click()
                    true
                } else false
            }.getOrDefault(false)
            if (tapped) Thread.sleep(350) else Thread.sleep(200)
        }
    }

    fun readCompletedRepsCount(timeoutSec: Long = 5): Int {
        val deadline = System.currentTimeMillis() + (timeoutSec * 1000L)
        while (System.currentTimeMillis() < deadline) {
            val el = runCatching {
                driver.findElements(byTextContains("Completed Reps (")).firstOrNull { it.isDisplayed }
                    ?: driver.findElements(byTextContains("Repeticiones completadas (")).firstOrNull { it.isDisplayed }
            }.getOrNull()
            if (el != null) {
                val txt = listOfNotNull(
                    runCatching { el.text }.getOrNull(),
                    runCatching { el.getAttribute("label") }.getOrNull(),
                    runCatching { el.getAttribute("value") }.getOrNull()
                ).firstOrNull { it.isNotBlank() }.orEmpty()
                val n = Regex("""\((\d+)\)""").find(txt)?.groupValues?.getOrNull(1)?.toIntOrNull()
                if (n != null) return n
            }
            Thread.sleep(150)
        }
        return 0
    }

    fun tapRepChip(index: Int) {
        val tag = E2eTags.dryFireRepChip(index)
        val el = if (isTagVisible(tag, timeoutSec = 2)) waitTag(tag, timeoutSec = 4) else scrollToTag(tag, timeoutSec = 8)
        el.click()
        Thread.sleep(250)
    }

    fun tapSaveString() {
        val el = if (isTagVisible(E2eTags.DRY_FIRE_SAVE_STRING_BTN, timeoutSec = 2)) {
            waitTag(E2eTags.DRY_FIRE_SAVE_STRING_BTN, timeoutSec = 5)
        } else {
            scrollToTag(E2eTags.DRY_FIRE_SAVE_STRING_BTN, timeoutSec = 8)
        }
        el.click()
        Thread.sleep(300)
    }

    fun tapDiscardString() {
        val el = if (isTagVisible(E2eTags.DRY_FIRE_DISCARD_STRING_BTN, timeoutSec = 2)) {
            waitTag(E2eTags.DRY_FIRE_DISCARD_STRING_BTN, timeoutSec = 5)
        } else {
            scrollToTag(E2eTags.DRY_FIRE_DISCARD_STRING_BTN, timeoutSec = 8)
        }
        el.click()
        Thread.sleep(300)
    }

    fun isSavedStringsCardVisible(): Boolean =
        isTagVisible(E2eTags.DRY_FIRE_SAVED_STRINGS_CARD, timeoutSec = 4) ||
            runCatching { scrollToTag(E2eTags.DRY_FIRE_SAVED_STRINGS_CARD, timeoutSec = 4); true }.getOrDefault(false)

    fun isSavedStringsCountVisible(count: Int): Boolean {
        val en = "Saved Strings ($count)"
        val es = "Series guardadas ($count)"
        if (isTextVisible(en, timeoutSec = 2) || isTextVisible(es, timeoutSec = 1)) return true
        // Scroll to the Saved Strings card if it sits below the fold (e.g. after Discard on iOS)
        runCatching { scrollToTag(E2eTags.DRY_FIRE_SAVED_STRINGS_CARD, timeoutSec = 4) }
        if (isTextVisible(en, timeoutSec = 3) || isTextVisible(es, timeoutSec = 2)) return true
        return runCatching { scrollToText(en, timeoutSec = 3); true }.getOrDefault(false)
    }

    fun removeSavedStringAt(index: Int) {
        val tag = E2eTags.dryFireSavedStringRemove(index)
        val el = if (isTagVisible(tag, timeoutSec = 2)) waitTag(tag, timeoutSec = 4) else scrollToTag(tag, timeoutSec = 8)
        el.click()
        Thread.sleep(300)
    }

    fun isCloseGuardDialogVisible(): Boolean =
        isTagVisible(E2eTags.DRY_FIRE_CLOSE_SAVE_BTN, timeoutSec = 5) &&
            isTagVisible(E2eTags.DRY_FIRE_CLOSE_STAY_BTN, timeoutSec = 3)

    fun tapCloseGuardStay() {
        tapTag(E2eTags.DRY_FIRE_CLOSE_STAY_BTN)
        Thread.sleep(250)
    }

    fun tapCloseGuardSaveAndClose() {
        tapTag(E2eTags.DRY_FIRE_CLOSE_SAVE_BTN)
    }

    fun tapSaveToSession() {
        val btn = if (isTagVisible(E2eTags.DRY_FIRE_SAVE_SESSION_BTN, timeoutSec = 2)) {
            waitTag(E2eTags.DRY_FIRE_SAVE_SESSION_BTN, timeoutSec = 5)
        } else {
            scrollToTag(E2eTags.DRY_FIRE_SAVE_SESSION_BTN, timeoutSec = 10)
        }
        btn.click()
    }

    fun close() {
        tapTag(E2eTags.DRY_FIRE_CLOSE_BTN)
    }

    fun isTopFirearmSelectorVisible(): Boolean =
        isTagVisible(E2eTags.DRY_FIRE_FIREARM_SELECTOR, timeoutSec = 5)

    fun selectTopFirearm(firearmName: String) {
        tapTag(E2eTags.DRY_FIRE_FIREARM_SELECTOR, timeoutSec = 8)
        val optTag = E2eTags.dryFireFirearmOption(firearmName)
        var el = if (isTagVisible(optTag, timeoutSec = 2)) waitTag(optTag, timeoutSec = 4) else scrollToTag(optTag, timeoutSec = 10)
        val screenH = runCatching { driver.manage().window().size.height }.getOrDefault(0)
        val rect = runCatching { el.rect }.getOrNull()
        if (screenH > 0 && rect != null && (rect.y + rect.height) > (screenH * 0.82)) {
            runCatching { swipeVertical(startRatio = 0.65, endRatio = 0.35, durationMs = 280, xRatio = 0.35) }
            Thread.sleep(200)
            el = waitTag(optTag, timeoutSec = 6)
        }
        el.click()
        Thread.sleep(200)
    }

    private fun readElementLabel(el: org.openqa.selenium.WebElement): String {
        val primary = runCatching { el.text }.getOrNull().orEmpty().trim()
        if (primary.isNotBlank() && primary != "null") return primary
        if (platform == TargetPlatform.IOS) {
            val lbl = runCatching { el.getAttribute("label") }.getOrNull().orEmpty().trim()
            if (lbl.isNotBlank() && lbl != "null") return lbl
            val valAttr = runCatching { el.getAttribute("value") }.getOrNull().orEmpty().trim()
            if (valAttr.isNotBlank() && valAttr != "null") return valAttr
            return ""
        }
        val desc = runCatching { el.getAttribute("content-desc") }.getOrNull().orEmpty().trim()
        if (desc.isNotBlank() && desc != "null") return desc
        return runCatching {
            el.findElements(org.openqa.selenium.By.xpath(".//android.widget.TextView"))
                .mapNotNull { runCatching { it.text }.getOrNull()?.trim() }
                .filter { it.isNotBlank() && it != "null" }
                .joinToString(" ")
        }.getOrDefault("")
    }

    fun readAutoModeLabel(): String {
        expandMicTuning()
        return readElementLabel(scrollToTag(E2eTags.DRY_FIRE_MODE_AUTO_LABEL, timeoutSec = 6))
    }

    fun readDiagnosticText(timeoutSec: Long = 5): String =
        readElementLabel(waitTag(E2eTags.DRY_FIRE_DIAGNOSTIC_TEXT, timeoutSec = timeoutSec))

    fun waitForDiagnosticContaining(substrings: List<String>, timeoutSec: Long = 6): String {
        val deadline = System.currentTimeMillis() + (timeoutSec * 1000L)
        var last = ""
        var scrolledOnce = false
        while (System.currentTimeMillis() < deadline) {
            val el = runCatching {
                driver.findElements(byTag(E2eTags.DRY_FIRE_DIAGNOSTIC_TEXT)).firstOrNull()
            }.getOrNull()
            if (el != null) {
                last = runCatching { readElementLabel(el) }.getOrDefault("")
                if (substrings.any { last.contains(it, ignoreCase = true) }) {
                    return last
                }
            } else if (!scrolledOnce) {
                // On smaller viewports (e.g. Pixel 6 CI emulator), the guidance text above the slider
                // can push the diagnostic label just below the bottom fold.
                scrolledOnce = true
                runCatching { swipeVertical(startRatio = 0.72, endRatio = 0.42, durationMs = 220) }
                continue
            }
            Thread.sleep(150)
        }
        return last
    }

    fun waitForRunning(timeoutSec: Long = 10): Boolean =
        isTagVisible(E2eTags.DRY_FIRE_STOP_REP_BTN, timeoutSec = timeoutSec)

    fun readFirstRepChipText(timeoutSec: Long = 5): String =
        readRepChipText(0, timeoutSec)

    fun readRepChipText(index: Int, timeoutSec: Long = 5): String =
        readElementLabel(waitTag(E2eTags.dryFireRepChip(index), timeoutSec = timeoutSec))

    fun enableDebugAudioReplay(androidPackage: String, iosBundleId: String) {
        if (platform == TargetPlatform.ANDROID) {
            val android = driver as? io.appium.java_client.android.AndroidDriver ?: return
            val markerB64 = java.util.Base64.getEncoder().encode("1".toByteArray(Charsets.UTF_8))
            android.pushFile(
                "/sdcard/Android/data/$androidPackage/files/rv_debug_replay_mode",
                markerB64
            )
            Thread.sleep(150)
        }
        // iOS enables replay mode via `-rvDebugAudioReplay` process argument in DriverFactory.
    }

    fun disableDebugAudioReplay(androidPackage: String) {
        if (platform == TargetPlatform.ANDROID) {
            val android = driver as? io.appium.java_client.android.AndroidDriver ?: return
            runCatching {
                val markerB64 = java.util.Base64.getEncoder().encode("1".toByteArray(Charsets.UTF_8))
                android.pushFile(
                    "/sdcard/Android/data/$androidPackage/files/rv_debug_replay_off",
                    markerB64
                )
            }
        }
    }

    fun injectAudioClip(
        resourceName: String,
        androidPackage: String,
        iosBundleId: String,
        onNextParBeep: Boolean = false
    ) {
        // Appium java-client pushFile(String, ByteArray) expects Base64-encoded bytes.
        val b64Bytes = pcmBase64Cache.computeIfAbsent(resourceName) { name ->
            val stream = javaClass.classLoader.getResourceAsStream("dryfire_audio/$name")
                ?: error("Missing dryfire_audio/$name in test resources")
            java.util.Base64.getEncoder().encode(stream.use { it.readBytes() })
        }
        val targetName = if (onNextParBeep) "rv_debug_inject_par.pcm" else "rv_debug_inject.pcm"
        when (platform) {
            TargetPlatform.ANDROID -> {
                val android = driver as? io.appium.java_client.android.AndroidDriver
                    ?: error("Expected AndroidDriver for Android audio injection")
                android.pushFile("/sdcard/Android/data/$androidPackage/files/$targetName", b64Bytes)
            }
            TargetPlatform.IOS -> {
                val ios = driver as? IOSDriver
                    ?: error("Expected IOSDriver for iOS audio injection")
                ios.pushFile("@$iosBundleId:data/Documents/$targetName", b64Bytes)
            }
        }
    }

    fun selectModeStandard() {
        expandMicTuning()
        scrollToTag(E2eTags.DRY_FIRE_MODE_STANDARD, timeoutSec = 6).click()
        Thread.sleep(150)
    }

    fun selectModeQuiet() {
        expandMicTuning()
        scrollToTag(E2eTags.DRY_FIRE_MODE_QUIET, timeoutSec = 6).click()
        Thread.sleep(150)
    }

    fun selectLockoutChip(tag: String) {
        val el = if (isTagVisible(tag, timeoutSec = 2)) waitTag(tag, timeoutSec = 4) else scrollToTag(tag, timeoutSec = 8)
        el.click()
        Thread.sleep(200)
    }

    /**
     * On iOS, starting the Dry-Fire mic listener requests Microphone permission asynchronously via
     * AVAudioEngine/AVAudioSession. With autoAcceptAlerts=false in CI, accept the SpringBoard
     * prompt so it cannot block subsequent taps.
     */
    fun acceptIosMicrophoneAlertIfPresent(maxWaitMs: Long = 1500) {
        if (platform != TargetPlatform.IOS) return
        val ios = driver as? IOSDriver ?: return
        val deadline = System.currentTimeMillis() + maxWaitMs
        do {
            val accepted = runCatching {
                ios.executeScript("mobile: alert", mapOf("action" to "accept"))
                true
            }.getOrDefault(false)
            if (accepted) {
                Thread.sleep(250)
                return
            }
            if (System.currentTimeMillis() + 250 < deadline) {
                Thread.sleep(250)
            } else {
                break
            }
        } while (System.currentTimeMillis() < deadline)
    }

    companion object {
        private val pcmBase64Cache = java.util.concurrent.ConcurrentHashMap<String, ByteArray>()
    }
}
