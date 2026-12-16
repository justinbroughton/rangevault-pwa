package com.rangevault.e2e.pages

import com.rangevault.e2e.config.TargetPlatform
import io.appium.java_client.AppiumDriver

class DataSettingsPage(
    driver: AppiumDriver,
    platform: TargetPlatform
) : BasePage(driver, platform) {

    fun selectSpanish() = tapTag(E2eTags.LANG_ES)
    fun selectEnglish() = tapTag(E2eTags.LANG_EN)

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

    fun deleteAccountAndConfirm() {
        scrollToTag(E2eTags.DATA_DELETE_ACCOUNT_BTN).click()
        waitTag(E2eTags.DELETE_CONFIRM_CHECKBOX).click()
        typeIntoTag(E2eTags.DELETE_CONFIRM_INPUT, "DELETE")
        tapTag(E2eTags.DELETE_CONFIRM_BTN)
    }
}
