package com.rangevault.e2e.pages

import com.rangevault.e2e.config.TargetPlatform
import io.appium.java_client.AppiumDriver

class DataSettingsPage(
    driver: AppiumDriver,
    platform: TargetPlatform
) : BasePage(driver, platform) {

    fun selectDevLanguage(code: String): Boolean {
        val dropdown = runCatching { scrollToTag(E2eTags.DEV_LANGUAGE_DROPDOWN, timeoutSec = 10) }.getOrNull()
            ?: return false
        dropdown.click()
        waitTag(E2eTags.devLanguageOption(code), timeoutSec = 6).click()
        Thread.sleep(300)
        return true
    }

    fun selectUnitsAuto() {
        scrollToTag(E2eTags.UNITS_AUTO, timeoutSec = 8).click()
        Thread.sleep(250)
    }

    fun selectUnitsImperial() {
        scrollToTag(E2eTags.UNITS_IMPERIAL, timeoutSec = 8).click()
        Thread.sleep(250)
    }

    fun selectUnitsMetric() {
        scrollToTag(E2eTags.UNITS_METRIC, timeoutSec = 8).click()
        Thread.sleep(250)
    }

    fun selectLeftHanded() {
        scrollToTag(E2eTags.HAND_LEFT).click()
    }

    fun selectRightHanded() {
        scrollToTag(E2eTags.HAND_RIGHT).click()
    }

    fun verifyPrivacyAndSupportButtonsVisible() {
        scrollToTag(E2eTags.DATA_PRIVACY_BTN)
        scrollToTag(E2eTags.DATA_SUPPORT_BTN)
    }

    fun seed200MultiYearSessions(): Boolean {
        val btn = runCatching { scrollToTag(E2eTags.DATA_SEED_200_SESSIONS_BTN, timeoutSec = 10) }.getOrNull()
            ?: return false
        btn.click()
        Thread.sleep(500)
        return true
    }

    fun toggleSimulateFreeTier(): Boolean {
        val sw = runCatching { scrollToTag(E2eTags.DATA_SIMULATE_FREE_SWITCH, timeoutSec = 10) }.getOrNull()
            ?: return false
        sw.click()
        Thread.sleep(350)
        return true
    }

    fun isCsvImportProLocked(): Boolean {
        scrollToTop()
        return runCatching { scrollToTag(E2eTags.DATA_PRO_IMPORT_BTN, timeoutSec = 8); true }.getOrDefault(false)
    }

    fun isCsvImportAvailable(): Boolean {
        scrollToTop()
        return runCatching { scrollToTag(E2eTags.DATA_CSV_SELECT_BTN, timeoutSec = 10); true }.getOrDefault(false)
    }

    fun exitSandboxIfActive() {
        val btn = runCatching { scrollToTag(E2eTags.DATA_EXIT_SANDBOX_BTN, timeoutSec = 4) }.getOrNull()
        btn?.click()
        if (btn != null) Thread.sleep(500)
    }

    fun tapDemoPartnerCard(): Boolean {
        val btn = runCatching { scrollToTag(E2eTags.DATA_DEMO_PARTNER_BTN, timeoutSec = 10) }.getOrNull()
            ?: return false
        btn.click()
        Thread.sleep(350)
        return true
    }

    fun deleteAccountAndConfirm() {
        scrollToTag(E2eTags.DATA_DELETE_ACCOUNT_BTN).click()
        waitTag(E2eTags.DELETE_CONFIRM_CHECKBOX).click()
        typeIntoTag(E2eTags.DELETE_CONFIRM_INPUT, "DELETE")
        tapTag(E2eTags.DELETE_CONFIRM_BTN)
    }

    fun close() {
        tapTag(E2eTags.SETTINGS_CLOSE_BTN)
        waitTag(E2eTags.NAV_DASHBOARD, timeoutSec = 8)
    }

    fun closeIfOpen() {
        if (isTagVisible(E2eTags.SETTINGS_CLOSE_BTN, timeoutSec = 2)) {
            close()
        }
    }
}
