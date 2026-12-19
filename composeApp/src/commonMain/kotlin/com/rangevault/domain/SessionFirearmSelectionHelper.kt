package com.rangevault.domain

import com.rangevault.model.Firearm
import com.rangevault.model.FirearmEntry

/**
 * Keeps firearm entries unique within a single training session across both the
 * "Add Firearm" menu and each card's inline firearm switcher.
 */
object SessionFirearmSelectionHelper {

    fun availableToAdd(
        activeFirearms: List<Firearm>,
        entries: List<FirearmEntry>
    ): List<Firearm> {
        val usedIds = entries.mapTo(HashSet()) { it.firearmId }
        return activeFirearms.filter { it.id !in usedIds }
    }

    fun switchableForEntry(
        activeFirearms: List<Firearm>,
        entries: List<FirearmEntry>,
        entryIndex: Int
    ): List<Firearm> {
        val otherUsedIds = entries
            .filterIndexed { i, _ -> i != entryIndex }
            .mapTo(HashSet()) { it.firearmId }
        return activeFirearms.filter { it.id !in otherUsedIds }
    }

    fun hasDuplicateFirearms(entries: List<FirearmEntry>): Boolean {
        return entries.map { it.firearmId }.distinct().size < entries.size
    }
}
