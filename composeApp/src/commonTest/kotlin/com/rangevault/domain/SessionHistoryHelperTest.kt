package com.rangevault.domain

import com.rangevault.data.DemoRangeRepository
import com.rangevault.data.INITIAL_SESSION_WINDOW
import com.rangevault.model.Session
import com.rangevault.model.SessionPhoto
import com.rangevault.model.SessionType
import kotlinx.coroutines.test.runTest
import com.rangevault.i18n.AppLocale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SessionHistoryHelperTest {

    @Test
    fun benchmarkSeederWindowsTo150ThenExpandsToFullHistory() {
        val repo = DemoRangeRepository(todayProvider = { "2026-12-17" })
        repo.seedMultiYearBenchmark(200)

        // Phase B windowed sync initially exposes the newest 150 sessions + hasMoreHistory=true
        assertEquals(INITIAL_SESSION_WINDOW, repo.sessions.value.size)
        assertTrue(repo.hasMoreHistory.value, "Expected hasMoreHistory=true when 200+ sessions exist")

        // Expanding to full history reveals all 200+ sessions across 4 years
        repo.loadFullSessionHistory()
        assertFalse(repo.hasMoreHistory.value, "Expected hasMoreHistory=false after loading full history")
        val sessions = repo.sessions.value
        assertTrue(sessions.size >= 200, "Expected at least 200 sessions, got ${sessions.size}")

        val years = SessionHistoryHelper.extractDistinctYears(sessions)
        assertEquals(listOf(2026, 2025, 2024, 2023), years)

        val points = TargetAnalyzer.extractAnalyticsPoints(sessions, repo.firearms.value)
        assertTrue(points.size > 40, "Expected >40 analyzed targets to trigger monthly chart bucketing, got ${points.size}")

        // Re-seeding resets window cleanly without duplicating benchmark sessions
        val countBefore = sessions.size
        repo.seedMultiYearBenchmark(200)
        assertEquals(INITIAL_SESSION_WINDOW, repo.sessions.value.size)
        repo.loadFullSessionHistory()
        assertEquals(countBefore, repo.sessions.value.size)
    }

    @Test
    fun filterByYearAndSearchFindsNeedleSessionAndGroupsByMonth() {
        val repo = DemoRangeRepository(todayProvider = { "2026-12-17" })
        repo.seedMultiYearBenchmark(200)
        repo.loadFullSessionHistory()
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
        repo.loadFullSessionHistory()
        val points = TargetAnalyzer.extractAnalyticsPoints(repo.sessions.value, repo.firearms.value)

        val rawBuckets = SessionHistoryHelper.buildAnalyticsChartBuckets(points, bucketMonthly = false, locale = AppLocale.EN)
        assertEquals(points.size, rawBuckets.size)

        val monthlyBuckets = SessionHistoryHelper.buildAnalyticsChartBuckets(points, bucketMonthly = true, locale = AppLocale.EN)
        assertTrue(monthlyBuckets.size < points.size, "Expected monthly bucketing to reduce point count")
        assertEquals(points.size, monthlyBuckets.sumOf { it.pointCount })
    }

    @Test
    fun lazyPhotoBlobExtractionStripsInlineThumbnailAndHydratesOnDemand() = runTest {
        val repo = DemoRangeRepository(todayProvider = { "2026-12-17" })
        val fakeDataUrl = "data:image/jpeg;base64,/9j/4AAQSkZJRgABAQAAAQABAAD/"
        val session = Session(
            id = "lazy-photo-test",
            sessionDate = "2026-12-17",
            sessionType = SessionType.LIVE_FIRE,
            photos = listOf(
                SessionPhoto(
                    photoId = "photo-lazy-1",
                    storagePath = "users/demo/sessions/lazy-photo-test/photo-lazy-1.webp",
                    thumbnailDataUrl = fakeDataUrl
                )
            )
        )

        val saved = repo.saveSession(session).getOrThrow()
        val savedPhoto = saved.photos.single()
        assertTrue(savedPhoto.hasPhotoBlob, "Expected hasPhotoBlob=true after extracting inline thumbnail")
        assertNull(savedPhoto.thumbnailDataUrl, "Expected inline thumbnailDataUrl to be stripped from session doc")

        var hydrated: String? = null
        repo.loadPhotoBlob("photo-lazy-1") { hydrated = it }
        assertEquals(fakeDataUrl, hydrated, "Expected loadPhotoBlob to hydrate the extracted data URL")

        // Deleting the session cleans up its photo blob
        repo.deleteSession("lazy-photo-test").getOrThrow()
        var afterDelete: String? = "sentinel"
        repo.loadPhotoBlob("photo-lazy-1") { afterDelete = it }
        assertNull(afterDelete, "Expected photo blob to be removed when parent session is deleted")
    }
}
