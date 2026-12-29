package com.rangevault.domain

import com.rangevault.model.CaliberSpec
import com.rangevault.model.Firearm
import com.rangevault.model.FirearmType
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

    @Test
    fun firearmTypeDefaultsToPistolForLegacyDocsAndRoundTripsRifleAndShotgun() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val legacyJson = """{"id":"g19","name":"Glock 19","caliber":"9mm","isActive":true}"""
        val legacy = json.decodeFromString<Firearm>(legacyJson)
        assertEquals(FirearmType.PISTOL, legacy.firearmType)

        val rifle = Firearm(id = "ar15", name = "DDM4 V7", caliber = "5.56 / .223", firearmType = FirearmType.RIFLE)
        val shotgun = Firearm(id = "m4", name = "Benelli M4", caliber = "12 ga", firearmType = FirearmType.SHOTGUN)
        assertEquals(FirearmType.RIFLE, json.decodeFromString<Firearm>(json.encodeToString(rifle)).firearmType)
        assertEquals(FirearmType.SHOTGUN, json.decodeFromString<Firearm>(json.encodeToString(shotgun)).firearmType)

        assertEquals(CaliberSpec.CAL_223_556, CaliberSpec.fromCaliberString("5.56 / .223"))
        assertEquals(CaliberSpec.CAL_SHOTGUN_12GA, CaliberSpec.fromCaliberString("12 ga"))
        assertEquals(CaliberSpec.CAL_SHOTGUN_20GA, CaliberSpec.fromCaliberString("20 Gauge"))
        assertEquals(CaliberSpec.CAL_223_556.label, CaliberSpec.fromCaliberString("5.56").label)
    }

    @Test
    fun catalogAndCalibersFilterByFirearmType() {
        val shotgunMakes = FirearmCatalog.manufacturerNamesForType(FirearmType.SHOTGUN)
        listOf("Benelli", "Beretta", "Browning", "CZ", "Franchi", "Mossberg", "Remington", "Stoeger", "Winchester").forEach { make ->
            assertTrue(make in shotgunMakes, "Expected shotgun manufacturer '$make'")
        }
        listOf("Glock", "Staccato", "Canik", "Tikka", "BCM").forEach { make ->
            assertFalse(make in shotgunMakes, "Did not expect non-shotgun manufacturer '$make' in Shotgun list")
        }

        val berettaShotguns = FirearmCatalog.modelsForManufacturer("Beretta", FirearmType.SHOTGUN).map { it.model }
        assertTrue("1301 Tactical" in berettaShotguns)
        assertTrue("A300 Ultima Patrol" in berettaShotguns)
        assertTrue("A400 Xplor" in berettaShotguns)
        assertTrue("686 Silver Pigeon" in berettaShotguns)
        assertFalse("92FS" in berettaShotguns)

        val berettaPistols = FirearmCatalog.modelsForManufacturer("Beretta", FirearmType.PISTOL).map { it.model }
        assertTrue("92FS" in berettaPistols)
        assertFalse("1301 Tactical" in berettaPistols)

        val rifleMakes = FirearmCatalog.manufacturerNamesForType(FirearmType.RIFLE)
        listOf("Daniel Defense", "Tikka", "Ruger", "Colt", "Winchester").forEach { make ->
            assertTrue(make in rifleMakes, "Expected rifle manufacturer '$make'")
        }
        listOf("Glock", "Mossberg", "Benelli").forEach { make ->
            assertFalse(make in rifleMakes, "Did not expect non-rifle manufacturer '$make' in Rifle list")
        }

        val shotgunCalibers = RangePresetCatalog.calibersForType(FirearmType.SHOTGUN)
        assertTrue("12 ga" in shotgunCalibers)
        assertTrue("20 ga" in shotgunCalibers)
        assertFalse("9mm" in shotgunCalibers)
    }
}
