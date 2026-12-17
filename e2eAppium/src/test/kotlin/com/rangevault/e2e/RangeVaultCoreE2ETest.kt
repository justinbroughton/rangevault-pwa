package com.rangevault.e2e

import com.rangevault.e2e.pages.E2eTags
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.MethodOrderer
import org.junit.jupiter.api.Order
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestMethodOrder

@TestMethodOrder(MethodOrderer.OrderAnnotation::class)
class RangeVaultCoreE2ETest : BaseAppiumTest() {

    private val runTag = (System.currentTimeMillis() % 100000).toString()

    @Test
    @Order(1)
    fun `01 auth screen shows legal links and signs into test account`() {
        if (authPage.isOnAuthScreen(timeoutSec = 5)) {
            authPage.verifyLegalLinksVisible()
        }
        authPage.ensureSignedIn(config)
        assertTrue(shellPage.isTagVisible(E2eTags.NAV_DASHBOARD, timeoutSec = 10))
    }

    @Test
    @Order(2)
    fun `02 firearms tab adds owned and rented-borrowed firearms`() {
        authPage.ensureSignedIn(config)
        shellPage.openFirearms()

        val ownedName = "E2E Glock 19 $runTag"
        val rentedName = "E2E Rental P365 $runTag"

        firearmsPage.addFirearm(nickname = ownedName, caliber = "9mm", borrowedOrRented = false)
        assertTrue(firearmsPage.hasFirearm(ownedName), "Expected newly added owned firearm '$ownedName' to appear.")

        firearmsPage.addFirearm(nickname = rentedName, caliber = "9mm", borrowedOrRented = true)
        assertTrue(firearmsPage.hasFirearm(rentedName), "Expected rented/borrowed firearm '$rentedName' to appear.")
        assertTrue(
            firearmsPage.isTextVisible("RENTED / BORROWED", timeoutSec = 5) ||
                firearmsPage.isTextVisible("RENTADA / PRESTADA", timeoutSec = 2),
            "Expected RENTED / BORROWED badge on borrowed firearm card."
        )
    }

    @Test
    @Order(3)
    fun `03 ranges tab displays Home dry-fire location and saves new range`() {
        authPage.ensureSignedIn(config)
        shellPage.openRanges()

        assertTrue(rangesPage.hasHomeLocation(), "Expected special Home dry-fire location card on Ranges tab.")

        val rangeName = "E2E Test Range $runTag"
        rangesPage.addRange(name = rangeName, notes = "Automated Appium test range")
        assertTrue(rangesPage.hasRange(rangeName), "Expected newly added range '$rangeName' to appear.")
    }

    @Test
    @Order(4)
    fun `04 session logger guards unsaved changes on close and saves session`() {
        authPage.ensureSignedIn(config)
        shellPage.openDashboard()

        // 1. Opening and immediately closing with no edits must NOT show unsaved prompt
        shellPage.openNewSessionLogger()
        sessionLoggerPage.waitOpen()
        sessionLoggerPage.tapClose()
        assertFalse(
            sessionLoggerPage.isUnsavedPromptVisible(),
            "Clean unmodified Log Session should close without prompting."
        )
        assertTrue(shellPage.isTagVisible(E2eTags.NAV_DASHBOARD, timeoutSec = 6))

        // 2. Entering data then tapping X MUST ask to Save / Discard / Keep Editing
        shellPage.openNewSessionLogger()
        sessionLoggerPage.waitOpen()
        sessionLoggerPage.setNotes("Unsaved note $runTag")
        sessionLoggerPage.tapClose()
        assertTrue(
            sessionLoggerPage.isUnsavedPromptVisible(),
            "Closing Log Session with unsaved notes should show Save/Discard confirmation."
        )

        // Keep Editing keeps us on Session Logger
        sessionLoggerPage.tapUnsavedKeepEditing()
        assertTrue(sessionLoggerPage.isTagVisible(E2eTags.SESSION_SAVE_BTN, timeoutSec = 5))

        // Tapping X -> Discard closes cleanly back to Dashboard
        sessionLoggerPage.tapClose()
        assertTrue(sessionLoggerPage.isUnsavedPromptVisible())
        sessionLoggerPage.tapUnsavedDiscard()
        assertTrue(shellPage.isTagVisible(E2eTags.NAV_DASHBOARD, timeoutSec = 8))

        // 3. Logging a Dry Fire session locks to Home and saves cleanly
        val savedNote = "Saved E2E dry fire $runTag"
        shellPage.openNewSessionLogger()
        sessionLoggerPage.waitOpen()
        sessionLoggerPage.selectDryFire()
        sessionLoggerPage.setDurationMinutes("15")
        sessionLoggerPage.setNotes(savedNote)
        sessionLoggerPage.tapSave()

        assertTrue(shellPage.isTagVisible(E2eTags.NAV_DASHBOARD, timeoutSec = 10))
        val sessionVisible = runCatching {
            shellPage.scrollToText(savedNote, timeoutSec = 10)
            true
        }.getOrDefault(false)
        assertTrue(
            sessionVisible,
            "Expected newly saved session note '$savedNote' on Dashboard."
        )
    }

    @Test
    @Order(5)
    fun `05 dry fire par timer shows safety notice, gates first start, and runs rep`() {
        authPage.ensureSignedIn(config)
        shellPage.openDashboard()
        shellPage.openDryFireTimerFromDashboard()

        dryFireTimerPage.waitOpen()
        assertTrue(
            dryFireTimerPage.isSafetyBannerVisible(),
            "Expected persistent Dry-Fire Safety Check banner."
        )

        // Toggle mic OFF so the test does not depend on room acoustics
        dryFireTimerPage.toggleMicDetection()

        // First Start triggers 3-point Safety Confirmation dialog
        dryFireTimerPage.tapStart()
        assertTrue(
            dryFireTimerPage.isSafetyDialogVisible(),
            "Expected pre-start Dry-Fire Safety Confirmation dialog on first start."
        )
        dryFireTimerPage.confirmSafetyDialog()

        // Wait for Standby -> GO and stop first rep manually, then end & close
        dryFireTimerPage.waitForRunningAndStopRep()
        dryFireTimerPage.tapEndString()
        dryFireTimerPage.close()

        assertTrue(shellPage.isTagVisible(E2eTags.NAV_DASHBOARD, timeoutSec = 8))
    }

    @Test
    @Order(6)
    fun `06 data tab toggles Spanish localization, shooter handedness, and shows legal buttons`() {
        authPage.ensureSignedIn(config)
        shellPage.openDataSettings()

        // Switch to Spanish & verify localized label
        dataSettingsPage.selectSpanish()
        assertTrue(
            dataSettingsPage.isTextVisible("Idioma", timeoutSec = 5),
            "Expected Spanish localization after tapping Español."
        )

        // Switch back to English so subsequent runs stay predictable
        dataSettingsPage.selectEnglish()
        assertTrue(
            dataSettingsPage.isTextVisible("Language", timeoutSec = 5),
            "Expected English localization after tapping English."
        )

        // Toggle Left-Handed -> Right-Handed
        dataSettingsPage.selectLeftHanded()
        dataSettingsPage.selectRightHanded()

        // Verify Privacy Policy & Support buttons are present
        dataSettingsPage.verifyPrivacyAndSupportButtonsVisible()
    }
}
