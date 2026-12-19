package com.rangevault.domain

import com.rangevault.model.Firearm
import com.rangevault.model.FirearmEntry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SessionFirearmSelectionHelperTest {

    private val gunA = Firearm(id = "gun-a", name = "Alpha", caliber = "9mm")
    private val gunB = Firearm(id = "gun-b", name = "Bravo", caliber = "9mm")
    private val gunC = Firearm(id = "gun-c", name = "Charlie", caliber = ".45 ACP")

    private fun entry(firearm: Firearm) = FirearmEntry(
        firearmId = firearm.id,
        firearmNameSnapshot = firearm.name
    )

    @Test
    fun availableToAddExcludesAlreadyAddedFirearmsAndBecomesEmptyWhenAllAdded() {
        val active = listOf(gunA, gunB, gunC)

        assertEquals(
            listOf(gunA, gunB, gunC),
            SessionFirearmSelectionHelper.availableToAdd(active, emptyList())
        )
        assertEquals(
            listOf(gunB, gunC),
            SessionFirearmSelectionHelper.availableToAdd(active, listOf(entry(gunA)))
        )
        assertEquals(
            listOf(gunC),
            SessionFirearmSelectionHelper.availableToAdd(active, listOf(entry(gunA), entry(gunB)))
        )
        assertTrue(
            SessionFirearmSelectionHelper.availableToAdd(
                active,
                listOf(entry(gunA), entry(gunB), entry(gunC))
            ).isEmpty()
        )
    }

    @Test
    fun switchableForEntryExcludesOtherCardsButKeepsCurrentAndUnused() {
        val active = listOf(gunA, gunB, gunC)
        val entries = listOf(entry(gunA), entry(gunB))

        assertEquals(
            listOf(gunA, gunC),
            SessionFirearmSelectionHelper.switchableForEntry(active, entries, entryIndex = 0)
        )
        assertEquals(
            listOf(gunB, gunC),
            SessionFirearmSelectionHelper.switchableForEntry(active, entries, entryIndex = 1)
        )

        // When all active firearms are already assigned, each card only keeps itself (no dropdown needed)
        val allEntries = listOf(entry(gunA), entry(gunB), entry(gunC))
        assertEquals(
            listOf(gunB),
            SessionFirearmSelectionHelper.switchableForEntry(active, allEntries, entryIndex = 1)
        )
    }

    @Test
    fun hasDuplicateFirearmsDetectsSharedFirearmIds() {
        assertFalse(SessionFirearmSelectionHelper.hasDuplicateFirearms(emptyList()))
        assertFalse(SessionFirearmSelectionHelper.hasDuplicateFirearms(listOf(entry(gunA), entry(gunB))))
        assertTrue(SessionFirearmSelectionHelper.hasDuplicateFirearms(listOf(entry(gunA), entry(gunB), entry(gunA))))
    }
}
