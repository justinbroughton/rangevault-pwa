package com.rangevault.data

import com.rangevault.model.FirearmEntry
import com.rangevault.model.MaintenanceLog
import com.rangevault.model.ServiceType
import com.rangevault.model.Session
import com.rangevault.model.SessionType
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DemoRepositoryTest {

    @Test
    fun savingEditingDeletingSessionsAndLoggingCleaningKeepsCountersExact() = runTest {
        val repo = DemoRangeRepository(todayProvider = { "2026-12-10" })
        val staccatoBefore = repo.firearms.value.first { it.id == "staccato-hd-p4" }
        val startLifetime = staccatoBefore.lifetimeRounds
        val startSinceClean = staccatoBefore.roundsSinceCleaning

        // Create session (+150 rounds)
        val saved = repo.saveSession(
            Session(
                sessionDate = "2026-12-10",
                sessionType = SessionType.LIVE_FIRE,
                location = "Indoor Tactical Range",
                firearmEntries = listOf(
                    FirearmEntry(
                        firearmId = "staccato-hd-p4",
                        firearmNameSnapshot = "Staccato HD P4",
                        roundsFired = 150
                    )
                )
            )
        ).getOrThrow()

        val afterCreate = repo.firearms.value.first { it.id == "staccato-hd-p4" }
        assertEquals(startLifetime + 150, afterCreate.lifetimeRounds)
        assertEquals(startSinceClean + 150, afterCreate.roundsSinceCleaning)

        // Edit session (150 -> 200 = +50 delta)
        repo.saveSession(
            saved.copy(
                firearmEntries = listOf(
                    FirearmEntry(
                        firearmId = "staccato-hd-p4",
                        firearmNameSnapshot = "Staccato HD P4",
                        roundsFired = 200
                    )
                )
            )
        ).getOrThrow()

        val afterEdit = repo.firearms.value.first { it.id == "staccato-hd-p4" }
        assertEquals(startLifetime + 200, afterEdit.lifetimeRounds)
        assertEquals(startSinceClean + 200, afterEdit.roundsSinceCleaning)

        // Delete session (-200 delta)
        repo.deleteSession(saved.id).getOrThrow()
        val afterDelete = repo.firearms.value.first { it.id == "staccato-hd-p4" }
        assertEquals(startLifetime, afterDelete.lifetimeRounds)
        assertEquals(startSinceClean, afterDelete.roundsSinceCleaning)

        // Log CLEANING resets roundsSinceCleaning to 0
        repo.logMaintenance(
            MaintenanceLog(
                firearmId = "staccato-hd-p4",
                firearmNameSnapshot = "Staccato HD P4",
                serviceDate = "2026-12-10",
                serviceType = ServiceType.CLEANING,
                productsUsed = "Slip 2000"
            )
        ).getOrThrow()

        val afterClean = repo.firearms.value.first { it.id == "staccato-hd-p4" }
        assertEquals(0, afterClean.roundsSinceCleaning)
        assertEquals(startLifetime, afterClean.lifetimeRounds)

        // Edit baselineRounds (+200) adjusts lifetimeRounds by exact delta
        repo.saveFirearm(afterClean.copy(baselineRounds = afterClean.baselineRounds + 200)).getOrThrow()
        val afterBaseline = repo.firearms.value.first { it.id == "staccato-hd-p4" }
        assertEquals(startLifetime + 200, afterBaseline.lifetimeRounds)
    }

    @Test
    fun offlineToggleQueuesWritesAndFlushesWhenOnline() = runTest {
        val repo = DemoRangeRepository(todayProvider = { "2026-12-10" })
        assertTrue(repo.syncStatus.value.isOnline)

        repo.toggleSimulatedOffline()
        assertFalse(repo.syncStatus.value.isOnline)

        repo.saveSession(
            Session(
                sessionDate = "2026-12-10",
                sessionType = SessionType.DRY_FIRE,
                location = "Home",
                firearmEntries = listOf(FirearmEntry("sig-p365", "Sig Sauer P365", 0))
            )
        ).getOrThrow()

        assertEquals(1, repo.syncStatus.value.pendingSessionCount)
        assertTrue(repo.syncStatus.value.hasPendingWrites)

        repo.toggleSimulatedOffline()
        assertTrue(repo.syncStatus.value.isOnline)
        assertEquals(0, repo.syncStatus.value.pendingSessionCount)
        assertFalse(repo.syncStatus.value.hasPendingWrites)
    }

    @Test
    fun defaultFirearmIsUniqueAndClearedWhenRetired() = runTest {
        val repo = DemoRangeRepository(todayProvider = { "2026-12-10" })
        assertEquals("staccato-hd-p4", repo.firearms.value.first { it.isDefault }.id)
        assertEquals(1, repo.firearms.value.count { it.isDefault })

        // Switching default clears previous default
        repo.setDefaultFirearm("hk-vp9").getOrThrow()
        assertEquals(listOf("hk-vp9"), repo.firearms.value.filter { it.isDefault }.map { it.id })

        // Retiring the default firearm clears isDefault
        val vp9 = repo.firearms.value.first { it.id == "hk-vp9" }
        repo.saveFirearm(vp9.copy(isActive = false)).getOrThrow()
        assertTrue(repo.firearms.value.none { it.isDefault })
    }
}
