package com.rangevault.i18n

import com.rangevault.model.ServiceType
import com.rangevault.model.SessionType
import com.rangevault.model.SyncStatus
import com.rangevault.platform.PlatformBridge
import com.rangevault.state.AppTab
import com.rangevault.state.RangeVaultViewModel
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LocalizationTest {

    @Test
    fun appLanguageResolvesAutoEnglishAndSpanish() {
        assertTrue(AppLanguage.AUTO.resolvesToSpanish("es"))
        assertTrue(AppLanguage.AUTO.resolvesToSpanish("es-MX"))
        assertTrue(AppLanguage.AUTO.resolvesToSpanish("ES_US"))
        assertFalse(AppLanguage.AUTO.resolvesToSpanish("en"))
        assertFalse(AppLanguage.AUTO.resolvesToSpanish("fr"))

        assertFalse(AppLanguage.ENGLISH.resolvesToSpanish("es-MX"))
        assertTrue(AppLanguage.SPANISH.resolvesToSpanish("en-US"))
    }

    @Test
    fun spanishLabelsCoverCoreTabsEnumsAndSyncStatus() {
        assertEquals("Inicio", AppTab.DASHBOARD.localizedShortTitle(true))
        assertEquals("Registro", AppTab.LOG.localizedShortTitle(true))
        assertEquals("Gráficas", AppTab.ANALYTICS.localizedShortTitle(true))
        assertEquals("Campos", AppTab.RANGES.localizedShortTitle(true))
        assertEquals("Armas", AppTab.FIREARMS.localizedShortTitle(true))
        assertEquals("Ajustes", AppTab.DATA.localizedShortTitle(true))

        assertEquals("Fuego real", SessionType.LIVE_FIRE.localizedLabel(true))
        assertEquals("Tiro en seco", SessionType.DRY_FIRE.localizedLabel(true))
        assertEquals("Limpieza", ServiceType.CLEANING.localizedLabel(true))
        assertEquals("Sincronizado", SyncStatus(isOnline = true).localizedDisplayText(true))
        assertEquals("Demo local", SyncStatus(isOnline = true, isDemoMode = true).localizedDisplayText(true))
    }

    @Test
    fun viewModelPersistsLanguagePreferenceAndUpdatesImmediately() = runTest(UnconfinedTestDispatcher()) {
        PlatformBridge.setLocalStringPref(PREF_APP_LANGUAGE, AppLanguage.AUTO.storageKey)
        val vm = RangeVaultViewModel(scope = backgroundScope)

        vm.setAppLanguage(AppLanguage.SPANISH)
        assertEquals(AppLanguage.SPANISH, vm.uiState.value.appLanguage)
        assertTrue(vm.uiState.value.isSpanish)
        assertEquals("es", PlatformBridge.getLocalStringPref(PREF_APP_LANGUAGE, ""))

        vm.setAppLanguage(AppLanguage.ENGLISH)
        assertEquals(AppLanguage.ENGLISH, vm.uiState.value.appLanguage)
        assertFalse(vm.uiState.value.isSpanish)
        assertEquals("en", PlatformBridge.getLocalStringPref(PREF_APP_LANGUAGE, ""))

        // Cleanup
        PlatformBridge.setLocalStringPref(PREF_APP_LANGUAGE, AppLanguage.AUTO.storageKey)
    }
}
