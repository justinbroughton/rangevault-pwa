package com.rangevault.state

import com.rangevault.model.RangeLocation
import com.rangevault.platform.PlatformBridge
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class OnboardingAndNearbyRangesTest {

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

        // Cleanup shared test prefs
        PlatformBridge.setLocalBoolPref("onboarding_dont_ask_location", false)
        PlatformBridge.setLocalBoolPref("onboarding_dismissed_ranges_tab", false)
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
}
