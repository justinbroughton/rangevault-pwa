package com.rangevault.domain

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
}
