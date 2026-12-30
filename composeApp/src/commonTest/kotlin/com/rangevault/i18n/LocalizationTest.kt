package com.rangevault.i18n

import com.rangevault.platform.PlatformBridge
import com.rangevault.state.RangeVaultViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class LocalizationTest {

    private val testDispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        PlatformBridge.testDeviceLanguageCode = "en-US"
        PlatformBridge.setLocalStringPref(PREF_APP_LANGUAGE, AppLanguage.AUTO.storageKey)
    }

    @AfterTest
    fun tearDown() {
        PlatformBridge.testDeviceLanguageCode = "en-US"
        PlatformBridge.setLocalStringPref(PREF_APP_LANGUAGE, AppLanguage.AUTO.storageKey)
        Dispatchers.resetMain()
    }

    @Test
    fun resolvesAll12LatinLocalesFromDevicePrefix() {
        assertEquals(AppLocale.ES, AppLocale.fromDeviceCode("es-MX"))
        assertEquals(AppLocale.PT, AppLocale.fromDeviceCode("pt-BR"))
        assertEquals(AppLocale.FR, AppLocale.fromDeviceCode("fr-CA"))
        assertEquals(AppLocale.DE, AppLocale.fromDeviceCode("de-AT"))
        assertEquals(AppLocale.IT, AppLocale.fromDeviceCode("it-IT"))
        assertEquals(AppLocale.PL, AppLocale.fromDeviceCode("pl-PL"))
        assertEquals(AppLocale.CS, AppLocale.fromDeviceCode("cs-CZ"))
        assertEquals(AppLocale.NL, AppLocale.fromDeviceCode("nl-BE"))
        assertEquals(AppLocale.SV, AppLocale.fromDeviceCode("sv-SE"))
        assertEquals(AppLocale.NB, AppLocale.fromDeviceCode("nb-NO"))
        assertEquals(AppLocale.NB, AppLocale.fromDeviceCode("no"))
        assertEquals(AppLocale.NB, AppLocale.fromDeviceCode("nn-NO"))
        assertEquals(AppLocale.FI, AppLocale.fromDeviceCode("fi-FI"))
        // Unsupported languages fall back cleanly to English
        assertEquals(AppLocale.EN, AppLocale.fromDeviceCode("ja-JP"))
        assertEquals(AppLocale.EN, AppLocale.fromDeviceCode("zh-CN"))
        assertEquals(AppLocale.EN, AppLocale.fromDeviceCode(""))
    }

    @Test
    fun explicitOverrideBeatsDeviceLocale() {
        assertEquals(AppLocale.DE, AppLanguage.GERMAN.resolve("es-MX"))
        assertEquals(AppLocale.EN, AppLanguage.ENGLISH.resolve("fr-FR"))
        assertEquals(AppLocale.FI, AppLanguage.AUTO.resolve("fi-FI"))
        assertEquals(AppLocale.NB, AppLanguage.fromStorageKey("no").resolve("en-US"))
    }

    @Test
    fun viewModelLanguageOverrideUpdatesActiveLocaleAndPersists() {
        PlatformBridge.testDeviceLanguageCode = "en-US"
        val vm = RangeVaultViewModel()

        vm.setAppLanguage(AppLanguage.GERMAN)
        assertEquals(AppLanguage.GERMAN, vm.uiState.value.appLanguage)
        assertEquals(AppLocale.DE, vm.uiState.value.activeLocale)
        assertEquals("de", PlatformBridge.getLocalStringPref(PREF_APP_LANGUAGE, ""))

        vm.setAppLanguage(AppLanguage.SPANISH)
        assertEquals(AppLocale.ES, vm.uiState.value.activeLocale)

        vm.setAppLanguage(AppLanguage.AUTO)
        assertEquals(AppLocale.EN, vm.uiState.value.activeLocale)
    }

    @Test
    fun localizedDrillNameTranslatesBuiltInPresetsAndPreservesCustomNames() {
        val enDraw = com.rangevault.domain.DryFireTimerEngine.defaultDrillPresets(AppLocale.EN).first()
        val deDraw = com.rangevault.domain.DryFireTimerEngine.defaultDrillPresets(AppLocale.DE).first()
        val frReload = com.rangevault.domain.DryFireTimerEngine.defaultDrillPresets(AppLocale.FR)[1]
        val enReload = com.rangevault.domain.DryFireTimerEngine.defaultDrillPresets(AppLocale.EN)[1]

        // Cross-language round-trip on saved preset names
        assertEquals(deDraw, com.rangevault.domain.DryFireTimerEngine.localizedDrillName(enDraw, AppLocale.DE))
        assertEquals(enDraw, com.rangevault.domain.DryFireTimerEngine.localizedDrillName(deDraw, AppLocale.EN))
        assertEquals(enReload, com.rangevault.domain.DryFireTimerEngine.localizedDrillName(frReload, AppLocale.EN))
        // Legacy Spanish preset spelling maps cleanly too
        assertEquals(enDraw, com.rangevault.domain.DryFireTimerEngine.localizedDrillName("Desenfunde al primer tiro", AppLocale.EN))
        // Custom user-entered drill names remain untouched
        assertEquals("Bill Drill @ 7 yd", com.rangevault.domain.DryFireTimerEngine.localizedDrillName("Bill Drill @ 7 yd", AppLocale.DE))
    }
}
