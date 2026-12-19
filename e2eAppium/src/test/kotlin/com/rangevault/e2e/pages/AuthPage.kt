package com.rangevault.e2e.pages

import com.rangevault.e2e.config.AuthMode
import com.rangevault.e2e.config.TargetPlatform
import com.rangevault.e2e.config.TestConfig
import io.appium.java_client.AppiumDriver

class AuthPage(
    driver: AppiumDriver,
    platform: TargetPlatform
) : BasePage(driver, platform) {

    fun isOnAuthScreen(timeoutSec: Long = 5): Boolean =
        isTagVisible(E2eTags.AUTH_DEMO_BTN, timeoutSec) || isTagVisible(E2eTags.AUTH_GOOGLE_BTN, 2)

    fun ensureSignedIn(config: TestConfig) {
        // Already on main shell?
        if (isTagVisible(E2eTags.NAV_DASHBOARD, timeoutSec = 4)) return

        when (config.authMode) {
            AuthMode.DEMO -> signInDemoMode()
            AuthMode.GOOGLE -> {
                require(config.testEmail.isNotBlank()) {
                    "Set testEmail in e2eAppium/local-test.properties (or RV_TEST_EMAIL env var) for authMode=google."
                }
                signInWithGoogleAccount(config.testEmail)
            }
        }
        waitTag(E2eTags.NAV_DASHBOARD, timeoutSec = 25)
    }

    fun signInDemoMode() {
        tapTag(E2eTags.AUTH_DEMO_BTN)
        if (!isTagVisible(E2eTags.NAV_DASHBOARD, timeoutSec = 8)) {
            if (isTagVisible(E2eTags.AUTH_DEMO_BTN, timeoutSec = 2)) {
                tapTag(E2eTags.AUTH_DEMO_BTN)
            }
        }
        waitTag(E2eTags.NAV_DASHBOARD, timeoutSec = 15)
    }

    fun signInWithGoogleAccount(email: String) {
        tapTag(E2eTags.AUTH_GOOGLE_BTN)
        // Android Credential Manager / Google Sign-In picker shows the account email row
        val emailLocator = byTextContains(email)
        if (isVisible(emailLocator, timeoutSec = 12)) {
            waitVisible(emailLocator, timeoutSec = 5).click()
        }
        // Handle optional one-tap Google confirmation ("Continue as ...") if shown on first sign-in
        if (!isTagVisible(E2eTags.NAV_DASHBOARD, timeoutSec = 4)) {
            val continueBtn = byTextContains("Continue")
            if (isVisible(continueBtn, timeoutSec = 4)) {
                runCatching { waitVisible(continueBtn, timeoutSec = 2).click() }
            }
        }
        waitTag(E2eTags.NAV_DASHBOARD, timeoutSec = 25)
    }

    fun verifyLegalLinksVisible() {
        scrollToTag(E2eTags.AUTH_PRIVACY_BTN)
        waitTag(E2eTags.AUTH_SUPPORT_BTN)
    }
}
