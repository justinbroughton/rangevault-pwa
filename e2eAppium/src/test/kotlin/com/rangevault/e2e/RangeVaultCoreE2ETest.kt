package com.rangevault.e2e

import com.rangevault.e2e.pages.E2eTags
import org.junit.jupiter.api.Assertions.assertEquals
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
    @Order(0)
    fun `00 delete dedicated test account data for clean slate`() {
        org.junit.jupiter.api.Assumptions.assumeTrue(
            config.authMode == com.rangevault.e2e.config.AuthMode.GOOGLE &&
                config.testEmail.contains("appium", ignoreCase = true),
            "Skipping account reset unless authMode=google and testEmail is a dedicated test account."
        )

        authPage.ensureSignedIn(config)
        shellPage.openDataSettings()
        dataSettingsPage.deleteAccountAndConfirm()
        assertTrue(
            authPage.isOnAuthScreen(timeoutSec = 25),
            "Expected app to sign out and return to AuthScreen after deleting test account data."
        )
    }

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

        val revKey = (9_999_999_999L - (System.currentTimeMillis() / 1000L)).toString().padStart(10, '0')
        val ownedName = "00-$revKey Glock 19"
        val rentedName = "00-$revKey Rental P365"

        firearmsPage.addFirearm(nickname = ownedName, caliber = "9mm", borrowedOrRented = false)
        assertTrue(firearmsPage.hasFirearm(ownedName), "Expected newly added owned firearm '$ownedName' to appear.")

        firearmsPage.addFirearm(nickname = rentedName, caliber = "9mm", borrowedOrRented = true)
        assertTrue(firearmsPage.hasFirearm(rentedName), "Expected rented/borrowed firearm '$rentedName' to appear.")
        assertTrue(
            runCatching { firearmsPage.scrollToText("RENTED / BORROWED", timeoutSec = 6); true }.getOrDefault(false) ||
                runCatching { firearmsPage.scrollToText("RENTADA / PRESTADA", timeoutSec = 3); true }.getOrDefault(false),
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
    fun `06 settings switches dev language override, metric units, handedness, and shows legal buttons`() {
        authPage.ensureSignedIn(config)
        shellPage.openDataSettings()

        // Verify Developer Tools Language Override switches cleanly to German and Spanish, then back to Auto
        if (dataSettingsPage.selectDevLanguage("de")) {
            dataSettingsPage.scrollToTop()
            assertTrue(
                dataSettingsPage.isTextVisible("Maßeinheiten", timeoutSec = 5) ||
                    dataSettingsPage.isTextVisible("Schusshand", timeoutSec = 5) ||
                    dataSettingsPage.isTextVisible("Einstellungen", timeoutSec = 5),
                "Expected German localization after selecting Deutsch (de) in Developer Tools."
            )
            dataSettingsPage.selectDevLanguage("es")
            dataSettingsPage.scrollToTop()
            assertTrue(
                dataSettingsPage.isTextVisible("Unidades de medida", timeoutSec = 5) ||
                    dataSettingsPage.isTextVisible("Ajustes", timeoutSec = 5),
                "Expected Spanish localization after selecting Español (es) in Developer Tools."
            )
            dataSettingsPage.selectDevLanguage("auto")
            dataSettingsPage.scrollToTop()
            assertTrue(
                dataSettingsPage.isTextVisible("Measurement Units", timeoutSec = 5) ||
                    dataSettingsPage.isTextVisible("Settings", timeoutSec = 5),
                "Expected English localization after returning to Auto."
            )
        }

        // Toggle Measurement Units Metric -> Auto
        dataSettingsPage.scrollToTop()
        dataSettingsPage.selectUnitsMetric()
        assertTrue(
            dataSettingsPage.isTextVisible("Metric", timeoutSec = 5),
            "Expected Metric option to remain visible after selection."
        )
        dataSettingsPage.selectUnitsAuto()

        // Toggle Left-Handed -> Right-Handed
        dataSettingsPage.selectLeftHanded()
        dataSettingsPage.selectRightHanded()

        // Verify Privacy Policy & Support buttons are present
        dataSettingsPage.verifyPrivacyAndSupportButtonsVisible()

        // Close full-screen Settings and check Ranges displays metric radius when Metric is active
        dataSettingsPage.selectUnitsMetric()
        dataSettingsPage.close()
        shellPage.openRanges()
        assertTrue(
            shellPage.isTextVisible("km", timeoutSec = 6) ||
                shellPage.isTextVisible(" m", timeoutSec = 6),
            "Expected metric distance/radius labels on Ranges tab while Metric units are enabled."
        )
        shellPage.openDataSettings()
        dataSettingsPage.selectUnitsAuto()
        dataSettingsPage.close()

        assertTrue(
            shellPage.isTagVisible(E2eTags.NAV_DASHBOARD, timeoutSec = 8),
            "Expected bottom navigation bar after closing Settings & Data."
        )
    }

    @Test
    @Order(7)
    fun `07 live fire session updates firearm round count, maintenance resets cleaning, and session edits and deletes`() {
        authPage.ensureSignedIn(config)

        // Add a fresh owned firearm prefixed with "0-" (sorts to top of Firearms tab) & mark it default
        val liveGun = "0-E2E LiveGun $runTag"
        shellPage.openFirearms()
        firearmsPage.addFirearm(
            nickname = liveGun,
            caliber = "9mm",
            borrowedOrRented = false,
            setAsDefault = true
        )

        // Log a Live Fire session: 150 rds, and save via the unsaved-changes Save button
        val initialNote = "E2E LiveFire $runTag"
        val editedNote = "E2E LiveFire Edited $runTag"
        shellPage.openDashboard()
        shellPage.openNewSessionLogger()
        sessionLoggerPage.waitOpen()
        sessionLoggerPage.selectLiveFire()
        sessionLoggerPage.setRoundsFired("150")
        assertTrue(
            sessionLoggerPage.readRoundsFired() == "150",
            "Expected rounds fired to update to 150."
        )
        sessionLoggerPage.setNotes(initialNote)

        // Tap X -> Save from the unsaved-changes confirmation dialog
        sessionLoggerPage.tapClose()
        assertTrue(sessionLoggerPage.isUnsavedPromptVisible(), "Expected unsaved changes confirmation dialog.")
        sessionLoggerPage.tapUnsavedSave()
        assertTrue(shellPage.isTagVisible(E2eTags.NAV_DASHBOARD, timeoutSec = 10))
        assertTrue(
            runCatching { shellPage.scrollToText(initialNote, timeoutSec = 10); true }.getOrDefault(false),
            "Expected Live Fire session '$initialNote' saved via prompt to appear on Dashboard."
        )

        // Verify firearm cleaning tracker incremented to 150 / 500 rds, then record Cleaning to reset to 0
        shellPage.openFirearms()
        assertTrue(firearmsPage.hasFirearm(liveGun), "Expected '$liveGun' on Firearms tab.")
        assertTrue(
            runCatching { firearmsPage.scrollToText("150 / 500", timeoutSec = 8); true }.getOrDefault(false),
            "Expected cleaning bar for '$liveGun' to reflect 150 / 500 rds."
        )
        firearmsPage.openMaintenanceFor(liveGun)
        firearmsPage.recordCleaning(productsUsed = "Slip 2000 EWL", notes = "E2E cleaning $runTag")
        assertTrue(
            runCatching { firearmsPage.scrollToText("0 / 500", timeoutSec = 8); true }.getOrDefault(false),
            "Expected cleaning bar to reset to 0 / 500 rds after logging Cleaning."
        )

        // Reopen Maintenance -> Edit the cleaning entry -> Delete it -> verify cleaning bar recalculates back to 150 / 500
        firearmsPage.openMaintenanceFor(liveGun)
        firearmsPage.editFirstMaintenance(newProductsUsed = "Slip 2000 EWL + 725")
        firearmsPage.deleteFirstMaintenanceAndClose()
        assertTrue(
            runCatching { firearmsPage.scrollToText("150 / 500", timeoutSec = 8); true }.getOrDefault(false),
            "Expected cleaning bar to recalculate back to 150 / 500 rds after deleting Cleaning."
        )

        // Open session detail from Dashboard -> Edit -> verify updated note -> Delete -> verify removed
        shellPage.openDashboard()
        shellPage.openSessionDetailByNote(initialNote)
        shellPage.tapDetailEdit()
        sessionLoggerPage.waitOpen()
        sessionLoggerPage.setNotes(editedNote)
        sessionLoggerPage.tapSave()
        assertTrue(shellPage.isTagVisible(E2eTags.NAV_DASHBOARD, timeoutSec = 10))
        assertTrue(
            runCatching { shellPage.scrollToText(editedNote, timeoutSec = 10); true }.getOrDefault(false),
            "Expected edited session note '$editedNote' on Dashboard."
        )

        shellPage.openSessionDetailByNote(editedNote)
        shellPage.tapDetailDelete()
        assertTrue(shellPage.isTagVisible(E2eTags.NAV_DASHBOARD, timeoutSec = 10))
        assertFalse(
            shellPage.isTextVisible(editedNote, timeoutSec = 3),
            "Deleted session '$editedNote' should no longer appear on Dashboard."
        )
    }

    @Test
    @Order(8)
    fun `08 target analyzer auto-detects shots on sample splatterburst photo, supports ruler and manual shot, and saves metrics`() {
        authPage.ensureSignedIn(config)
        val sampleFile = loadTestResource("sample_splatterburst_12in.png")

        val analyzedNote = "E2E Target Analyzed $runTag"
        shellPage.openDashboard()
        shellPage.openNewSessionLogger()
        sessionLoggerPage.waitOpen()
        sessionLoggerPage.selectLiveFire()

        // Attach synthetic 12" Splatterburst photo FIRST (no open keyboard) -> Target Analyzer opens automatically
        sessionLoggerPage.attachSampleTargetPhoto(sampleFile)
        targetAnalyzerPage.waitOpen(timeoutSec = 25)

        // Tap 3 well-separated open points on the right half of the target (clear of the
        // auto-detected low-left yellow splatters so taps always ADD shots rather than selecting an existing one)
        targetAnalyzerPage.tapCanvasRelative(0.62, 0.36)
        Thread.sleep(250)
        targetAnalyzerPage.tapCanvasRelative(0.66, 0.52)
        Thread.sleep(250)
        targetAnalyzerPage.tapCanvasRelative(0.58, 0.66)
        Thread.sleep(300)

        // Scroll down to toolbar and verify shot count >= 3
        val shotCount = targetAnalyzerPage.readMarkedShotCount()
        assertTrue(
            shotCount >= 3,
            "Expected at least 3 marked shots on Target Analyzer (got $shotCount)."
        )

        // Verify 2-Point Ruler calibration mode opens and returns cleanly
        targetAnalyzerPage.openTwoPointRulerMode()
        targetAnalyzerPage.finishTwoPointRulerMode()

        // Save metrics back into Session Logger and verify MOA summary badge
        targetAnalyzerPage.tapSaveMetrics()
        sessionLoggerPage.waitOpen()
        assertTrue(
            runCatching { sessionLoggerPage.scrollToText("MOA", timeoutSec = 8); true }.getOrDefault(false),
            "Expected analyzed target MOA summary inside Session Logger."
        )

        sessionLoggerPage.setNotes(analyzedNote)
        sessionLoggerPage.tapSave()
        assertTrue(shellPage.isTagVisible(E2eTags.NAV_DASHBOARD, timeoutSec = 10))

        // Phase B: Re-open saved session detail and inspect the target to verify lazy photo blob hydration
        shellPage.openSessionDetailByNote(analyzedNote)
        shellPage.tapDetailInspectTarget()
        targetAnalyzerPage.waitReadOnlyOpen()
        assertTrue(
            targetAnalyzerPage.isTagVisible(E2eTags.TARGET_CANVAS, timeoutSec = 10),
            "Expected Target Analyzer canvas to render hydrated lazy photo blob."
        )
        targetAnalyzerPage.tapClose()
        shellPage.tapDetailClose()
    }

    @Test
    @Order(9)
    fun `09 analytics tab displays KPIs, metric switches, and composite POI diagnostic with handedness toggle`() {
        authPage.ensureSignedIn(config)
        shellPage.openAnalytics()
        analyticsPage.waitOpen()

        assertTrue(
            analyticsPage.isKpiStripVisible(),
            "Expected Analytics KPI summary strip after saving analyzed target in Test 08."
        )
        assertTrue(
            analyticsPage.isTextVisible("Best Group PR", timeoutSec = 5) ||
                analyticsPage.isTextVisible("Mejor agrupación", timeoutSec = 2),
            "Expected Best Group PR KPI card on Analytics screen."
        )

        // Toggle MOA -> Inches -> Ring Score % -> MOA
        analyticsPage.selectInchesMetric()
        analyticsPage.selectScoreMetric()
        analyticsPage.selectMoaMetric()

        // Scroll to Composite POI Diagnostic card and toggle Left/Right handedness
        assertTrue(
            analyticsPage.scrollToCompositePoiCard(),
            "Expected Composite POI Diagnostic card on Analytics screen."
        )
        analyticsPage.toggleHandednessOnPoiCard()
    }

    @Test
    @Order(10)
    fun `10 dry fire timer inside session logger attaches drill and 4-second auto-time undo toast reverts duration`() {
        authPage.ensureSignedIn(config)
        shellPage.openDashboard()
        shellPage.openNewSessionLogger()
        sessionLoggerPage.waitOpen()
        sessionLoggerPage.selectDryFire()
        sessionLoggerPage.setDurationMinutes("10")

        // Launch Dry-Fire Par Timer from inside Session Logger and track entry timestamp
        val timerOpenedAtMs = System.currentTimeMillis()
        sessionLoggerPage.openDryFireTimerFromSession()

        // Run & stop 1 rep with mic OFF so the test is acoustics-independent
        dryFireTimerPage.toggleMicDetection()
        dryFireTimerPage.tapStart()
        if (dryFireTimerPage.isSafetyDialogVisible()) {
            dryFireTimerPage.confirmSafetyDialog()
        }
        dryFireTimerPage.waitForRunningAndStopRep()
        dryFireTimerPage.tapEndString()

        // Wait until >= 31.5 seconds have elapsed inside the timer so auto-timing awards 1 minute
        val elapsedMs = System.currentTimeMillis() - timerOpenedAtMs
        val remainingMs = 31_500L - elapsedMs
        if (remainingMs > 0) {
            Thread.sleep(remainingMs)
        }

        // Save drill to this session -> triggers "+1 min" duration update + 4-second Undo toast
        dryFireTimerPage.tapSaveToSession()

        // Verify the 4-second Undo snackbar appears and immediately tap Undo
        val snackMsg = shellPage.waitSnackbarMessage(timeoutSec = 4)
        assertTrue(
            snackMsg.contains("1 minute", ignoreCase = true) || snackMsg.contains("1 minuto", ignoreCase = true),
            "Expected dry-fire time toast to mention 1 minute, got: '$snackMsg'"
        )
        shellPage.tapSnackbarAction(timeoutSec = 3)
        Thread.sleep(300)

        // Verify Undo reverted duration back from 11 -> 10 while keeping the attached drill
        sessionLoggerPage.waitOpen()
        assertTrue(
            sessionLoggerPage.readDurationMinutes() == "10",
            "Expected Undo toast action to revert session duration back to 10 min (got '${sessionLoggerPage.readDurationMinutes()}')."
        )
        assertTrue(
            runCatching {
                sessionLoggerPage.scrollToText("Drills (1)", timeoutSec = 6)
                true
            }.getOrDefault(false) ||
                runCatching {
                    sessionLoggerPage.scrollToText("Ejercicios (1)", timeoutSec = 3)
                    true
                }.getOrDefault(false),
            "Expected Dry-Fire drill to remain attached to the session after undoing duration."
        )

        val drillSessionNote = "E2E DryFire Drill $runTag"
        sessionLoggerPage.setNotes(drillSessionNote)
        sessionLoggerPage.tapSave()
        assertTrue(shellPage.isTagVisible(E2eTags.NAV_DASHBOARD, timeoutSec = 10))
    }

    @Test
    @Order(11)
    fun `11 dry fire timer supports outlier rep drop, discard string, multi-string save, close guard, and dry-fire analytics`() {
        authPage.ensureSignedIn(config)
        shellPage.openDashboard()
        shellPage.openDryFireTimerFromDashboard()
        dryFireTimerPage.waitOpen()

        try {
        // Toggle mic OFF so the test is acoustics-independent
        dryFireTimerPage.toggleMicDetection()

        // 1. Run 2 reps in one string, drop Rep #1 outlier chip -> remaining 1 rep stays intact and saves cleanly
        dryFireTimerPage.tapStart()
        if (dryFireTimerPage.isSafetyDialogVisible()) {
            dryFireTimerPage.confirmSafetyDialog()
        }
        dryFireTimerPage.waitForRunningAndStopRep(expectedRepCount = 1)
        dryFireTimerPage.tapSkipRest()
        dryFireTimerPage.waitForRunningAndStopRep(expectedRepCount = 2)
        dryFireTimerPage.tapEndString()
        val repsBeforeDrop = dryFireTimerPage.readCompletedRepsCount(timeoutSec = 5)
        assertTrue(
            repsBeforeDrop >= 2,
            "Expected at least 2 completed reps before dropping outlier rep (got $repsBeforeDrop)."
        )
        dryFireTimerPage.tapRepChip(0)
        val repsAfterDrop = dryFireTimerPage.readCompletedRepsCount(timeoutSec = 5)
        assertTrue(
            repsAfterDrop == repsBeforeDrop - 1,
            "Expected ${repsBeforeDrop - 1} remaining reps after dropping outlier rep chip (got $repsAfterDrop)."
        )
        // Save String #1 (Draw to First Shot, 1 remaining rep) and stay in timer
        dryFireTimerPage.tapSaveString()
        assertTrue(
            dryFireTimerPage.isSavedStringsCardVisible(),
            "Expected Saved Strings (1) card after tapping Save String."
        )

        // 2. Run a bad string and explicitly tap Discard -> Saved Strings count stays at 1
        dryFireTimerPage.tapStart()
        dryFireTimerPage.waitForRunningAndStopRep(expectedRepCount = 1)
        dryFireTimerPage.tapEndString()
        dryFireTimerPage.tapDiscardString()
        assertTrue(
            dryFireTimerPage.isSavedStringsCountVisible(1),
            "Expected Saved Strings count to remain 1 after discarding a bad string."
        )

        // 3. Switch drill preset to #1 ('Reload Drill') -> save String #2 and String #3, then remove String #3 via X icon
        dryFireTimerPage.selectDrillPreset(1)
        dryFireTimerPage.tapStart()
        dryFireTimerPage.waitForRunningAndStopRep(expectedRepCount = 1)
        dryFireTimerPage.tapEndString()
        dryFireTimerPage.tapSaveString()
        assertTrue(
            dryFireTimerPage.isSavedStringsCountVisible(2),
            "Expected Saved Strings (2) after saving Reload Drill string."
        )

        dryFireTimerPage.tapStart()
        dryFireTimerPage.waitForRunningAndStopRep(expectedRepCount = 1)
        dryFireTimerPage.tapEndString()
        dryFireTimerPage.tapSaveString()
        assertTrue(
            dryFireTimerPage.isSavedStringsCountVisible(3),
            "Expected Saved Strings (3) before removing queued string #3."
        )
        dryFireTimerPage.removeSavedStringAt(2)
        assertTrue(
            dryFireTimerPage.isSavedStringsCountVisible(2),
            "Expected Saved Strings count to drop back to 2 after removing queued string #3."
        )

        // 4. Close (X) guard dialog: tapping X with queued strings prompts Save & Close / Discard All / Stay
        dryFireTimerPage.close()
        assertTrue(
            dryFireTimerPage.isCloseGuardDialogVisible(),
            "Expected Save Saved Strings close-guard dialog when tapping X with queued strings."
        )
        dryFireTimerPage.tapCloseGuardStay()
        assertTrue(
            dryFireTimerPage.isSavedStringsCountVisible(2),
            "Expected tapping Stay to keep timer open with Saved Strings (2) intact."
        )
        // Tap X again and choose Save & Close to commit both strings (Draw to First Shot + Reload Drill)
        dryFireTimerPage.close()
        assertTrue(
            dryFireTimerPage.isCloseGuardDialogVisible(),
            "Expected close-guard dialog on second close tap."
        )
        dryFireTimerPage.tapCloseGuardSaveAndClose()
        assertTrue(shellPage.isTagVisible(E2eTags.NAV_DASHBOARD, timeoutSec = 10))

        // 5. Open Analytics -> Dry Fire: verify KPIs, Speed Trend Chart, Reload Drill filter, and expanded per-rep chips
        shellPage.openAnalytics()
        analyticsPage.waitOpen()
        analyticsPage.selectDryFireMode()
        assertTrue(
            analyticsPage.isDryFireKpiStripVisible(),
            "Expected Dry-Fire KPI strip in Analytics -> Dry Fire."
        )
        assertTrue(
            analyticsPage.isDryFireChartVisible(),
            "Expected Dry-Fire Speed Trend chart in Analytics -> Dry Fire."
        )
        analyticsPage.selectDryFireDrill("Reload Drill")
        assertTrue(
            analyticsPage.isDryFireKpiStripVisible(),
            "Expected Dry-Fire KPI strip to remain populated when filtering by Reload Drill."
        )
        assertTrue(
            analyticsPage.expandFirstDryFireStringAndVerifyReps(),
            "Expected tapping recorded Dry-Fire string card to expand individual rep-time chips."
        )
        analyticsPage.selectDryFireDrill("Draw to First Shot")
        assertTrue(
            analyticsPage.isDryFireKpiStripVisible(),
            "Expected Dry-Fire KPI strip to remain populated when filtering by Draw to First Shot."
        )
        analyticsPage.selectTargetsMode()
        } finally {
            // Ensure timer modal never leaks open into subsequent tests if an assertion fails
            runCatching {
                if (dryFireTimerPage.isTagVisible(E2eTags.DRY_FIRE_CLOSE_BTN, timeoutSec = 1)) {
                    dryFireTimerPage.close()
                    if (dryFireTimerPage.isTagVisible(E2eTags.DRY_FIRE_CLOSE_DISCARD_BTN, timeoutSec = 2)) {
                        dryFireTimerPage.tapTag(E2eTags.DRY_FIRE_CLOSE_DISCARD_BTN)
                    }
                }
            }
        }
    }

    @Test
    @Order(12)
    fun `12 multi-year 200-session history supports year filter, search, month collapse, paging, and analytics bucketing`() {
        authPage.ensureSignedIn(config)
        shellPage.openDataSettings()

        // Seed 200 multi-year sessions (2023-2026) + 48 analyzed targets in local Demo/Sandbox memory.
        // On a live non-developer test account (e.g. local Pixel 9), switch cleanly into Offline Demo Mode
        // first so live Firestore is never polluted with 200 synthetic sessions.
        var seeded = dataSettingsPage.seed200MultiYearSessions()
        if (!seeded && config.authMode != com.rangevault.e2e.config.AuthMode.DEMO) {
            dataSettingsPage.closeIfOpen()
            shellPage.signOut()
            authPage.tapTag(E2eTags.AUTH_DEMO_BTN)
            shellPage.waitTag(E2eTags.NAV_DASHBOARD, timeoutSec = 15)
            shellPage.openDataSettings()
            seeded = dataSettingsPage.seed200MultiYearSessions()
        }
        assertTrue(seeded, "Expected 'Seed 200 Multi-Year Sessions' button to be available in Demo/Developer mode.")

        try {
            // 1. Home -> See All opens Log tab; verify Phase B windowed sync (150 newest sessions + Load Full History button)
            dataSettingsPage.closeIfOpen()
            shellPage.openDashboard()
            shellPage.tapSeeAllSessionsFromHome()
            val initialWindowCount = shellPage.readDashboardSessionsCount()
            assertTrue(
                initialWindowCount == 150,
                "Expected Dashboard initial window to show 150 sessions before Load Full History (got $initialWindowCount)."
            )
            assertTrue(
                shellPage.isDashboardLoadFullHistoryVisible(),
                "Expected 'Load Full History' button to be visible when >150 sessions exist."
            )
            shellPage.tapDashboardLoadFullHistory()

            val totalCount = shellPage.readDashboardSessionsCount()
            assertTrue(
                totalCount >= 200,
                "Expected Dashboard to report >= 200 sessions after tapping Load Full History (got $totalCount)."
            )
            assertTrue(
                !shellPage.isTagVisible(E2eTags.DASH_LOAD_FULL_HISTORY_BTN, timeoutSec = 2),
                "Expected 'Load Full History' button to disappear once full history is loaded."
            )

            // Filter by today.year - 2 (where the seeded needle session lives) -> 50 sessions + summary strip
            val needleYear = java.time.LocalDate.now().year - 2
            shellPage.selectDashboardYear(needleYear)
            val countNeedleYear = shellPage.readDashboardSessionsCount()
            assertTrue(
                countNeedleYear == 50,
                "Expected 50 sessions when filtered to $needleYear (got $countNeedleYear)."
            )
            assertTrue(
                runCatching { shellPage.scrollToTag(E2eTags.DASH_FILTER_SUMMARY, timeoutSec = 8); true }.getOrDefault(false),
                "Expected selected-year summary strip when $needleYear filter is active."
            )

            // Verify collapsible month header toggles cleanly for December of needleYear
            shellPage.toggleDashboardMonthHeader("$needleYear-12")
            shellPage.toggleDashboardMonthHeader("$needleYear-12")

            // Search inside needleYear for the seeded needle session
            shellPage.searchDashboardSessions("Night Vision Clinic")
            val searchCount = shellPage.readDashboardSessionsCount()
            assertTrue(
                searchCount == 1,
                "Expected instant search for 'Night Vision Clinic' to narrow to 1 session (got $searchCount)."
            )
            assertTrue(
                runCatching { shellPage.scrollToText("Night Vision Clinic", timeoutSec = 8); true }.getOrDefault(false),
                "Expected 'Night Vision Clinic' session card to be immediately visible."
            )

            // Clear search & switch back to All Years -> verify progressive Load More button appears
            shellPage.clearDashboardSearch()
            shellPage.selectDashboardAllYears()
            val restoredTotal = shellPage.readDashboardSessionsCount()
            assertTrue(
                restoredTotal >= 200,
                "Expected >= 200 sessions after clearing filters back to All Years (got $restoredTotal)."
            )

            // 2. Analytics: verify automatic Monthly Avg bucketing (>40 targets) + 2024 year filter
            shellPage.openAnalytics()
            analyticsPage.waitOpen()
            assertTrue(
                analyticsPage.isMonthlyBucketToggleVisible(),
                "Expected Monthly Avg chart bucketing toggle when >40 multi-year targets are loaded."
            )
            analyticsPage.toggleMonthlyBucketing()
            analyticsPage.toggleMonthlyBucketing()

            // Switch Analytics to needleYear and confirm KPI strip stays populated
            analyticsPage.selectYear(needleYear)
            assertTrue(
                analyticsPage.isKpiStripVisible(),
                "Expected Analytics KPI strip to remain populated when filtered to $needleYear."
            )

            // 3. Analytics -> Dry Fire: verify multi-year Dry-Fire speed chart, Monthly Avg bucketing, and needleYear filter
            analyticsPage.selectDryFireMode()
            assertTrue(
                analyticsPage.isDryFireKpiStripVisible(),
                "Expected Dry-Fire KPI strip on 200-session multi-year dataset."
            )
            assertTrue(
                analyticsPage.isDryFireMonthlyBucketToggleVisible(),
                "Expected Monthly Avg toggle on multi-year Dry-Fire Speed Trend chart (>40 strings)."
            )
            analyticsPage.toggleDryFireMonthlyBucketing()
            analyticsPage.toggleDryFireMonthlyBucketing()
            analyticsPage.selectYear(needleYear)
            assertTrue(
                analyticsPage.isDryFireKpiStripVisible(),
                "Expected Dry-Fire KPI strip to remain populated when filtered to $needleYear."
            )
            analyticsPage.selectTargetsMode()
        } finally {
            // If running on a live developer device (Sandbox was entered), exit Sandbox cleanly
            if (config.authMode != com.rangevault.e2e.config.AuthMode.DEMO) {
                runCatching {
                    shellPage.openDataSettings()
                    dataSettingsPage.exitSandboxIfActive()
                    dataSettingsPage.closeIfOpen()
                }
            }
        }
    }

    @Test
    @Order(13)
    fun `13 rangevault pro paywall gates analytics, auto-tracking, csv import, and 3-target limit in free tier`() {
        authPage.ensureSignedIn(config)
        shellPage.openDataSettings()

        // Seed 200 multi-year sessions (48 analyzed targets) into local Sandbox so even a freshly
        // reset live test account always exceeds the 3-target Free limit without touching Firestore.
        val seededForPaywall = dataSettingsPage.seed200MultiYearSessions()
        if (!seededForPaywall && config.authMode != com.rangevault.e2e.config.AuthMode.DEMO) {
            dataSettingsPage.closeIfOpen()
            shellPage.signOut()
            authPage.tapTag(E2eTags.AUTH_DEMO_BTN)
            shellPage.waitTag(E2eTags.NAV_DASHBOARD, timeoutSec = 15)
            shellPage.openDataSettings()
            dataSettingsPage.seed200MultiYearSessions()
        }

        // Ensure Settings is open after Sandbox seeding (seeding returns to Home in Sandbox)
        if (!dataSettingsPage.isTagVisible(E2eTags.SETTINGS_CLOSE_BTN, timeoutSec = 2)) {
            shellPage.openDataSettings()
        }

        // Ensure Preview Free Tier switch is available (Demo Mode / Developer)
        val toggledFree = dataSettingsPage.toggleSimulateFreeTier()
        assertTrue(toggledFree, "Expected 'Preview Free Tier' switch in Demo/Developer tools.")

        try {
            // 1. Settings & Data: CSV Bulk Import remains free & unlocked even in Free tier
            assertTrue(
                dataSettingsPage.isCsvImportAvailable(),
                "Expected CSV Bulk Import to remain free and unlocked even in Free tier."
            )
            dataSettingsPage.close()

            // 2. Analytics tab: displays Pro Lock preview card and opens Paywall on tap
            shellPage.openAnalytics()
            assertTrue(
                analyticsPage.isProLockCardVisible(),
                "Expected RangeVault Pro Analytics lock card in Free tier."
            )
            analyticsPage.tapUnlockPro()
            paywallPage.waitOpen()
            paywallPage.selectMonthly()
            paywallPage.selectLifetime()
            paywallPage.selectAnnual()
            paywallPage.verifyPurchaseRestoreAndLegalVisible()
            paywallPage.close()

            // 3. Ranges tab: 500-ft Auto-Tracking shows Pro unlock button while 50-mile Nearby search stays Free
            shellPage.openRanges()
            assertTrue(
                runCatching { shellPage.scrollToTag(E2eTags.RANGES_PRO_AUTOTRACK_BTN, timeoutSec = 8); true }.getOrDefault(false),
                "Expected 500-ft Auto-Tracking to show Pro unlock button in Free tier."
            )

            // 4. Session Logger: free target badge shown; Sandbox/Demo has >=3 analyzed targets so Attach opens Paywall
            shellPage.openNewSessionLogger()
            sessionLoggerPage.waitOpen()
            assertTrue(
                runCatching { sessionLoggerPage.scrollToTag(E2eTags.SESSION_FREE_TARGETS_BADGE, timeoutSec = 8); true }.getOrDefault(false),
                "Expected free target analyses counter badge inside Session Logger in Free tier."
            )
            sessionLoggerPage.scrollToTag(E2eTags.SESSION_ATTACH_PHOTO_BTN, timeoutSec = 8).click()
            paywallPage.waitOpen()
            paywallPage.close()
            sessionLoggerPage.tapClose()
        } finally {
            // Restore Pro access and exit Sandbox cleanly (even if a system picker or modal stayed open)
            runCatching {
                if (!dataSettingsPage.isTagVisible(E2eTags.SETTINGS_CLOSE_BTN, timeoutSec = 1) &&
                    !shellPage.isTagVisible(E2eTags.NAV_DASHBOARD, timeoutSec = 1)
                ) {
                    runCatching { driver.navigate().back() }
                    Thread.sleep(300)
                }
                if (paywallPage.isTagVisible(E2eTags.PAYWALL_CLOSE_BTN, timeoutSec = 1)) {
                    paywallPage.close()
                }
                if (sessionLoggerPage.isTagVisible(E2eTags.SESSION_CLOSE_BTN, timeoutSec = 1)) {
                    sessionLoggerPage.tapClose()
                    if (sessionLoggerPage.isUnsavedPromptVisible()) sessionLoggerPage.tapUnsavedDiscard()
                }
                if (!dataSettingsPage.isTagVisible(E2eTags.SETTINGS_CLOSE_BTN, timeoutSec = 1)) {
                    shellPage.openDataSettings()
                }
                dataSettingsPage.toggleSimulateFreeTier()
                dataSettingsPage.exitSandboxIfActive()
                dataSettingsPage.closeIfOpen()
            }
        }

        // Verify Analytics immediately unlocks once Pro is restored
        shellPage.openAnalytics()
        analyticsPage.waitOpen()
        assertTrue(
            analyticsPage.isKpiStripVisible(),
            "Expected Analytics KPI strip to unlock immediately once Pro is restored."
        )
    }

    @Test
    @Order(14)
    fun `14 dry fire timer auto categorizes firearms into standard vs quiet striker and enforces safety gate`() {
        authPage.ensureSignedIn(config)
        shellPage.openFirearms()

        val vp9 = "0-HK VP9-$runTag"
        val p365 = "0-Sig P365-$runTag"
        firearmsPage.addFirearm(nickname = vp9, caliber = "9mm", borrowedOrRented = false)
        assertTrue(firearmsPage.hasFirearm(vp9), "Expected '$vp9' to appear on Firearms tab.")
        firearmsPage.addFirearm(nickname = p365, caliber = "9mm", borrowedOrRented = false)
        assertTrue(firearmsPage.hasFirearm(p365), "Expected '$p365' to appear on Firearms tab.")

        shellPage.openDashboard()
        shellPage.openDryFireTimerFromDashboard()
        dryFireTimerPage.waitOpen()
        dryFireTimerPage.selectMicClickMode()
        dryFireTimerPage.scrollToTop()

        assertTrue(
            dryFireTimerPage.isTopFirearmSelectorVisible(),
            "Expected active Firearm selector at the top of Dry-Fire Par Timer."
        )
        // Verify collapsible Mic Tuning drawer starts collapsed and expands cleanly
        assertTrue(
            !dryFireTimerPage.isTagVisible(E2eTags.DRY_FIRE_MODE_STANDARD, timeoutSec = 1),
            "Expected Standard profile chip to be hidden while Mic Tuning drawer is collapsed."
        )
        assertTrue(
            !dryFireTimerPage.isTagVisible(E2eTags.DRY_FIRE_REPORT_BTN, timeoutSec = 1),
            "Expected Send Report button to be hidden while Mic Tuning drawer is collapsed."
        )
        dryFireTimerPage.expandMicTuning()
        assertTrue(
            dryFireTimerPage.isTagVisible(E2eTags.DRY_FIRE_MODE_STANDARD, timeoutSec = 5),
            "Expected Standard profile chip inside expanded Mic Tuning drawer."
        )
        assertTrue(
            dryFireTimerPage.isTagVisible(E2eTags.DRY_FIRE_MODE_QUIET, timeoutSec = 5),
            "Expected Quiet Striker profile chip inside expanded Mic Tuning drawer."
        )
        assertTrue(
            dryFireTimerPage.scrollToTag(E2eTags.DRY_FIRE_REPORT_BTN, timeoutSec = 6).isDisplayed,
            "Expected Send Report button to appear after expanding Mic Tuning drawer."
        )

        // HK VP9 must auto-categorize as Standard
        dryFireTimerPage.scrollToTop()
        dryFireTimerPage.selectTopFirearm(vp9)
        val vp9Label = dryFireTimerPage.readAutoModeLabel()
        assertTrue(
            vp9Label.contains("Standard", ignoreCase = true) ||
                vp9Label.contains("Std", ignoreCase = true) ||
                vp9Label.contains("Est", ignoreCase = true),
            "Expected HK VP9 auto-label to indicate Standard, got '$vp9Label'."
        )

        // Sig Sauer P365 must auto-categorize as Quiet Striker
        dryFireTimerPage.scrollToTop()
        dryFireTimerPage.selectTopFirearm(p365)
        val p365Label = dryFireTimerPage.readAutoModeLabel()
        assertTrue(
            p365Label.contains("Quiet", ignoreCase = true) || p365Label.contains("Suave", ignoreCase = true),
            "Expected Sig Sauer P365 auto-label to indicate Quiet Striker, got '$p365Label'."
        )

        // Manual override pill and Draw Lockout chip work cleanly
        dryFireTimerPage.selectModeStandard()
        dryFireTimerPage.selectLockoutChip(E2eTags.DRY_FIRE_LOCKOUT_CHIP_60)

        // Verify 2-mode pill switches to Par Beep Only, hides acoustic controls, and persists across reopen
        dryFireTimerPage.toggleMicDetection()
        assertTrue(
            !dryFireTimerPage.isTagVisible(E2eTags.DRY_FIRE_MIC_TUNING_TOGGLE, timeoutSec = 2),
            "Expected Mic Tuning toggle to be hidden in Par Beep Only mode."
        )

        dryFireTimerPage.close()
        shellPage.openDryFireTimerFromDashboard()
        dryFireTimerPage.waitOpen()
        assertTrue(
            !dryFireTimerPage.isTagVisible(E2eTags.DRY_FIRE_MIC_TUNING_TOGGLE, timeoutSec = 2),
            "Expected Par Beep Only mode to persist across reopening Dry-Fire Par Timer."
        )

        // Switch back to Mic Click Stop so Mic Tuning returns and subsequent tests start cleanly
        dryFireTimerPage.selectMicClickMode()
        assertTrue(
            dryFireTimerPage.isTagVisible(E2eTags.DRY_FIRE_MIC_TUNING_TOGGLE, timeoutSec = 4),
            "Expected Mic Tuning toggle to reappear after switching back to Mic Click Stop."
        )
        dryFireTimerPage.scrollToTop()

        // Starting Dry-Fire Timer MUST enforce the Dry-Fire Safety Check dialog first
        dryFireTimerPage.scrollToTag(E2eTags.DRY_FIRE_START_BTN).click()
        assertTrue(
            dryFireTimerPage.isSafetyDialogVisible(),
            "Expected Dry-Fire Safety Check gate when starting Dry-Fire Par Timer."
        )
        dryFireTimerPage.cancelSafetyDialog()
        assertTrue(
            dryFireTimerPage.isTagVisible(E2eTags.DRY_FIRE_START_BTN, timeoutSec = 4),
            "Expected canceling safety check to keep Dry-Fire Par Timer in IDLE."
        )
        dryFireTimerPage.close()
    }

    @Test
    @Order(15)
    fun `15 session logger prevents adding or switching to duplicate firearms`() {
        authPage.ensureSignedIn(config)
        shellPage.openFirearms()

        val dupA = "0-0-DupA-$runTag"
        val dupB = "0-0-DupB-$runTag"
        val dupC = "0-0-DupC-$runTag"

        firearmsPage.addFirearm(nickname = dupA, caliber = "9mm", borrowedOrRented = false, setAsDefault = true)
        assertTrue(firearmsPage.hasFirearm(dupA), "Expected '$dupA' to appear on Firearms tab.")
        firearmsPage.ensureDefault(dupA)
        firearmsPage.addFirearm(nickname = dupB, caliber = "9mm", borrowedOrRented = false, setAsDefault = false)
        assertTrue(firearmsPage.hasFirearm(dupB), "Expected '$dupB' to appear on Firearms tab.")
        firearmsPage.addFirearm(nickname = dupC, caliber = ".45 ACP", borrowedOrRented = false, setAsDefault = false)
        assertTrue(firearmsPage.hasFirearm(dupC), "Expected '$dupC' to appear on Firearms tab.")

        shellPage.openNewSessionLogger()
        sessionLoggerPage.waitOpen()
        assertEquals(
            1,
            sessionLoggerPage.readFirearmsUsedCount(),
            "Expected default firearm '$dupA' to be pre-selected once."
        )

        // Add Firearm dropdown must hide dupA (already in session) and offer dupB
        sessionLoggerPage.openAddFirearmMenu()
        assertFalse(
            sessionLoggerPage.isAddFirearmOptionVisible(dupA, timeoutSec = 2),
            "Expected already-added firearm '$dupA' to be excluded from Add Firearm menu."
        )
        assertTrue(
            sessionLoggerPage.isAddFirearmOptionVisible(dupB, timeoutSec = 5),
            "Expected unused firearm '$dupB' to be listed in Add Firearm menu."
        )
        sessionLoggerPage.tapAddFirearmOption(dupB)
        assertEquals(
            2,
            sessionLoggerPage.readFirearmsUsedCount(),
            "Expected Firearms Used count to become 2 after adding '$dupB'."
        )

        // Inline switcher on dupB must hide dupA (used on another card) and allow switching to dupC
        sessionLoggerPage.openEntrySwitchMenu(dupB)
        assertFalse(
            sessionLoggerPage.isEntrySwitchOptionVisible(dupA, timeoutSec = 2),
            "Expected firearm '$dupA' (already on another card) to be excluded from inline switcher."
        )
        assertTrue(
            sessionLoggerPage.isEntrySwitchOptionVisible(dupC, timeoutSec = 5),
            "Expected unused firearm '$dupC' to be available in inline switcher."
        )
        sessionLoggerPage.tapEntrySwitchOption(dupC)
        assertEquals(
            2,
            sessionLoggerPage.readFirearmsUsedCount(),
            "Expected Firearms Used count to remain 2 after switching '$dupB' to '$dupC'."
        )

        // After swapping dupB -> dupC, Add Firearm must hide dupA and dupC and offer dupB again
        sessionLoggerPage.openAddFirearmMenu()
        assertFalse(
            sessionLoggerPage.isAddFirearmOptionVisible(dupA, timeoutSec = 2),
            "Expected '$dupA' to remain excluded from Add Firearm menu."
        )
        assertFalse(
            sessionLoggerPage.isAddFirearmOptionVisible(dupC, timeoutSec = 2),
            "Expected '$dupC' to be excluded from Add Firearm menu after switch."
        )
        assertTrue(
            sessionLoggerPage.isAddFirearmOptionVisible(dupB, timeoutSec = 5),
            "Expected '$dupB' to reappear in Add Firearm menu after being switched out."
        )
        sessionLoggerPage.tapAddFirearmOption(dupB)
        assertEquals(
            3,
            sessionLoggerPage.readFirearmsUsedCount(),
            "Expected Firearms Used count to become 3 after adding '$dupB' back."
        )

        sessionLoggerPage.tapClose()
        if (sessionLoggerPage.isUnsavedPromptVisible()) {
            sessionLoggerPage.tapUnsavedDiscard()
        }
        assertTrue(
            shellPage.isTagVisible(E2eTags.NAV_FIREARMS, timeoutSec = 10) ||
                shellPage.isTagVisible(E2eTags.NAV_DASHBOARD, timeoutSec = 2),
            "Expected returning to main app shell after closing Session Logger."
        )
    }

    @Test
    @Order(16)
    fun `16 session logger adds a new rented firearm inline and saves it to the vault`() {
        authPage.ensureSignedIn(config)
        val rentalName = "0-E2E Rental $runTag"
        val rentalNote = "E2E Inline Rental $runTag"

        shellPage.openDashboard()
        shellPage.openNewSessionLogger()
        sessionLoggerPage.waitOpen()
        val beforeCount = sessionLoggerPage.readFirearmsUsedCount().coerceAtLeast(0)

        // Open + Add Firearm -> + New Rented / Borrowed Firearm...
        sessionLoggerPage.openAddFirearmMenu()
        sessionLoggerPage.tapAddNewRentedFirearm()

        // Fill inline FirearmEditorDialog (Rented/Borrowed switch is pre-checked)
        firearmsPage.typeIntoTag(E2eTags.FIREARM_NICKNAME_INPUT, rentalName)
        firearmsPage.hideKeyboardSafe()
        firearmsPage.tapTag(E2eTags.FIREARM_SAVE_BTN)

        // Verify the inline dialog closes and the new rental is attached to the active session
        val closeDeadline = System.currentTimeMillis() + 8_000L
        while (System.currentTimeMillis() < closeDeadline && firearmsPage.isTagVisible(E2eTags.FIREARM_SAVE_BTN, timeoutSec = 1)) {
            Thread.sleep(200)
        }
        sessionLoggerPage.waitOpen()
        assertEquals(
            beforeCount + 1,
            sessionLoggerPage.readFirearmsUsedCount(),
            "Expected Firearms Used count to increment after adding inline rental '$rentalName'."
        )
        assertTrue(
            runCatching { sessionLoggerPage.scrollToText(rentalName, timeoutSec = 8); true }.getOrDefault(false),
            "Expected inline rental '$rentalName' card to appear inside Session Logger."
        )

        // Save the session and verify it appears on Dashboard
        sessionLoggerPage.setNotes(rentalNote)
        sessionLoggerPage.tapSave()
        assertTrue(shellPage.isTagVisible(E2eTags.NAV_DASHBOARD, timeoutSec = 10))
        assertTrue(
            runCatching { shellPage.scrollToText(rentalNote, timeoutSec = 10); true }.getOrDefault(false),
            "Expected session note '$rentalNote' on Dashboard."
        )

        // Verify the rental was persisted to the Firearms vault with RENTED / BORROWED badge
        shellPage.openFirearms()
        assertTrue(firearmsPage.hasFirearm(rentalName), "Expected '$rentalName' to be saved on Firearms tab.")
        assertTrue(
            runCatching { firearmsPage.scrollToText("RENTED / BORROWED", timeoutSec = 8); true }.getOrDefault(false),
            "Expected 'RENTED / BORROWED' badge for inline rental '$rentalName'."
        )
    }

    @Test
    @Order(17)
    fun `17 partner shop code unlocks 90-day pro, shows preferred gunsmith in maintenance and milestone card, and can be removed`() {
        authPage.ensureSignedIn(config)
        shellPage.openDataSettings()

        val startedDemo = dataSettingsPage.tapDemoPartnerCard()
        assertTrue(startedDemo, "Expected 'Demo Partner Card (E2 Gun Vault)' button in Developer/Demo tools.")

        try {
            // 1. Partner Welcome Dialog opens with E2 Gun Vault, 90-day Pro perk, and opt-in switch
            shellPage.waitTag(E2eTags.PARTNER_WELCOME_DIALOG, timeoutSec = 10)
            assertTrue(shellPage.isTextVisible("E2 Gun Vault", timeoutSec = 5), "Expected E2 Gun Vault title.")
            assertTrue(shellPage.isTextVisible("90", timeoutSec = 5), "Expected 90-day Pro trial copy.")
            assertTrue(shellPage.isTagVisible(E2eTags.PARTNER_OPT_IN_SWITCH, timeoutSec = 5), "Expected preferred shop opt-in switch.")
            shellPage.tapTag(E2eTags.PARTNER_ACTIVATE_BTN)

            // 2. Dashboard shows combined milestone card listing both high-mileage firearms -> tap Log Service on HK VP9
            shellPage.waitTag(E2eTags.NAV_DASHBOARD, timeoutSec = 10)
            shellPage.scrollToTop()
            assertTrue(
                runCatching { shellPage.scrollToTag(E2eTags.DASH_MILESTONE_CARD, timeoutSec = 10); true }.getOrDefault(false),
                "Expected gunsmithing milestone card on Dashboard after activating E2 Gun Vault demo."
            )
            assertTrue(shellPage.isTextVisible("Staccato HD P4", timeoutSec = 6), "Expected Staccato HD P4 in combined milestone card.")
            assertTrue(shellPage.isTextVisible("HK VP9", timeoutSec = 6), "Expected HK VP9 in combined milestone card.")
            shellPage.tapTag(E2eTags.dashMilestoneLogServiceBtn("hk-vp9"))

            // 3. Maintenance dialog opens directly for HK VP9 with compact Preferred Shop card for E2 Gun Vault
            firearmsPage.waitTag(E2eTags.FIREARM_MAINT_DONE_BTN, timeoutSec = 8)
            assertTrue(firearmsPage.isTextVisible("HK VP9", timeoutSec = 4), "Expected HK VP9 Maintenance dialog to open.")
            assertTrue(
                runCatching { firearmsPage.scrollToTag(E2eTags.MAINT_PREFERRED_SHOP_CARD, timeoutSec = 8); true }.getOrDefault(false),
                "Expected Preferred Shop card inside Maintenance dialog opened from Log Service."
            )
            assertTrue(firearmsPage.isTextVisible("E2 Gun Vault", timeoutSec = 4), "Expected E2 Gun Vault inside Maintenance.")
            firearmsPage.tapTag(E2eTags.FIREARM_MAINT_DONE_BTN)

            // 4. Returning to Dashboard without logging a service keeps combined milestone card visible -> Dismiss All hides it
            shellPage.openDashboard()
            shellPage.scrollToTop()
            assertTrue(
                runCatching { shellPage.scrollToTag(E2eTags.DASH_MILESTONE_CARD, timeoutSec = 8); true }.getOrDefault(false),
                "Expected milestone card to stay visible after opening Log Service without saving."
            )
            assertTrue(shellPage.isTextVisible("Staccato HD P4", timeoutSec = 4), "Expected Staccato HD P4 to remain visible.")
            assertTrue(shellPage.isTextVisible("HK VP9", timeoutSec = 4), "Expected HK VP9 to remain visible.")
            shellPage.tapTag(E2eTags.DASH_MILESTONE_DISMISS_BTN)
            Thread.sleep(300)
            assertFalse(
                shellPage.isTagVisible(E2eTags.DASH_MILESTONE_CARD, timeoutSec = 2),
                "Expected dismissed milestone card to stay hidden."
            )

            // 5. Settings shows Partner Pro badge and Preferred Shop card -> remove shop cleanly
            shellPage.openDataSettings()
            assertTrue(
                runCatching { dataSettingsPage.scrollToTag(E2eTags.PARTNER_PREFERRED_SHOP_CARD, timeoutSec = 8); true }.getOrDefault(false),
                "Expected Preferred Shop card in Settings."
            )
            assertTrue(dataSettingsPage.isTextVisible("Partner Pro", timeoutSec = 4), "Expected Partner Pro badge in Settings.")
            dataSettingsPage.tapTag(E2eTags.PARTNER_REMOVE_SHOP_BTN)
            Thread.sleep(300)
            assertFalse(
                dataSettingsPage.isTagVisible(E2eTags.PARTNER_PREFERRED_SHOP_CARD, timeoutSec = 2),
                "Expected Preferred Shop card to disappear after removing shop."
            )

            // 6. Re-applying E2VAULT clears the code input box after confirmation
            dataSettingsPage.scrollToTag(E2eTags.PARTNER_CODE_INPUT, timeoutSec = 8)
            dataSettingsPage.typeIntoTag(E2eTags.PARTNER_CODE_INPUT, "E2VAULT")
            dataSettingsPage.tapTag(E2eTags.PARTNER_CODE_APPLY_BTN)
            shellPage.waitTag(E2eTags.PARTNER_WELCOME_DIALOG, timeoutSec = 10)
            shellPage.tapTag(E2eTags.PARTNER_ACTIVATE_BTN)
            assertTrue(
                runCatching { dataSettingsPage.scrollToTag(E2eTags.PARTNER_CODE_INPUT, timeoutSec = 8); true }.getOrDefault(false),
                "Expected partner code input to remain visible for switching shops."
            )
            val afterApplyText = dataSettingsPage.getTextOfTag(E2eTags.PARTNER_CODE_INPUT, timeoutSec = 5)
            assertFalse(
                afterApplyText.contains("E2VAULT", ignoreCase = true),
                "Expected partner code input to be cleared after confirming code, got '$afterApplyText'."
            )
        } finally {
            runCatching {
                if (!dataSettingsPage.isTagVisible(E2eTags.SETTINGS_CLOSE_BTN, timeoutSec = 1)) {
                    shellPage.openDataSettings()
                }
                dataSettingsPage.exitSandboxIfActive()
                dataSettingsPage.closeIfOpen()
            }
        }
    }

    @Test
    @Order(18)
    fun `18 rifle type creation, per-firearm target photo attachment in multi-gun session, and analytics type comparison`() {
        authPage.ensureSignedIn(config)
        val rifleName = "0-0-Rifle-$runTag"
        val rifleSlug = rifleName.trim().lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')
        val multiNote = "E2E MultiGun Target $runTag"
        val sampleFile = loadTestResource("sample_splatterburst_12in.png")

        // 0. Verify Shotgun type filters Manufacturer, Model, and clears incompatible make/model when switching to Rifle
        shellPage.openFirearms()
        firearmsPage.openAddFirearmDialog()
        firearmsPage.tapTag(E2eTags.firearmTypeChip("SHOTGUN"))
        firearmsPage.tapTag(E2eTags.FIREARM_MFG_BTN)
        assertTrue(firearmsPage.isTextVisible("Benelli", timeoutSec = 4), "Expected Benelli in Shotgun manufacturers.")
        assertTrue(firearmsPage.isTextVisible("Beretta", timeoutSec = 4), "Expected Beretta in Shotgun manufacturers.")
        assertFalse(firearmsPage.isTextVisible("Glock", timeoutSec = 2), "Did not expect Glock in Shotgun manufacturers.")
        firearmsPage.tapText("Beretta")
        firearmsPage.tapTag(E2eTags.FIREARM_MODEL_BTN)
        assertTrue(firearmsPage.isTextVisible("1301 Tactical", timeoutSec = 4), "Expected 1301 Tactical in Beretta Shotgun models.")
        assertFalse(firearmsPage.isTextVisible("92FS", timeoutSec = 2), "Did not expect 92FS in Beretta Shotgun models.")
        firearmsPage.tapText("1301 Tactical")
        assertTrue(
            firearmsPage.getTextOfTag(E2eTags.FIREARM_NICKNAME_INPUT, timeoutSec = 4).contains("Beretta 1301 Tactical"),
            "Expected auto-populated nickname 'Beretta 1301 Tactical'."
        )
        // Switching to Rifle clears the shotgun-only model (1301 Tactical)
        firearmsPage.tapTag(E2eTags.firearmTypeChip("RIFLE"))
        assertFalse(
            firearmsPage.getTextOfTag(E2eTags.FIREARM_NICKNAME_INPUT, timeoutSec = 3).contains("1301 Tactical"),
            "Expected shotgun model to clear when switching to Rifle."
        )
        firearmsPage.tapTag(E2eTags.FIREARM_CANCEL_BTN)

        // 1. Create a Rifle firearm
        firearmsPage.addFirearm(
            nickname = rifleName,
            caliber = "5.56 / .223",
            firearmType = "RIFLE"
        )
        assertTrue(firearmsPage.hasFirearm(rifleName), "Expected '$rifleName' to be saved.")
        assertTrue(
            firearmsPage.isTagVisible(E2eTags.firearmTypeBadge(rifleName), timeoutSec = 5) ||
                firearmsPage.isTextVisible("RIFLE", timeoutSec = 2),
            "Expected 'RIFLE' badge on created rifle card."
        )

        // 2. Open Log Session, add the Rifle as Firearm #2, and attach photo inside the Rifle's card
        shellPage.openDashboard()
        shellPage.openNewSessionLogger()
        sessionLoggerPage.waitOpen()
        sessionLoggerPage.selectLiveFire()
        sessionLoggerPage.openAddFirearmMenu()
        sessionLoggerPage.tapAddFirearmOption(rifleName)
        assertEquals(2, sessionLoggerPage.readFirearmsUsedCount(), "Expected 2 firearms in multi-gun session.")

        sessionLoggerPage.attachSampleTargetPhoto(
            sampleFile = sampleFile,
            pasteButtonTag = E2eTags.sessionEntryPastePhotoBtn(rifleSlug)
        )
        targetAnalyzerPage.waitOpen(timeoutSec = 25)
        targetAnalyzerPage.tapCanvasRelative(0.62, 0.36)
        Thread.sleep(250)
        targetAnalyzerPage.tapCanvasRelative(0.66, 0.52)
        Thread.sleep(250)
        targetAnalyzerPage.tapCanvasRelative(0.58, 0.66)
        Thread.sleep(300)
        val rifleShots = targetAnalyzerPage.readMarkedShotCount()
        assertTrue(rifleShots >= 3, "Expected >= 3 marked shots on Rifle target (got $rifleShots).")
        targetAnalyzerPage.tapSaveMetrics()
        sessionLoggerPage.waitOpen()
        assertTrue(
            runCatching { sessionLoggerPage.scrollToText("MOA", timeoutSec = 8); true }.getOrDefault(false),
            "Expected analyzed target MOA summary inside Session Logger."
        )

        sessionLoggerPage.setNotes(multiNote)
        sessionLoggerPage.tapSave()
        assertTrue(shellPage.isTagVisible(E2eTags.NAV_DASHBOARD, timeoutSec = 10))

        // 3. Verify Session Detail shows the Rifle badge on the attached photo
        shellPage.openSessionDetailByNote(multiNote)
        assertTrue(
            shellPage.isTextVisible(rifleName, timeoutSec = 5),
            "Expected '$rifleName' badge on target photo inside Session Detail."
        )
        shellPage.tapTag(E2eTags.SESSION_DETAIL_CLOSE_BTN)

        // 4. Verify Analytics shows Rifle type chip, filtered KPIs, synced Dry Fire filter, and By Firearm Comparison card
        shellPage.openAnalytics()
        analyticsPage.waitOpen()
        assertTrue(
            analyticsPage.isTagVisible(E2eTags.analyticsTypeChip("RIFLE"), timeoutSec = 6),
            "Expected Rifle type filter chip on Analytics."
        )
        analyticsPage.tapTag(E2eTags.analyticsTypeChip("RIFLE"))
        Thread.sleep(300)
        assertTrue(
            analyticsPage.isKpiStripVisible(),
            "Expected Analytics KPIs filtered to Rifle."
        )
        assertTrue(
            analyticsPage.scrollFirearmChipIntoView(E2eTags.analyticsFirearmChip(rifleSlug)),
            "Expected Rifle chip '$rifleSlug' under Rifle type filter."
        )
        analyticsPage.tapTag(E2eTags.analyticsFirearmChip(rifleSlug))
        Thread.sleep(250)
        // Switch to Dry Fire and verify the Rifle type/firearm filter remains selected
        analyticsPage.selectDryFireMode()
        assertTrue(
            analyticsPage.isTagVisible(E2eTags.analyticsTypeChip("RIFLE"), timeoutSec = 5),
            "Expected Rifle type chip to stay available in Dry Fire Analytics."
        )
        analyticsPage.selectTargetsMode()
        analyticsPage.tapTag(E2eTags.ANALYTICS_TYPE_ALL)
        Thread.sleep(300)
        assertTrue(
            runCatching { analyticsPage.scrollToTag(E2eTags.ANALYTICS_BY_FIREARM_CARD, timeoutSec = 8); true }.getOrDefault(false),
            "Expected By Firearm Comparison card on Analytics when multiple firearms have targets."
        )
    }

    @Test
    @Order(19)
    fun `19 ammo inventory paste order, boxes stepper, filters, and history`() {
        authPage.ensureSignedIn(config)
        shellPage.openFirearms()
        firearmsPage.tapTag(E2eTags.AMMO_MODE_AMMO)
        assertTrue(firearmsPage.isTagVisible(E2eTags.AMMO_ADD_BTN, timeoutSec = 8), "Expected Add / Scan button on Ammo tab.")

        // 1. Open unified Add / Scan sheet, verify localized Cancel button (no raw "common.cancel"),
        //    and verify canceling the photo picker resets Scan Box or Receipt cleanly (not stuck reading)
        firearmsPage.tapTag(E2eTags.AMMO_ADD_BTN)
        firearmsPage.waitTag(E2eTags.AMMO_SAVE_BTN, timeoutSec = 8)
        assertFalse(
            firearmsPage.isTextVisible("common.cancel", timeoutSec = 1),
            "Cancel button must be localized, not raw key 'common.cancel'."
        )
        if (firearmsPage.isTagVisible(E2eTags.AMMO_SCAN_BTN, timeoutSec = 3)) {
            firearmsPage.tapTag(E2eTags.AMMO_SCAN_BTN)
            if (driver is io.appium.java_client.android.AndroidDriver) {
                Thread.sleep(900)
                (driver as io.appium.java_client.android.AndroidDriver).navigate().back()
            } else {
                // iOS PHPickerViewController runs out-of-process, so WDA cannot query its remote buttons.
                // Wait for presentation, then tap the top-left close ("×" / "Cancel") button directly;
                // fall back to swiping down on the right edge of the sheet header (clear of Photos|Collections).
                Thread.sleep(2000)
                val winSize = driver.manage().window().size
                firearmsPage.tapAt((winSize.width * 0.093).toInt(), (winSize.height * 0.126).toInt())
                Thread.sleep(1000)
                if (!firearmsPage.isTagVisible(E2eTags.AMMO_SCAN_BTN, timeoutSec = 2)) {
                    firearmsPage.swipeVertical(startRatio = 0.10, endRatio = 0.88, durationMs = 400, xRatio = 0.85)
                    Thread.sleep(800)
                }
            }
            Thread.sleep(700)
            // Confirm picker dismissed and Scan button is re-enabled & not stuck on "Reading..."
            val scanEl = firearmsPage.waitTag(E2eTags.AMMO_SCAN_BTN, timeoutSec = 8)
            assertTrue(scanEl.isEnabled, "Scan button must be re-enabled after canceling photo picker.")
            assertFalse(
                firearmsPage.isTextVisible("Reading...", timeoutSec = 1) ||
                    firearmsPage.isTextVisible("Reading label", timeoutSec = 1),
                "Scan button must not stay stuck on 'Reading...' after cancel."
            )
        }

        // 2. Add via unified Add sheet using × Boxes stepper (50 × 4 = +200 rds) -> creates 9mm • Practice or adds to it
        firearmsPage.tapTag(E2eTags.ammoPackChip(50))
        repeat(3) { firearmsPage.tapTag(E2eTags.AMMO_BOX_PLUS_BTN) }
        firearmsPage.typeIntoTag(E2eTags.AMMO_PAID_INPUT, "49.96")
        firearmsPage.hideKeyboardSafe()
        firearmsPage.tapTag(E2eTags.AMMO_SAVE_BTN)
        firearmsPage.waitTag(E2eTags.ammoBucketCard("9mm__practice"), timeoutSec = 10)

        // 2. Paste sanitized Ammo Hero mixed order (Practice + Defense) with fake Bill To PII,
        //    verify Smart Parse with AI button + pre-tap privacy note + redacted Preview dialog,
        //    then save & verify both buckets update.
        val mixedOrder = """
            Order summary
            -------------
            Bill To:
            Jane Testbuyer
            999 Test Lane, Nowhere CA 94000
            jane.testbuyer@example.com
            555-0199
            Order Items
            MaxxTech - 9mm Luger Ammunition 115 Grain Full Metal Jacket 1150 FPS × 1
            1000
            ${'$'}274.49
            Hornady Critical Duty +P FlexLock 135 Grain 9mm Luger 1110 fps 000000000000 × 1
            50
            ${'$'}68.74
            Taxes
            ${'$'}33.46
            Total
            ${'$'}376.69 USD
        """.trimIndent()
        firearmsPage.tapTag(E2eTags.AMMO_ADD_BTN)
        firearmsPage.tapTag(E2eTags.AMMO_ADD_MODE_RECEIPT)
        firearmsPage.waitTag(E2eTags.AMMO_PDF_BTN, timeoutSec = 5)
        firearmsPage.tapTag(E2eTags.AMMO_PASTE_TOGGLE_BTN)
        firearmsPage.typeIntoTag(E2eTags.AMMO_PASTE_INPUT, mixedOrder)
        firearmsPage.hideKeyboardSafe()
        firearmsPage.tapTag(E2eTags.AMMO_DETECT_BTN)

        // Verify Smart Parse with AI control, pre-tap privacy reassurance, and redacted preview dialog
        assertTrue(
            firearmsPage.isTagVisible(E2eTags.AMMO_AI_PARSE_BTN, timeoutSec = 6),
            "Expected 'Smart Parse with AI' button after parsing receipt text."
        )
        assertTrue(
            firearmsPage.isTextVisible("stripped on-device", timeoutSec = 4),
            "Expected inline pre-tap privacy reassurance note below Smart Parse with AI."
        )
        firearmsPage.tapTag(E2eTags.AMMO_AI_PREVIEW_BTN)
        assertTrue(
            firearmsPage.isTextVisible("Redacted text sent to AI", timeoutSec = 6),
            "Expected redacted AI preview dialog to open."
        )
        assertTrue(
            firearmsPage.isTextVisible("MaxxTech", timeoutSec = 4),
            "Expected redacted preview to retain product line 'MaxxTech'."
        )
        assertFalse(
            firearmsPage.isTextVisible("jane.testbuyer@example.com", timeoutSec = 1),
            "Expected fake email to be stripped from AI preview."
        )
        assertFalse(
            firearmsPage.isTextVisible("Jane Testbuyer", timeoutSec = 1),
            "Expected fake Bill To name to be stripped from AI preview."
        )
        assertFalse(
            firearmsPage.isTextVisible("999 Test Lane", timeoutSec = 1),
            "Expected fake street address to be stripped from AI preview."
        )
        assertFalse(
            firearmsPage.isTextVisible("555-0199", timeoutSec = 1),
            "Expected fake phone number to be stripped from AI preview."
        )
        // Dismiss preview without invoking live cloud AI endpoint
        firearmsPage.tapText("Cancel", timeoutSec = 5)
        firearmsPage.waitTag(E2eTags.AMMO_SAVE_BTN, timeoutSec = 6)

        firearmsPage.tapTag(E2eTags.AMMO_SAVE_BTN)
        firearmsPage.waitTag(E2eTags.ammoBucketCard("9mm__defense"), timeoutSec = 10)

        // 3. Paste sanitized Ammo Hero × 2 Subsonic case + Shipping Insurance skip
        val subsonicOrder = """
            Order summary
            -------------
            Remington UMC Full Metal Jacket 147 Grain 9mm Luger 990 fps 000000000000 × 2
            1000
            ${'$'}521.98
            Shipping Insurance × 1
            1
            ${'$'}43.39
            Total
            ${'$'}572.87 USD
        """.trimIndent()
        firearmsPage.tapTag(E2eTags.AMMO_ADD_BTN)
        firearmsPage.tapTag(E2eTags.AMMO_ADD_MODE_RECEIPT)
        firearmsPage.tapTag(E2eTags.AMMO_PASTE_TOGGLE_BTN)
        firearmsPage.typeIntoTag(E2eTags.AMMO_PASTE_INPUT, subsonicOrder)
        firearmsPage.hideKeyboardSafe()
        firearmsPage.tapTag(E2eTags.AMMO_DETECT_BTN)
        firearmsPage.tapTag(E2eTags.AMMO_SAVE_BTN)
        firearmsPage.scrollToTag(E2eTags.ammoBucketCard("9mm__subsonic"), timeoutSec = 10)

        // 4. Expand history & test −50 quick adjust
        firearmsPage.scrollToTag(E2eTags.ammoBucketHistoryToggle("9mm__practice"), timeoutSec = 8).click()
        firearmsPage.scrollToTag(E2eTags.ammoBucketMinus50("9mm__practice"), timeoutSec = 8).click()
        firearmsPage.tapTag(E2eTags.ammoCaliberChip("9mm"))
        assertTrue(firearmsPage.isTagVisible(E2eTags.ammoBucketCard("9mm__practice"), timeoutSec = 6))
        firearmsPage.tapTag(E2eTags.AMMO_MODE_FIREARMS)
    }

    @Test
    @Order(20)
    fun `20 ammo session logger deduction, home reminder card, and cleanup`() {
        authPage.ensureSignedIn(config)
        shellPage.openDashboard()
        val note = "E2E Ammo Deduct $runTag"
        shellPage.openNewSessionLogger()
        sessionLoggerPage.waitOpen()
        sessionLoggerPage.selectLiveFire()
        sessionLoggerPage.setRoundsFired("50")
        sessionLoggerPage.hideKeyboardSafe()
        if (sessionLoggerPage.isTagVisible(E2eTags.ammoSessionChip("9mm__practice"), timeoutSec = 4)) {
            sessionLoggerPage.tapTag(E2eTags.ammoSessionChip("9mm__practice"))
        }
        sessionLoggerPage.setNotes(note)
        sessionLoggerPage.tapSave()
        assertTrue(shellPage.isTagVisible(E2eTags.NAV_DASHBOARD, timeoutSec = 10))

        // Clean up by deleting the session (restores deducted ammo rounds)
        shellPage.openSessionDetailByNote(note)
        shellPage.tapTag(E2eTags.SESSION_DETAIL_DELETE_BTN)
        assertTrue(shellPage.isTagVisible(E2eTags.NAV_DASHBOARD, timeoutSec = 10))

        // Verify Home low-stock reminder card works if any bucket is below threshold
        if (shellPage.isTagVisible(E2eTags.AMMO_HOME_CARD, timeoutSec = 2)) {
            shellPage.tapTag(E2eTags.AMMO_HOME_DISMISS_BTN)
            Thread.sleep(250)
            assertFalse(shellPage.isTagVisible(E2eTags.AMMO_HOME_CARD, timeoutSec = 2))
        }
    }

    @Test
    @Order(21)
    fun `21 range visit fee persists across edit, populates session cost, overrides, resets, and displays breakdown`() {
        authPage.ensureSignedIn(config)
        val rangeName = "E2E Cost Range $runTag"
        val sessionNote = "E2E Session Cost $runTag"
        var rangeCreated = false
        var sessionSaved = false

        try {
            // 1. Create range with no fee, then Edit it to add $25.00/visit (regression test for saveRange dropping visitFee)
            shellPage.openRanges()
            rangesPage.addRange(name = rangeName)
            rangeCreated = true

            rangesPage.openEditRange(rangeName)
            rangesPage.setVisitFeeInDialog("25.00", titleHint = "Edit")
            rangesPage.saveRangeDialog(rangeName)

            assertTrue(
                runCatching { rangesPage.scrollToText("$25.00/visit", timeoutSec = 8); true }.getOrDefault(false),
                "Expected '$25.00/visit' badge on range card after saving visit fee."
            )

            // Re-open Edit and confirm the fee persisted across Firestore round-trip
            rangesPage.openEditRange(rangeName)
            val persistedFee = rangesPage.readVisitFeeInDialog()
            assertTrue(
                persistedFee.contains("25"),
                "Expected visit fee input to retain '25' on re-open Edit, got '$persistedFee'."
            )
            rangesPage.cancelRangeDialog()

            // 2. Log Live Fire session picking that range -> verify pre-fill, live preview, override, and Reset
            shellPage.openDashboard()
            shellPage.openNewSessionLogger()
            sessionLoggerPage.waitOpen()
            sessionLoggerPage.selectLiveFire()
            sessionLoggerPage.selectSavedRange(rangeName)

            val prefilledFee = sessionLoggerPage.readRangeFee()
            assertTrue(
                prefilledFee.contains("25"),
                "Expected session range fee to pre-fill with '25' from '$rangeName', got '$prefilledFee'."
            )
            assertTrue(
                sessionLoggerPage.isTextVisible("Range $25.00", timeoutSec = 5),
                "Expected live cost preview to show 'Range $25.00'."
            )
            assertTrue(
                sessionLoggerPage.isTextVisible("Total $", timeoutSec = 4),
                "Expected live cost preview to show 'Total $'."
            )

            // Override fee to 35.00 -> verify Reset appears and restores 25
            sessionLoggerPage.setRangeFee("35.00")
            assertTrue(
                sessionLoggerPage.isTextVisible("Range $35.00", timeoutSec = 5),
                "Expected live cost preview to update to 'Range $35.00' after override."
            )
            assertTrue(
                sessionLoggerPage.isTextVisible("Reset", timeoutSec = 5),
                "Expected 'Reset' button after overriding range fee."
            )
            sessionLoggerPage.tapText("Reset", timeoutSec = 5)
            val resetFee = sessionLoggerPage.readRangeFee()
            assertTrue(
                resetFee.contains("25"),
                "Expected tapping Reset to restore range fee '25', got '$resetFee'."
            )

            // Override back to 35.00 and optionally link 9mm practice ammo for combined Range + Ammo cost
            sessionLoggerPage.setRangeFee("35.00")
            sessionLoggerPage.setRoundsFired("50")
            sessionLoggerPage.hideKeyboardSafe()
            val linkedAmmo = runCatching {
                sessionLoggerPage.scrollToTag(E2eTags.ammoSessionChip("9mm__practice"), timeoutSec = 4).click()
                true
            }.getOrDefault(false)
            if (linkedAmmo) {
                sessionLoggerPage.scrollToTop()
                assertTrue(
                    runCatching { sessionLoggerPage.scrollToText("Ammo $", timeoutSec = 6); true }.getOrDefault(false),
                    "Expected live session cost preview to include 'Ammo $' when linked to 9mm Practice."
                )
            }
            sessionLoggerPage.setNotes(sessionNote)
            sessionLoggerPage.tapSave()
            sessionSaved = true
            assertTrue(shellPage.isTagVisible(E2eTags.NAV_DASHBOARD, timeoutSec = 10))

            // 3. Verify Home rollup shows Spend: $ and Session Detail shows Range $35.00 + Total $
            shellPage.scrollToTop()
            assertTrue(
                runCatching { shellPage.scrollToText("Spend: $", timeoutSec = 8); true }.getOrDefault(false),
                "Expected Dashboard rollup card to show 'Spend: $' after saving session with cost."
            )
            shellPage.openSessionDetailByNote(sessionNote)
            assertTrue(
                shellPage.isTextVisible("Range $35.00", timeoutSec = 5),
                "Expected Session Detail breakdown to show 'Range $35.00'."
            )
            assertTrue(
                shellPage.isTextVisible("Total $", timeoutSec = 4),
                "Expected Session Detail breakdown to show 'Total $'."
            )
            if (linkedAmmo) {
                assertTrue(
                    shellPage.isTextVisible("Ammo $", timeoutSec = 4),
                    "Expected Session Detail breakdown to show 'Ammo $'."
                )
            }

            // 4. Clean up saved session (restores deducted ammo rounds)
            shellPage.tapTag(E2eTags.SESSION_DETAIL_DELETE_BTN)
            sessionSaved = false
            assertTrue(shellPage.isTagVisible(E2eTags.NAV_DASHBOARD, timeoutSec = 10))
        } finally {
            if (sessionSaved) {
                runCatching {
                    shellPage.openDashboard()
                    shellPage.openSessionDetailByNote(sessionNote)
                    shellPage.tapTag(E2eTags.SESSION_DETAIL_DELETE_BTN)
                }
            }
            if (rangeCreated) {
                runCatching {
                    shellPage.openRanges()
                    rangesPage.deleteRange(rangeName)
                }
            }
        }
    }

    private fun loadTestResource(name: String): java.io.File {
        val stream = javaClass.classLoader.getResourceAsStream(name)
            ?: error("Missing test resource '$name' on classpath.")
        val tmp = java.io.File.createTempFile("rv_e2e_", "_$name")
        tmp.deleteOnExit()
        stream.use { input -> tmp.outputStream().use { output -> input.copyTo(output) } }
        return tmp
    }
}
