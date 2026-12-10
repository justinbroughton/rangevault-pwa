package com.rangevault.domain

import com.rangevault.model.Firearm
import com.rangevault.model.FirearmEntry
import com.rangevault.model.Session
import com.rangevault.model.SessionType
import kotlin.test.Test
import kotlin.test.assertEquals

class RoundCountCalculatorTest {

    @Test
    fun sha256MatchesStandardTestVector() {
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            Sha256.hashHex("abc")
        )
        assertEquals(
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            Sha256.hashHex("")
        )
    }

    @Test
    fun sessionRoundDeltasHandleCreateEditDeleteAndDryFire() {
        val initial = Session(
            id = "s1",
            sessionDate = "2026-12-01",
            sessionType = SessionType.LIVE_FIRE,
            firearmEntries = listOf(
                FirearmEntry(firearmId = "p1", firearmNameSnapshot = "Staccato", roundsFired = 150),
                FirearmEntry(firearmId = "p2", firearmNameSnapshot = "VP9", roundsFired = 100)
            )
        )

        // Create
        assertEquals(mapOf("p1" to 150, "p2" to 100), RoundCountCalculator.calculateSessionRoundDeltas(null, initial))

        // Edit: p1 increases by +50, p2 removed (-100), p3 added (+200)
        val edited = initial.copy(
            firearmEntries = listOf(
                FirearmEntry(firearmId = "p1", firearmNameSnapshot = "Staccato", roundsFired = 200),
                FirearmEntry(firearmId = "p3", firearmNameSnapshot = "P365", roundsFired = 200)
            )
        )
        assertEquals(
            mapOf("p1" to 50, "p2" to -100, "p3" to 200),
            RoundCountCalculator.calculateSessionRoundDeltas(initial, edited)
        )

        // Edit to DRY_FIRE removes all previous rounds
        val convertedDryFire = edited.copy(sessionType = SessionType.DRY_FIRE)
        assertEquals(
            mapOf("p1" to -200, "p3" to -200),
            RoundCountCalculator.calculateSessionRoundDeltas(edited, convertedDryFire)
        )

        // Delete live-fire session subtracts exact rounds
        assertEquals(
            mapOf("p1" to -200, "p3" to -200),
            RoundCountCalculator.calculateSessionRoundDeltas(edited, null)
        )
    }

    @Test
    fun cleaningHealthThresholdsAlertAt80And100Percent() {
        val ok = Firearm(id = "f1", name = "A", roundsSinceCleaning = 399, cleaningIntervalRounds = 500)
        val warn = Firearm(id = "f2", name = "B", roundsSinceCleaning = 400, cleaningIntervalRounds = 500)
        val due = Firearm(id = "f3", name = "C", roundsSinceCleaning = 500, cleaningIntervalRounds = 500)
        val overdue = Firearm(id = "f4", name = "D", roundsSinceCleaning = 620, cleaningIntervalRounds = 500)

        assertEquals(CleaningHealthStatus.OK, RoundCountCalculator.cleaningHealth(ok).status)
        assertEquals(CleaningHealthStatus.WARNING, RoundCountCalculator.cleaningHealth(warn).status)
        assertEquals(80, RoundCountCalculator.cleaningHealth(warn).percent)
        assertEquals(CleaningHealthStatus.DUE, RoundCountCalculator.cleaningHealth(due).status)
        assertEquals(CleaningHealthStatus.DUE, RoundCountCalculator.cleaningHealth(overdue).status)
        assertEquals(1f, RoundCountCalculator.cleaningHealth(overdue).progress)
    }

    @Test
    fun rollupsSplitRolling30DaysAndYearToDate() {
        val sessions = listOf(
            Session(id = "1", sessionDate = "2026-12-08", sessionType = SessionType.LIVE_FIRE, totalRounds = 150),
            Session(id = "2", sessionDate = "2026-11-20", sessionType = SessionType.DRY_FIRE, totalRounds = 0),
            Session(id = "3", sessionDate = "2026-11-12", sessionType = SessionType.MATCH, totalRounds = 200),
            Session(id = "4", sessionDate = "2026-06-15", sessionType = SessionType.CLASS, totalRounds = 400),
            Session(id = "5", sessionDate = "2025-12-20", sessionType = SessionType.LIVE_FIRE, totalRounds = 300)
        )

        val rollup = RoundCountCalculator.calculateRollups(sessions, "2026-12-10")
        assertEquals(1, rollup.rolling30Days.liveFire)
        assertEquals(1, rollup.rolling30Days.dryFire)
        assertEquals(1, rollup.rolling30Days.matches)
        assertEquals(0, rollup.rolling30Days.classes)
        assertEquals(350, rollup.rolling30Days.totalRounds)

        assertEquals(1, rollup.yearToDate.liveFire)
        assertEquals(1, rollup.yearToDate.dryFire)
        assertEquals(1, rollup.yearToDate.matches)
        assertEquals(1, rollup.yearToDate.classes)
        assertEquals(750, rollup.yearToDate.totalRounds)
    }

    @Test
    fun importHashIsOrderIndependentForFirearmsAndDeterministic() {
        val h1 = RoundCountCalculator.computeImportHash(
            sessionDate = "2026-12-01",
            sessionType = SessionType.LIVE_FIRE,
            firearmNames = listOf("HK VP9", "Staccato HD P4"),
            totalRounds = 250
        )
        val h2 = RoundCountCalculator.computeImportHash(
            sessionDate = "2026-12-01",
            sessionType = SessionType.LIVE_FIRE,
            firearmNames = listOf("staccato hd p4 ", " hk vp9"),
            totalRounds = 250
        )
        assertEquals(h1, h2)
        assertEquals(64, h1.length)
    }

    @Test
    fun maskEmailHidesPii() {
        assertEquals("sh***@example.com", RoundCountCalculator.maskEmail("shooter@example.com"))
        assertEquals("a***@b.io", RoundCountCalculator.maskEmail("a@b.io"))
        assertEquals(null, RoundCountCalculator.maskEmail(null))
    }
}
