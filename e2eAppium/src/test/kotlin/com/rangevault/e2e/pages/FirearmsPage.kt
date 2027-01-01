package com.rangevault.e2e.pages

import com.rangevault.e2e.config.TargetPlatform
import io.appium.java_client.AppiumDriver

class FirearmsPage(
    driver: AppiumDriver,
    platform: TargetPlatform
) : BasePage(driver, platform) {

    fun openAddFirearmDialog() {
        if (!isTagVisible(E2eTags.FIREARM_ADD_BTN, timeoutSec = 1)) {
            val maxSwipes = if (platform == TargetPlatform.ANDROID) 28 else 10
            repeat(maxSwipes) {
                if (isTagVisible(E2eTags.FIREARM_ADD_BTN, timeoutSec = 1)) return@repeat
                swipeVertical(startRatio = 0.24, endRatio = 0.80, durationMs = 260)
                Thread.sleep(90)
            }
        }
        tapTag(E2eTags.FIREARM_ADD_BTN)
        waitTag(E2eTags.FIREARM_NICKNAME_INPUT)
    }

    private fun setFirearmCaliber(caliber: String) {
        if (caliber.equals("9mm", ignoreCase = true)) return
        tapTag(E2eTags.FIREARM_CALIBER_INPUT)
        if (isVisible(byExactText(caliber), timeoutSec = 3)) {
            waitVisible(byExactText(caliber), timeoutSec = 4).click()
            return
        }
        val otherTag = "${E2eTags.FIREARM_CALIBER_INPUT}_other"
        if (isTagVisible(otherTag, timeoutSec = 3)) {
            tapTag(otherTag)
        }
        typeIntoTag(E2eTags.FIREARM_CALIBER_INPUT, caliber)
    }

    fun addFirearm(
        nickname: String,
        caliber: String = "9mm",
        borrowedOrRented: Boolean = false,
        setAsDefault: Boolean = false,
        firearmType: String? = null
    ) {
        openAddFirearmDialog()
        if (firearmType != null) {
            tapTag(E2eTags.firearmTypeChip(firearmType))
        }
        typeIntoTag(E2eTags.FIREARM_NICKNAME_INPUT, nickname)
        Thread.sleep(250)
        val skipCaliber = (firearmType == "RIFLE" && caliber.equals("5.56 / .223", ignoreCase = true)) ||
            (firearmType == "SHOTGUN" && caliber.equals("12 ga", ignoreCase = true))
        if (!skipCaliber) {
            setFirearmCaliber(caliber)
        }
        if (borrowedOrRented) {
            hideKeyboardSafe()
            scrollToTag(E2eTags.FIREARM_BORROWED_SWITCH).click()
        }
        if (setAsDefault) {
            hideKeyboardSafe()
            scrollToTag(E2eTags.FIREARM_DEFAULT_SWITCH).click()
            hideKeyboardSafe()
        }
        hideKeyboardSafe()
        tapTag(E2eTags.FIREARM_SAVE_BTN)
        // Wait for dialog to close cleanly before checking the list
        val closeDeadline = System.currentTimeMillis() + 6_000L
        while (System.currentTimeMillis() < closeDeadline && isTagVisible(E2eTags.FIREARM_SAVE_BTN, timeoutSec = 1)) {
            Thread.sleep(200)
        }
        waitTag(E2eTags.FIREARM_ADD_BTN, timeoutSec = 12)
        Thread.sleep(300)
        if (!isVisible(byExactText(nickname), timeoutSec = 2)) {
            scrollToExactText(nickname, timeoutSec = 12)
        }
    }

    fun hasFirearm(nickname: String): Boolean =
        runCatching { scrollToExactText(nickname, timeoutSec = 10); true }.getOrDefault(false)

    fun ensureDefault(nickname: String) {
        val tag = E2eTags.firearmSetDefaultButton(nickname)
        if (!isTagVisible(tag, timeoutSec = 2)) {
            swipeUpSmall()
            Thread.sleep(200)
            if (!isTagVisible(tag, timeoutSec = 2)) return
        }
        val el = waitTag(tag, timeoutSec = 6)
        val winHeight = driver.manage().window().size.height
        if (el.rect.y > (winHeight * 0.72).toInt()) {
            swipeUpSmall()
            Thread.sleep(200)
        }
        if (isTagVisible(tag, timeoutSec = 2)) {
            waitTag(tag, timeoutSec = 6).click()
            // Wait until Set Default disappears (meaning firearm is now marked DEFAULT)
            val deadline = System.currentTimeMillis() + 5_000L
            while (System.currentTimeMillis() < deadline && isTagVisible(tag, timeoutSec = 1)) {
                Thread.sleep(200)
            }
        }
    }

    fun openMaintenanceFor(nickname: String) {
        val tag = E2eTags.firearmMaintButton(nickname)
        val el = scrollToTag(tag, timeoutSec = 12)
        Thread.sleep(250)
        val winHeight = driver.manage().window().size.height
        if (el.rect.y > (winHeight * 0.72).toInt()) {
            swipeUpSmall()
            Thread.sleep(250)
        }
        waitTag(tag, timeoutSec = 8).click()
        if (!isTagVisible(E2eTags.FIREARM_MAINT_RECORD_BTN, timeoutSec = 3)) {
            waitTag(tag, timeoutSec = 5).click()
        }
        waitTag(E2eTags.FIREARM_MAINT_RECORD_BTN, timeoutSec = 10)
    }

    private fun setMaintenanceProducts(products: String) {
        tapTag(E2eTags.FIREARM_MAINT_PRODUCTS_INPUT)
        val otherTag = "${E2eTags.FIREARM_MAINT_PRODUCTS_INPUT}_other"
        if (isTagVisible(otherTag, timeoutSec = 3)) {
            tapTag(otherTag)
        }
        typeIntoTag(E2eTags.FIREARM_MAINT_PRODUCTS_INPUT, products)
    }

    fun recordCleaning(productsUsed: String, notes: String) {
        setMaintenanceProducts(productsUsed)
        typeIntoTag(E2eTags.FIREARM_MAINT_NOTES_INPUT, notes)
        scrollToTag(E2eTags.FIREARM_MAINT_RECORD_BTN).click()
        // Wait for history to show the recorded log (scroll inside dialog if keyboard hides it), then close
        scrollToText(productsUsed, timeoutSec = 10)
        tapTag(E2eTags.FIREARM_MAINT_DONE_BTN)
    }

    fun editFirstMaintenance(newProductsUsed: String) {
        scrollToTag(E2eTags.firearmMaintEditButton(0), timeoutSec = 10).click()
        setMaintenanceProducts(newProductsUsed)
        scrollToTag(E2eTags.FIREARM_MAINT_RECORD_BTN).click()
        scrollToText(newProductsUsed, timeoutSec = 10)
    }

    fun deleteFirstMaintenanceAndClose() {
        scrollToTag(E2eTags.firearmMaintDeleteButton(0), timeoutSec = 10).click()
        waitTag(E2eTags.FIREARM_MAINT_DELETE_CONFIRM_BTN, timeoutSec = 6).click()
        Thread.sleep(300)
        tapTag(E2eTags.FIREARM_MAINT_DONE_BTN)
    }
}
