package com.rangevault.state

import com.rangevault.data.DemoRangeRepository
import com.rangevault.domain.DeveloperAccess
import com.rangevault.model.Firearm
import com.rangevault.model.RangeLocation
import com.rangevault.model.UserProfile
import com.rangevault.platform.PlatformBridge
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class OnboardingAndNearbyRangesTest {

    @Test
    fun developerEmailGateRejectsRegularAndBlankEmails() {
        assertFalse(DeveloperAccess.isDeveloperEmail(null))
        assertFalse(DeveloperAccess.isDeveloperEmail(""))
        assertFalse(DeveloperAccess.isDeveloperEmail("   "))
        assertFalse(DeveloperAccess.isDeveloperEmail("regular.user@example.com"))
    }

    @Test
    fun emptySandboxRepositoryStartsBlankWithOnlyPinnedHome() {
        val repo = DemoRangeRepository(startEmpty = true, isDeveloper = true)
        assertTrue(repo.firearms.value.isEmpty())
        assertTrue(repo.sessions.value.isEmpty())
        assertEquals(1, repo.ranges.value.size)
        assertTrue(repo.ranges.value.first().isHome)
        assertTrue(repo.user.value?.isDeveloper == true)
        assertTrue(repo.user.value?.isDemoMode == true)
    }

    @Test
    fun nonDeveloperCannotEnterDeveloperSandbox() = runTest(UnconfinedTestDispatcher()) {
        val vm = RangeVaultViewModel(scope = backgroundScope)
        vm.enterDemoMode() // regular demo user: isDeveloper = false
        assertFalse(vm.uiState.value.user?.isDeveloper == true)

        vm.enterDeveloperSandbox(startEmpty = true)
        assertFalse(vm.uiState.value.isSandboxMode)
    }

    @Test
    fun sandboxLocationSteppingAndIsolatedPrefsDoNotLeak() = runTest(UnconfinedTestDispatcher()) {
        PlatformBridge.setLocalBoolPref("onboarding_dont_ask_location", false)
        PlatformBridge.setLocalBoolPref("onboarding_dismissed_ranges_tab", false)

        // Verify empty sandbox repository + isolated preference behavior when toggling flags
        val emptyRepo = DemoRangeRepository(startEmpty = true, isDeveloper = true)
        emptyRepo.saveFirearm(
            Firearm(name = "Sandbox Glock 19", manufacturer = "Glock", model = "19", caliber = "9mm")
        ).getOrThrow()
        assertEquals(1, emptyRepo.firearms.value.size)

        // Fresh empty sandbox repo has zero leftover firearms
        val resetRepo = DemoRangeRepository(startEmpty = true, isDeveloper = true)
        assertTrue(resetRepo.firearms.value.isEmpty())

        // Verify SandboxLocationMode cycling order: OFF -> FOREGROUND -> REAL -> OFF
        assertEquals(SandboxLocationMode.FOREGROUND, SandboxLocationMode.OFF.next())
        assertEquals(SandboxLocationMode.REAL, SandboxLocationMode.FOREGROUND.next())
        assertEquals(SandboxLocationMode.OFF, SandboxLocationMode.REAL.next())
    }

    @Test
    fun locationPromptDontAskAgainPersistsAcrossSessions() = runTest {
        PlatformBridge.setLocalBoolPref("onboarding_dont_ask_location", false)
        PlatformBridge.setLocalBoolPref("onboarding_dismissed_ranges_tab", false)

        val vm = RangeVaultViewModel(scope = this)
        assertFalse(vm.uiState.value.dontAskLocationPrompt)
        assertFalse(vm.uiState.value.dismissedLocationPromptThisSession)

        // Dismiss for this session only (checkbox unchecked)
        vm.dismissLocationPrompt(dontAskAgain = false)
        assertFalse(vm.uiState.value.dontAskLocationPrompt)
        assertTrue(vm.uiState.value.dismissedLocationPromptThisSession)
        assertFalse(PlatformBridge.getLocalBoolPref("onboarding_dont_ask_location", false))

        // Dismiss with "Don't ask me again" checked -> persisted
        vm.dismissLocationPrompt(dontAskAgain = true)
        assertTrue(vm.uiState.value.dontAskLocationPrompt)
        assertTrue(PlatformBridge.getLocalBoolPref("onboarding_dont_ask_location", false))

        // Ranges tab prompt dismissal persists
        vm.dismissRangesTabPrompt()
        assertTrue(vm.uiState.value.dismissedRangesTabPrompt)
        assertTrue(PlatformBridge.getLocalBoolPref("onboarding_dismissed_ranges_tab", false))

        // Import sessions prompt dismissal persists & Settings CSV focus flag toggles cleanly
        vm.dismissImportSessionsPrompt()
        assertTrue(vm.uiState.value.dismissedImportSessionsPrompt)
        assertTrue(PlatformBridge.getLocalBoolPref("onboarding_dismissed_import_prompt", false))

        vm.openSettings(focusCsvImport = true)
        assertTrue(vm.uiState.value.isSettingsOpen)
        assertTrue(vm.uiState.value.settingsFocusCsvImport)
        vm.clearSettingsCsvFocus()
        assertFalse(vm.uiState.value.settingsFocusCsvImport)
        vm.closeSettings()
        assertFalse(vm.uiState.value.isSettingsOpen)

        // Cleanup shared test prefs
        PlatformBridge.setLocalBoolPref("onboarding_dont_ask_location", false)
        PlatformBridge.setLocalBoolPref("onboarding_dismissed_ranges_tab", false)
        PlatformBridge.setLocalBoolPref("onboarding_dismissed_import_prompt", false)
    }

    @Test
    fun saveMultipleRangesPersistsAllSelectedAndDismissesDiscoveryCard() = runTest(UnconfinedTestDispatcher()) {
        val vm = RangeVaultViewModel(scope = backgroundScope)
        vm.enterDemoMode()

        val initialCount = vm.uiState.value.shootingRanges.size
        assertTrue(vm.uiState.value.hasLoadedInitialData)

        vm.saveMultipleRanges(
            listOf(
                RangeLocation(
                    name = "Livermore Rod & Gun Club",
                    address = "4000 Dagnino Rd, Livermore, CA",
                    latitude = 37.7212,
                    longitude = -121.7410,
                    radiusFeet = 500,
                    autoTrackEnabled = true
                ),
                RangeLocation(
                    name = "San Leandro Rifle & Pistol",
                    address = "3001 Davis St, San Leandro, CA",
                    latitude = 37.7077,
                    longitude = -122.1920,
                    radiusFeet = 500,
                    autoTrackEnabled = true
                )
            )
        )

        assertEquals(initialCount + 2, vm.uiState.value.shootingRanges.size)
        assertFalse(vm.uiState.value.nearbyRangesVisible)
        assertTrue(vm.uiState.value.nearbyRangesDismissed)
    }

    @Test
    fun billingSyncSkipsColdStartNullAndSyncsSignInAndSignOut() {
        val demoUser = UserProfile(uid = "demo-user", displayName = "Demo", isDemoMode = true)
        val liveUser1 = UserProfile(uid = "u1", displayName = "User 1", isDemoMode = false)
        val liveUser2 = UserProfile(uid = "u2", displayName = "User 2", isDemoMode = false)

        assertEquals(false to null, resolveBillingUidToSync(null, null))
        assertEquals(false to null, resolveBillingUidToSync(null, demoUser))
        assertEquals(true to "u1", resolveBillingUidToSync(null, liveUser1))
        assertEquals(false to "u1", resolveBillingUidToSync("u1", liveUser1))
        assertEquals(true to null, resolveBillingUidToSync("u1", null))
        assertEquals(true to null, resolveBillingUidToSync("u1", demoUser))
        assertEquals(true to "u2", resolveBillingUidToSync("u1", liveUser2))
    }

    @Test
    fun visitingRangesTabWithFirearmMarksStep2VisitedSoStep3CanAdvanceOffline() = runTest(UnconfinedTestDispatcher()) {
        PlatformBridge.setLocalBoolPref("onboarding_dismissed_ranges_tab", false)
        val vm = RangeVaultViewModel(scope = backgroundScope)
        vm.enterDemoMode()
        assertTrue(vm.uiState.value.firearms.isNotEmpty())
        assertFalse(vm.uiState.value.dismissedRangesTabPrompt)

        // Opening Ranges tab even offline without adding a range marks Step 2 visited
        vm.selectTab(AppTab.RANGES)
        assertTrue(vm.uiState.value.dismissedRangesTabPrompt)

        // Cleanup shared test pref
        PlatformBridge.setLocalBoolPref("onboarding_dismissed_ranges_tab", false)
    }
}
