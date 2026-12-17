package com.rangevault.domain

import com.rangevault.data.DemoRangeRepository
import com.rangevault.model.SessionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SessionHistoryHelperTest {

    @Test
    fun benchmarkSeederProduces200SessionsAcrossFourYearsWithAnalyzedTargets() {
        val repo = DemoRangeRepository(todayProvider = { "2026-12-17" })
        repo.seedMultiYearBenchmark(200)
        val sessions = repo.sessions.value
        assertTrue(sessions.size >= 200, "Expected at least 200 sessions, got ${sessions.size}")

        val years = SessionHistoryHelper.extractDistinctYears(sessions)
        assertEquals(listOf(2026, 2025, 2024, 2023), years)

        val points = TargetAnalyzer.extractAnalyticsPoints(sessions, repo.firearms.value)
        assertTrue(points.size > 40, "Expected >40 analyzed targets to trigger monthly chart bucketing, got ${points.size}")

        // Re-seeding replaces benchmark sessions cleanly without duplicating
        val countBefore = sessions.size
        repo.seedMultiYearBenchmark(200)
        assertEquals(countBefore, repo.sessions.value.size)
    }

    @Test
    fun filterByYearAndSearchFindsNeedleSessionAndGroupsByMonth() {
        val repo = DemoRangeRepository(todayProvider = { "2026-12-17" })
        repo.seedMultiYearBenchmark(200)
        val all = repo.sessions.value

        val year2024 = SessionHistoryHelper.filterSessions(all, year = 2024)
        assertEquals(50, year2024.size)
        assertTrue(year2024.all { it.sessionDate.startsWith("2024-") })

        val needle = SessionHistoryHelper.filterSessions(all, year = 2024, searchQuery = "Night Vision Clinic")
        assertEquals(1, needle.size)
        assertTrue(needle.first().notes.orEmpty().contains("Night Vision Clinic"))

        val dryOnly = SessionHistoryHelper.filterSessions(all, year = 2025, sessionType = SessionType.DRY_FIRE)
        assertTrue(dryOnly.isNotEmpty() && dryOnly.all { it.sessionType == SessionType.DRY_FIRE })

        val months = SessionHistoryHelper.groupByMonth(year2024)
        assertEquals(12, months.size)
        assertEquals(50, months.sumOf { it.sessions.size })
    }

    @Test
    fun monthlyAnalyticsBucketingCompressesMultiYearTargets() {
        val repo = DemoRangeRepository(todayProvider = { "2026-12-17" })
        repo.seedMultiYearBenchmark(200)
        val points = TargetAnalyzer.extractAnalyticsPoints(repo.sessions.value, repo.firearms.value)

        val rawBuckets = SessionHistoryHelper.buildAnalyticsChartBuckets(points, bucketMonthly = false, isEs = false)
        assertEquals(points.size, rawBuckets.size)

        val monthlyBuckets = SessionHistoryHelper.buildAnalyticsChartBuckets(points, bucketMonthly = true, isEs = false)
        assertTrue(monthlyBuckets.size < points.size, "Expected monthly bucketing to reduce point count")
        assertEquals(points.size, monthlyBuckets.sumOf { it.pointCount })
    }
}
