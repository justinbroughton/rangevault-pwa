package com.rangevault.e2e.pages

import com.rangevault.e2e.config.TargetPlatform
import io.appium.java_client.AppiumDriver

class PaywallPage(
    driver: AppiumDriver,
    platform: TargetPlatform
) : BasePage(driver, platform) {

    fun waitOpen(timeoutSec: Long = 10) {
        waitTag(E2eTags.PAYWALL_CLOSE_BTN, timeoutSec)
        waitTag(E2eTags.PAYWALL_PLAN_ANNUAL, timeoutSec)
    }

    fun selectAnnual() {
        scrollToTag(E2eTags.PAYWALL_PLAN_ANNUAL, timeoutSec = 8).click()
        Thread.sleep(200)
    }

    fun selectMonthly() {
        scrollToTag(E2eTags.PAYWALL_PLAN_MONTHLY, timeoutSec = 8).click()
        Thread.sleep(200)
    }

    fun selectLifetime() {
        scrollToTag(E2eTags.PAYWALL_PLAN_LIFETIME, timeoutSec = 8).click()
        Thread.sleep(200)
    }

    fun verifyPurchaseRestoreAndLegalVisible() {
        scrollToTag(E2eTags.PAYWALL_PURCHASE_BTN, timeoutSec = 8)
        scrollToTag(E2eTags.PAYWALL_RESTORE_BTN, timeoutSec = 8)
        scrollToTag(E2eTags.PAYWALL_PRIVACY_BTN, timeoutSec = 8)
        scrollToTag(E2eTags.PAYWALL_TERMS_BTN, timeoutSec = 8)
    }

    fun close() {
        tapTag(E2eTags.PAYWALL_CLOSE_BTN)
        Thread.sleep(300)
    }
}
