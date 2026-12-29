package com.rangevault.domain

import com.rangevault.data.DemoRangeRepository
import com.rangevault.model.DrillEntry
import com.rangevault.model.Firearm
import com.rangevault.model.FirearmEntry
import com.rangevault.model.Session
import com.rangevault.model.SessionType
import com.rangevault.i18n.AppLocale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class DryFireAnalyticsHelperTest {

    @Test
    fun buildDrillEntryComputesStructuredStatsAndUnderParCount() {
        val entry = DryFireAnalyticsHelper.buildDrillEntry(
            drillName = "Draw to First Shot",
            repTimesSec = listOf(1.62, 1.44, 1.38, 1.50, 1.26),
            parTimeSec = 1.50,
            notes = "Mic click stop"
        )
        assertEquals("Draw to First Shot", entry.name)
        assertEquals(5, entry.repCount)
        assertEquals(1.26, entry.bestTimeSec)
        assertEquals(1.44, entry.avgTimeSec)
        assertEquals(1.62, entry.firstShotSec)
        assertEquals(4, entry.underParCount)
        assertEquals(listOf(1.62, 1.44, 1.38, 1.5, 1.26), entry.repTimesSec)
        assertTrue(entry.scoreOrNotes.orEmpty().contains("4/5 under"))
    }

    @Test
    fun extractsStructuredAndLegacyDryFireDrillsAndIgnoresLiveFire() {
        val guns = listOf(Firearm(id = "gun-1", name = "Staccato HD P4"))
        val sessions = listOf(
            // Structured dry-fire session with 2 saved strings
            Session(
                id = "df-1",
                sessionDate = "2026-12-10",
                sessionType = SessionType.DRY_FIRE,
                durationMinutes = 15,
                firearmIds = listOf("gun-1"),
                firearmEntries = listOf(
                    FirearmEntry(
                        firearmId = "gun-1",
                        firearmNameSnapshot = "Staccato HD P4",
                        drills = listOf(
                            DryFireAnalyticsHelper.buildDrillEntry("Draw to First Shot", listOf(1.30, 1.20, 1.10), 1.25),
                            DryFireAnalyticsHelper.buildDrillEntry("Reload Drill", listOf(1.90, 1.80), 2.00)
                        )
                    )
                )
            ),
            // Legacy dry-fire session (only bestTimeSec, no repTimesSec)
            Session(
                id = "df-legacy",
                sessionDate = "2025-06-15",
                sessionType = SessionType.DRY_FIRE,
                durationMinutes = 20,
                firearmIds = listOf("gun-1"),
                firearmEntries = listOf(
                    FirearmEntry(
                        firearmId = "gun-1",
                        firearmNameSnapshot = "Staccato HD P4",
                        drills = listOf(
                            DrillEntry(name = "Draw to First Shot", parTimeSec = 1.50, bestTimeSec = 1.35)
                        )
                    )
                )
            ),
            // Live fire session (must be ignored by dry-fire analytics)
            Session(
                id = "lf-1",
                sessionDate = "2026-12-12",
                sessionType = SessionType.LIVE_FIRE,
                durationMinutes = 60,
                firearmIds = listOf("gun-1"),
                firearmEntries = listOf(
                    FirearmEntry(
                        firearmId = "gun-1",
                        firearmNameSnapshot = "Staccato HD P4",
                        roundsFired = 150,
                        drills = listOf(DrillEntry(name = "Bill Drill", bestTimeSec = 2.10))
                    )
                )
            )
        )

        val points = DryFireAnalyticsHelper.extractDryFirePoints(sessions, guns)
        assertEquals(3, points.size)
        // Chronological order: 2025 legacy first, then 2026 strings
        assertEquals("2025-06-15", points.first().sessionDate)
        assertEquals(1.35, points.first().bestTimeSec)
        assertEquals(1, points.first().repCount)

        val drills = DryFireAnalyticsHelper.extractDistinctDrills(points)
        assertEquals(listOf("Draw to First Shot", "Reload Drill"), drills)

        val drawOnly = DryFireAnalyticsHelper.filterPoints(points, drillName = "Draw to First Shot")
        assertEquals(2, drawOnly.size)

        val totalMin = DryFireAnalyticsHelper.computeDryFireMinutes(sessions)
        assertEquals(35, totalMin)

        val summary = DryFireAnalyticsHelper.summarize(points, totalMin)
        assertEquals(3, summary.stringCount)
        assertEquals(6, summary.totalReps)
        assertEquals(1.10, summary.bestTimeSec)
        assertNotNull(summary.underParPercent)
        assertTrue(summary.underParCount == 5 && summary.parTrackedReps == 6)
    }

    @Test
    fun benchmarkSeederProducesMultiYearDryFireStringsWithMonthlyBucketing() {
        val repo = DemoRangeRepository(todayProvider = { "2026-12-17" })
        repo.seedMultiYearBenchmark(200)
        repo.loadFullSessionHistory()

        val points = DryFireAnalyticsHelper.extractDryFirePoints(repo.sessions.value, repo.firearms.value)
        assertTrue(points.size > 40, "Expected >40 dry-fire strings to exercise monthly bucketing (got ${points.size})")

        val years = DryFireAnalyticsHelper.extractDistinctYears(points)
        assertEquals(listOf(2026, 2025, 2024, 2023), years)

        val drills = DryFireAnalyticsHelper.extractDistinctDrills(points)
        assertTrue(drills.size >= 3, "Expected at least 3 distinct dry-fire drills, got $drills")

        val buckets = DryFireAnalyticsHelper.buildChartBuckets(points, bucketMonthly = true, locale = AppLocale.EN)
        assertTrue(buckets.size < points.size, "Expected monthly bucketing to compress dry-fire chart points")
        assertEquals(points.size, buckets.sumOf { it.pointCount })
    }
}
