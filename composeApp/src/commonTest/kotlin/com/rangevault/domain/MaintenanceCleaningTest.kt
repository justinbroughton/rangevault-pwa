package com.rangevault.domain

import com.rangevault.data.DemoRangeRepository
import com.rangevault.model.Firearm
import com.rangevault.model.FirearmEntry
import com.rangevault.model.MaintenanceLog
import com.rangevault.model.ServiceType
import com.rangevault.model.Session
import com.rangevault.model.SessionType
import com.rangevault.ui.components.IsoDatePickerUtils
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MaintenanceCleaningTest {

    private fun liveSession(id: String, date: String, firearmId: String, rounds: Int): Session =
        Session(
            id = id,
            sessionDate = date,
            sessionType = SessionType.LIVE_FIRE,
            firearmIds = listOf(firearmId),
            firearmEntries = listOf(FirearmEntry(firearmId = firearmId, roundsFired = rounds)),
            totalRounds = rounds
        )

    private fun cleanLog(id: String, date: String, firearmId: String, type: ServiceType = ServiceType.CLEANING): MaintenanceLog =
        MaintenanceLog(
            id = id,
            firearmId = firearmId,
            firearmNameSnapshot = "Staccato HD P4",
            serviceDate = date,
            serviceType = type
        )

    @Test
    fun sameDayCleaningAlwaysAssumesAfterSameDayShooting() {
        val gun = Firearm(id = "stac", name = "Staccato HD P4", lifetimeRounds = 1000)
        val sessions = listOf(
            liveSession("s1", "2026-12-15", "stac", 150),
            liveSession("s2", "2026-12-20", "stac", 200)
        )
        val logs = listOf(cleanLog("m1", "2026-12-20", "stac"))

        assertEquals("2026-12-20", RoundCountCalculator.latestCleaningDate("stac", logs))
        assertEquals(0, RoundCountCalculator.calculateRoundsSinceCleaning(gun, sessions, logs))

        // Another session added later on the SAME day still counts as 0 since cleaning
        val withExtraSameDay = sessions + liveSession("s3", "2026-12-20", "stac", 50)
        assertEquals(0, RoundCountCalculator.calculateRoundsSinceCleaning(gun, withExtraSameDay, logs))
    }

    @Test
    fun backdatedCleaningCountsOnlyRoundsStrictlyAfterCleaningDate() {
        val gun = Firearm(id = "stac", name = "Staccato HD P4", lifetimeRounds = 1000)
        val sessions = listOf(
            liveSession("s1", "2026-12-10", "stac", 100),
            liveSession("s2", "2026-12-15", "stac", 150),
            liveSession("s3", "2026-12-18", "stac", 120),
            liveSession("s4", "2026-12-20", "stac", 80),
            Session(
                id = "d1",
                sessionDate = "2026-12-21",
                sessionType = SessionType.DRY_FIRE,
                firearmIds = listOf("stac"),
                firearmEntries = listOf(FirearmEntry(firearmId = "stac", roundsFired = 50))
            )
        )
        val logs = listOf(cleanLog("m1", "2026-12-15", "stac"))

        // Only s3 (120) + s4 (80) are strictly after 2026-12-15; dry fire contributes 0
        assertEquals(200, RoundCountCalculator.calculateRoundsSinceCleaning(gun, sessions, logs))
        assertEquals(800, RoundCountCalculator.calculateRoundCountAtService(gun, "2026-12-15", sessions))
    }

    @Test
    fun nonCleaningLogsDoNotResetCleaningDateAndFallbackWorksWhenDeleted() {
        val gun = Firearm(id = "stac", name = "Staccato HD P4", lifetimeRounds = 500)
        val sessions = listOf(
            liveSession("s1", "2026-12-01", "stac", 100),
            liveSession("s2", "2026-12-10", "stac", 150),
            liveSession("s3", "2026-12-20", "stac", 200)
        )
        val logs = listOf(
            cleanLog("m1", "2026-12-01", "stac", ServiceType.CLEANING),
            cleanLog("m2", "2026-12-10", "stac", ServiceType.CLEANING),
            cleanLog("m3", "2026-12-20", "stac", ServiceType.INSPECTION)
        )

        assertEquals("2026-12-10", RoundCountCalculator.latestCleaningDate("stac", logs))
        assertEquals(200, RoundCountCalculator.calculateRoundsSinceCleaning(gun, sessions, logs))

        // Delete m2 -> falls back to m1 (2026-12-01) -> counts s2 (150) + s3 (200) = 350
        val afterDeleteM2 = logs.filterNot { it.id == "m2" }
        assertEquals("2026-12-01", RoundCountCalculator.latestCleaningDate("stac", afterDeleteM2))
        assertEquals(350, RoundCountCalculator.calculateRoundsSinceCleaning(gun, sessions, afterDeleteM2))

        // Delete all cleanings -> sums all live sessions (450)
        val noCleanings = listOf(cleanLog("m3", "2026-12-20", "stac", ServiceType.INSPECTION))
        assertNull(RoundCountCalculator.latestCleaningDate("stac", noCleanings))
        assertEquals(450, RoundCountCalculator.calculateRoundsSinceCleaning(gun, sessions, noCleanings))
    }

    @Test
    fun windowedHistoryFallsBackSafelyWhenCleaningIsOlderThanLoadedWindow() {
        val gun = Firearm(id = "stac", name = "Staccato HD P4", lifetimeRounds = 2000, roundsSinceCleaning = 425)
        val sessions = listOf(
            liveSession("s1", "2026-12-10", "stac", 100),
            liveSession("s2", "2026-12-20", "stac", 50)
        )
        val olderClean = listOf(cleanLog("m1", "2026-11-01", "stac"))

        assertEquals(
            425,
            RoundCountCalculator.calculateRoundsSinceCleaning(gun, sessions, olderClean, hasMoreHistory = true)
        )
        // But if cleaning IS inside the loaded window, calculate deterministically
        val recentClean = listOf(cleanLog("m2", "2026-12-10", "stac"))
        assertEquals(
            50,
            RoundCountCalculator.calculateRoundsSinceCleaning(gun, sessions, recentClean, hasMoreHistory = true)
        )
    }

    @Test
    fun demoRepositorySupportsCreateEditDeleteMaintenanceAndSameDaySessions() = runTest {
        val repo = DemoRangeRepository(todayProvider = { "2026-12-20" }, startEmpty = true)
        val gun = repo.saveFirearm(Firearm(name = "Staccato HD P4", caliber = "9mm")).getOrThrow()

        repo.saveSession(liveSession("s1", "2026-12-20", gun.id, 150)).getOrThrow()
        assertEquals(150, repo.firearms.value.first { it.id == gun.id }.roundsSinceCleaning)

        val clean = repo.saveMaintenance(cleanLog("", "2026-12-20", gun.id)).getOrThrow()
        assertEquals(0, repo.firearms.value.first { it.id == gun.id }.roundsSinceCleaning)

        // Second session on same day still assumes cleaning was after shooting
        repo.saveSession(liveSession("s2", "2026-12-20", gun.id, 50)).getOrThrow()
        assertEquals(0, repo.firearms.value.first { it.id == gun.id }.roundsSinceCleaning)

        // Edit cleaning back to 2026-12-19 -> both 12/20 sessions now count (200 rds)
        repo.saveMaintenance(clean.copy(serviceDate = "2026-12-19", productsUsed = "Slip 2000 + EWL")).getOrThrow()
        assertEquals(200, repo.firearms.value.first { it.id == gun.id }.roundsSinceCleaning)
        assertEquals("Slip 2000 + EWL", repo.maintenanceLogs.value.first { it.id == clean.id }.productsUsed)

        // Edit cleaning type to INSPECTION -> no cleaning logs remain -> still 200 rds
        repo.saveMaintenance(clean.copy(serviceDate = "2026-12-20", serviceType = ServiceType.INSPECTION)).getOrThrow()
        assertEquals(200, repo.firearms.value.first { it.id == gun.id }.roundsSinceCleaning)

        // Delete log cleanly
        repo.deleteMaintenance(clean.id).getOrThrow()
        assertEquals(0, repo.maintenanceLogs.value.size)
        assertEquals(200, repo.firearms.value.first { it.id == gun.id }.roundsSinceCleaning)
    }

    @Test
    fun isoDatePickerUtilsRoundTripsUtcDatesWithoutTimezoneDrift() {
        val dates = listOf("2026-12-20", "2024-02-29", "2026-01-01", "2026-12-31", "1969-12-31")
        for (iso in dates) {
            val millis = IsoDatePickerUtils.isoToUtcMillis(iso)!!
            assertEquals(iso, IsoDatePickerUtils.utcMillisToIso(millis))
        }
        assertNull(IsoDatePickerUtils.isoToUtcMillis("not-a-date"))
    }
}
