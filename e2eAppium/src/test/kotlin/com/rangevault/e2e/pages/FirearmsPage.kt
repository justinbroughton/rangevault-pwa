package com.rangevault.e2e.pages

import com.rangevault.e2e.config.TargetPlatform
import io.appium.java_client.AppiumDriver

class FirearmsPage(
    driver: AppiumDriver,
    platform: TargetPlatform
) : BasePage(driver, platform) {

    fun openAddFirearmDialog() {
        tapTag(E2eTags.FIREARM_ADD_BTN)
        waitTag(E2eTags.FIREARM_NICKNAME_INPUT)
    }

    fun addFirearm(
        nickname: String,
        caliber: String = "9mm",
        borrowedOrRented: Boolean = false
    ) {
        openAddFirearmDialog()
        typeIntoTag(E2eTags.FIREARM_NICKNAME_INPUT, nickname)
        typeIntoTag(E2eTags.FIREARM_CALIBER_INPUT, caliber)
        if (borrowedOrRented) {
            scrollToTag(E2eTags.FIREARM_BORROWED_SWITCH).click()
        }
        tapTag(E2eTags.FIREARM_SAVE_BTN)
        waitVisible(byTextContains(nickname), timeoutSec = 12)
    }

    fun hasFirearm(nickname: String): Boolean =
        runCatching { scrollToText(nickname, timeoutSec = 8); true }.getOrDefault(false)
}
