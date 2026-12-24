package com.rangevault.domain

import com.rangevault.model.DrillEntry
import com.rangevault.model.FirearmEntry
import com.rangevault.model.Session
import com.rangevault.model.SessionPhoto
import com.rangevault.model.SessionType
import com.rangevault.model.TargetAnalysis
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RangePresetCatalogTest {

    @Test
    fun holstersCatalogIncludesFourBrothersAndWeThePeople() {
        assertTrue(RangePresetCatalog.COMMON_HOLSTERS.contains("Four Brothers"))
        assertTrue(RangePresetCatalog.COMMON_HOLSTERS.contains("We The People"))
    }

    @Test
    fun maintenanceProductsCatalogIncludesFrogLube() {
        assertTrue(RangePresetCatalog.COMMON_MAINTENANCE_PRODUCTS.contains("FrogLube"))
    }

    @Test
    fun ammoGrainsAdaptToCaliber() {
        assertEquals(listOf(115, 124, 147, 150), RangePresetCatalog.ammoGrainsForCaliber("9mm"))
        assertEquals(listOf(185, 200, 230), RangePresetCatalog.ammoGrainsForCaliber(".45 ACP"))
        assertEquals(listOf(36, 38, 40), RangePresetCatalog.ammoGrainsForCaliber(".22 LR"))
        assertEquals(listOf(55, 62, 69, 77), RangePresetCatalog.ammoGrainsForCaliber("5.56 / .223"))
        assertEquals(listOf(147, 150, 168, 175), RangePresetCatalog.ammoGrainsForCaliber(".308 Win"))
        assertTrue(RangePresetCatalog.ammoGrainsForCaliber("UnknownWildcat").isNotEmpty())
    }

    @Test
    fun mergeHistoryWithPresetsPrioritizesHistoryAndDeduplicatesCaseInsensitively() {
        val merged = RangePresetCatalog.mergeHistoryWithPresets(
            history = listOf("  My Custom Brand  ", "federal", ""),
            presets = listOf("Blazer Brass", "Federal", "Speer Lawman")
        )
        assertEquals(
            listOf("My Custom Brand", "federal", "Blazer Brass", "Speer Lawman"),
            merged
        )
    }

    @Test
    fun mergeNumericHistoryWithPresetsFiltersDeduplicatesAndSortsNumerically() {
        val merged = RangePresetCatalog.mergeNumericHistoryWithPresets(
            history = listOf(12, 0, -5, 100, 15, 12),
            presets = listOf(10, 15, 25, 0)
        )
        assertEquals(listOf("10", "12", "15", "25", "100"), merged)
    }

    @Test
    fun buildAutocompleteMemoryExtractsCustomAmmoTypesGrainsAndTargetDistances() {
        val sessions = listOf(
            Session(
                id = "s1",
                sessionDate = "2026-12-20",
                sessionType = SessionType.LIVE_FIRE,
                firearmEntries = listOf(
                    FirearmEntry(
                        firearmId = "g1",
                        firearmNameSnapshot = "Glock 19",
                        roundsFired = 100,
                        ammoGrain = 135,
                        ammoType = " +P JHP ",
                        drills = listOf(
                            DrillEntry(name = "Bill Drill", distanceYds = 12),
                            DrillEntry(name = "Zero Check", distanceYds = 0)
                        )
                    )
                ),
                photos = listOf(
                    SessionPhoto(photoId = "p1", distanceYds = 18),
                    SessionPhoto(photoId = "p2", distanceYds = 15, analysis = TargetAnalysis(distanceYds = 22))
                )
            )
        )

        val memory = RoundCountCalculator.buildAutocompleteMemory(sessions)
        assertEquals(listOf("+P JHP"), memory.ammoTypes)
        assertEquals(listOf(135), memory.ammoGrains)
        assertEquals(listOf(12, 18, 22), memory.targetDistancesYds)
    }
}
