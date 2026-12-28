package com.rangevault.e2e.pages

import com.rangevault.e2e.config.TargetPlatform
import io.appium.java_client.AppiumDriver

class DataSettingsPage(
    driver: AppiumDriver,
    platform: TargetPlatform
) : BasePage(driver, platform) {

    fun selectSpanish() {
        scrollToTag(E2eTags.LANG_ES, timeoutSec = 8).click()
    }

    fun selectEnglish() {
        scrollToTag(E2eTags.LANG_EN, timeoutSec = 8).click()
    }

    fun selectLeftHanded() {
        scrollToTag(E2eTags.HAND_LEFT).click()
    }

    fun selectRightHanded() {
        scrollToTag(E2eTags.HAND_RIGHT).click()
    }

    fun verifyPrivacyAndSupportButtonsVisible() {
        scrollToTag(E2eTags.DATA_PRIVACY_BTN)
        waitTag(E2eTags.DATA_SUPPORT_BTN)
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
