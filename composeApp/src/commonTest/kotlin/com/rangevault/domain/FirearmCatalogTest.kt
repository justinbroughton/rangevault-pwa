package com.rangevault.domain

import com.rangevault.model.Firearm
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class FirearmCatalogTest {

    @Test
    fun catalogIncludesStaccatoHdP4AndComputesDefaultNickname() {
        val mfg = FirearmCatalog.findManufacturerMatch("staccato")
        assertEquals("Staccato", mfg)
        val model = FirearmCatalog.findModelMatch("Staccato", "HD P4")
        assertNotNull(model)
        assertEquals("9mm", model.defaultCaliber)
        assertEquals("Staccato HD P4", FirearmCatalog.defaultNickname("Staccato", "HD P4"))
        assertEquals("Custom Maker", FirearmCatalog.defaultNickname("Custom Maker", ""))
    }

    @Test
    fun firearmIsBorrowedOrRentedDefaultsFalseForLegacyDocsAndSerializesTrue() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val legacyJson = """{"id":"vp9","name":"HK VP9","caliber":"9mm","isActive":true}"""
        val legacy = json.decodeFromString<Firearm>(legacyJson)
        assertFalse(legacy.isBorrowedOrRented)

        val borrowed = Firearm(
            id = "justins-staccato",
            name = "Justin's Staccato",
            manufacturer = "Staccato",
            model = "HD P4",
            caliber = "9mm",
            isDefault = true,
            isBorrowedOrRented = true
        )
        val roundTripped = json.decodeFromString<Firearm>(json.encodeToString(borrowed))
        assertTrue(roundTripped.isBorrowedOrRented)
        assertTrue(roundTripped.isDefault)
        assertEquals("Justin's Staccato", roundTripped.name)
    }
}
