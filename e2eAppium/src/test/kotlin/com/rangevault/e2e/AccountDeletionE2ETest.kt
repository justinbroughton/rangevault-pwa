package com.rangevault.e2e

import com.rangevault.e2e.config.AuthMode
import com.rangevault.e2e.pages.E2eTags
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test

/**
 * Opt-in destructive E2E test for the mandatory App Store / Google Play
 * "Delete Account & All Data" flow.
 *
 * Excluded from standard `./gradlew :e2eAppium:test`.
 * Run explicitly via: `./gradlew :e2eAppium:destructiveTest`
 */
@Tag("destructive")
class AccountDeletionE2ETest : BaseAppiumTest() {

    @Test
    fun `delete account double confirmation permanently removes dedicated test account`() {
        assumeTrue(
            config.authMode == AuthMode.GOOGLE && config.testEmail.contains("appium", ignoreCase = true),
            "Refusing to run destructive Delete Account test unless authMode=google and testEmail is a dedicated test account."
        )

        authPage.ensureSignedIn(config)
        shellPage.openDataSettings()
        dataSettingsPage.deleteAccountAndConfirm()

        // Account deletion should return cleanly to the Sign-In screen
        assertTrue(
            authPage.isOnAuthScreen(timeoutSec = 25),
            "Expected app to sign out and return to AuthScreen after deleting account."
        )
        assertTrue(
            authPage.isTagVisible(E2eTags.AUTH_GOOGLE_BTN, timeoutSec = 5),
            "Expected Continue with Google button on AuthScreen after deletion."
        )
    }
}
