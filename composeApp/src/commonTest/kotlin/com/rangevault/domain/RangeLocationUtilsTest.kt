package com.rangevault.domain

import com.rangevault.model.RangeLocation
import com.rangevault.model.Session
import com.rangevault.model.SessionType
import com.rangevault.state.RangeVaultUiState
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RangeLocationUtilsTest {

    @Test
    fun parsesGoogleMapsUrlsAndPlainCoordinates() {
        val fromAt = RangeLocationUtils.parseCoordinatesFromInput(
            "https://www.google.com/maps/place/Los+Altos+Rod/@37.274123,-122.138145,17z/data=!3m1"
        )
        assertNotNull(fromAt)
        assertTrue(abs(fromAt.first - 37.274123) < 0.0001)
        assertTrue(abs(fromAt.second - (-122.138145)) < 0.0001)

        val fromBang = RangeLocationUtils.parseCoordinatesFromInput(
            "https://www.google.com/maps/place/Range/@37.1,122.2,15z/data=!3d37.2741!4d-122.1381"
        )
        assertNotNull(fromBang)
        assertTrue(abs(fromBang.first - 37.2741) < 0.0001)
        assertTrue(abs(fromBang.second - (-122.1381)) < 0.0001)

        val fromQuery = RangeLocationUtils.parseCoordinatesFromInput(
            "https://www.google.com/maps/search/?api=1&query=37.3382,-121.8863"
        )
        assertNotNull(fromQuery)
        assertTrue(abs(fromQuery.first - 37.3382) < 0.0001)

        val fromPlain = RangeLocationUtils.parseCoordinatesFromInput("37.3382, -121.8863")
        assertNotNull(fromPlain)
        assertTrue(abs(fromPlain.second - (-121.8863)) < 0.0001)

        assertNull(RangeLocationUtils.parseCoordinatesFromInput("95.0, -121.0"))
        assertNull(RangeLocationUtils.parseCoordinatesFromInput("not a coordinate"))
    }

    @Test
    fun converts500FeetToExactMetersAndComputesElapsedMinutes() {
        val meters = RangeLocationUtils.feetToMeters(500)
        assertTrue(abs(meters - 152.4f) < 0.05f, "Expected ~152.4m, got $meters")

        val mins = RangeLocationUtils.computeElapsedMinutes(
            startedAtIso = "2026-12-12T10:00:00Z",
            nowIso = "2026-12-12T11:15:10Z"
        )
        assertEquals(75, mins)
    }

    @Test
    fun dryFireAlwaysNormalizesToHomeLocationAndNeverKeepsShootingRange() {
        val raw = Session(
            id = "s1",
            sessionDate = "2026-12-12",
            sessionType = SessionType.DRY_FIRE,
            rangeId = "indoor-tactical-range",
            location = "Indoor Tactical Range",
            isActiveVisit = true
        )
        val normalized = RoundCountCalculator.normalizeSession(raw)
        assertEquals(RangeLocation.HOME_RANGE_ID, normalized.rangeId)
        assertEquals(RangeLocation.HOME_RANGE_NAME, normalized.location)
        assertFalse(normalized.isActiveVisit)
    }

    @Test
    fun extractsUniqueNonHomeSeedRangesFromExistingSessions() {
        val sessions = listOf(
            Session(id = "1", sessionDate = "2026-12-10", sessionType = SessionType.LIVE_FIRE, location = "Target Masters"),
            Session(id = "2", sessionDate = "2026-12-09", sessionType = SessionType.DRY_FIRE, location = "Home"),
            Session(id = "3", sessionDate = "2026-12-08", sessionType = SessionType.MATCH, location = "target masters"),
            Session(id = "4", sessionDate = "2026-12-07", sessionType = SessionType.LIVE_FIRE, location = "Coyote Valley")
        )
        val existing = listOf(RangeLocation.defaultHome())
        val seeds = RangeLocationUtils.extractSeedRangesFromSessions(sessions, existing)
        assertEquals(listOf("Target Masters", "Coyote Valley"), seeds.map { it.name })
        assertTrue(seeds.all { !it.isHome && it.radiusFeet == 500 })
    }

    @Test
    fun unfilledPastVisitsOrdersChronologicallyAndBlocksEvenWhileNewRangeVisitIsActive() {
        val mondayFinishedUnfilled = Session(
            id = "s-mon",
            sessionDate = "2026-12-07",
            sessionType = SessionType.LIVE_FIRE,
            location = "Range A",
            startedAt = "2026-12-07T18:00:00Z",
            endedAt = "2026-12-07T19:00:00Z",
            durationMinutes = 60,
            isActiveVisit = false,
            autoLogged = true,
            needsReview = true
        )
        val wednesdayFinishedUnfilled = Session(
            id = "s-wed",
            sessionDate = "2026-12-09",
            sessionType = SessionType.LIVE_FIRE,
            location = "Range B",
            startedAt = "2026-12-09T17:00:00Z",
            endedAt = "2026-12-09T18:10:00Z",
            durationMinutes = 70,
            isActiveVisit = false,
            autoLogged = true,
            needsReview = true
        )
        val thursdayAlreadyFilled = Session(
            id = "s-thu",
            sessionDate = "2026-12-10",
            sessionType = SessionType.LIVE_FIRE,
            location = "Range A",
            startedAt = "2026-12-10T17:00:00Z",
            endedAt = "2026-12-10T18:00:00Z",
            durationMinutes = 60,
            isActiveVisit = false,
            autoLogged = true,
            needsReview = false
        )
        val fridayActiveAtNewRange = Session(
            id = "s-fri",
            sessionDate = "2026-12-11",
            sessionType = SessionType.LIVE_FIRE,
            location = "Range C",
            startedAt = "2026-12-11T16:00:00Z",
            isActiveVisit = true,
            autoLogged = true,
            needsReview = true
        )

        val state = RangeVaultUiState(
            sessions = listOf(fridayActiveAtNewRange, thursdayAlreadyFilled, wednesdayFinishedUnfilled, mondayFinishedUnfilled)
        )

        // Oldest unfilled completed visits come first; active visit runs in background without joining unfilledPastVisits yet
        assertEquals(listOf("s-mon", "s-wed"), state.unfilledPastVisits.map { it.id })
        assertEquals("s-fri", state.activeVisitSession?.id)
    }

    @Test
    fun renamedRangeStillMatchesLegacySessionsByOriginalSlug() {
        val renamedRange = RangeLocation(
            id = "bat-livermore",
            name = "Bay Area Tactical Livermore",
            isHome = false
        )
        val legacySession = Session(
            id = "old-1",
            sessionDate = "2026-10-15",
            sessionType = SessionType.LIVE_FIRE,
            rangeId = null,
            location = "BAT Livermore"
        )
        val dryFireSession = Session(
            id = "dry-1",
            sessionDate = "2026-10-16",
            sessionType = SessionType.DRY_FIRE,
            rangeId = RangeLocation.HOME_RANGE_ID,
            location = "Home"
        )
        assertTrue(RangeLocationUtils.sessionMatchesRange(legacySession, renamedRange))
        assertFalse(RangeLocationUtils.sessionMatchesRange(dryFireSession, renamedRange))
        assertTrue(RangeLocationUtils.sessionMatchesRange(dryFireSession, RangeLocation.defaultHome()))
    }
}
