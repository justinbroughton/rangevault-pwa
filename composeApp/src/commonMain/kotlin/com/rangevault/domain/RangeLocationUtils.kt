package com.rangevault.domain

import com.rangevault.model.RangeLocation
import com.rangevault.model.Session
import com.rangevault.model.SessionType
import kotlinx.datetime.Instant
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Pure multiplatform utilities for RangeLocation Google Maps links, coordinate parsing,
 * geofence radius conversion, elapsed visit duration math, and seeding ranges from session history.
 */
object RangeLocationUtils {
    private const val METERS_PER_FOOT = 0.3048

    private val AT_COORDS_REGEX = Regex("""@(-?\d{1,2}\.\d+),(-?\d{1,3}\.\d+)""")
    private val BANG_COORDS_REGEX = Regex("""!3d(-?\d{1,2}\.\d+)!4d(-?\d{1,3}\.\d+)""")
    private val QUERY_COORDS_REGEX = Regex("""[?&](?:q|query|ll|center)=(-?\d{1,2}\.\d+)(?:,|%2C)(-?\d{1,3}\.\d+)""", RegexOption.IGNORE_CASE)
    private val PLAIN_COORDS_REGEX = Regex("""^\s*(-?\d{1,2}(?:\.\d+)?)\s*,\s*(-?\d{1,3}(?:\.\d+)?)\s*$""")

    fun feetToMeters(feet: Int): Float = (feet.coerceIn(100, 5000) * METERS_PER_FOOT).toFloat()

    /**
     * Extracts (latitude, longitude) from common Google Maps URLs or plain "lat, lng" text.
     */
    fun parseCoordinatesFromInput(raw: String): Pair<Double, Double>? {
        val text = raw.trim()
        if (text.isEmpty()) return null

        val match = BANG_COORDS_REGEX.find(text)
            ?: AT_COORDS_REGEX.find(text)
            ?: QUERY_COORDS_REGEX.find(text)
            ?: PLAIN_COORDS_REGEX.find(text)
            ?: return null

        val lat = match.groupValues[1].toDoubleOrNull() ?: return null
        val lng = match.groupValues[2].toDoubleOrNull() ?: return null
        if (lat !in -90.0..90.0 || lng !in -180.0..180.0) return null
        return lat to lng
    }

    fun buildGoogleMapsUrl(
        name: String? = null,
        address: String? = null,
        latitude: Double? = null,
        longitude: Double? = null
    ): String {
        if (latitude != null && longitude != null) {
            val latStr = formatCoord(latitude)
            val lngStr = formatCoord(longitude)
            return "https://www.google.com/maps/search/?api=1&query=$latStr,$lngStr"
        }
        val query = listOfNotNull(name?.trim()?.takeIf { it.isNotEmpty() }, address?.trim()?.takeIf { it.isNotEmpty() })
            .joinToString(", ")
        return buildGoogleMapsLookupUrl(query.ifBlank { "shooting range" })
    }

    fun buildGoogleMapsLookupUrl(query: String): String {
        return "https://www.google.com/maps/search/?api=1&query=${encodeQueryParam(query.trim())}"
    }

    fun formatCoord(value: Double): String {
        val scaled = (value * 1_000_000.0).roundToInt()
        val neg = scaled < 0
        val absVal = if (neg) -scaled else scaled
        val whole = absVal / 1_000_000
        val frac = (absVal % 1_000_000).toString().padStart(6, '0').trimEnd('0').ifEmpty { "0" }
        return "${if (neg) "-" else ""}$whole.$frac"
    }

    fun computeElapsedMinutes(startedAtIso: String?, nowIso: String): Int {
        if (startedAtIso.isNullOrBlank()) return 1
        val start = runCatching { Instant.parse(startedAtIso) }.getOrNull() ?: return 1
        val end = runCatching { Instant.parse(nowIso) }.getOrNull() ?: return 1
        val diffSeconds = (end - start).inWholeSeconds
        return max(1, ((diffSeconds + 30) / 60).toInt())
    }

    fun isHomeName(name: String?): Boolean {
        val norm = name?.trim()?.lowercase() ?: return false
        return norm == "home" || norm == "dry fire"
    }

    /**
     * Determines whether [session] belongs to [range], handling:
     * 1. Explicit rangeId link
     * 2. Case-insensitive name match (current or previous name during a rename)
     * 3. Legacy unlinked sessions whose slugified location matches range.id (e.g., after renaming a seeded range)
     */
    fun sessionMatchesRange(
        session: Session,
        range: RangeLocation,
        previousName: String? = null
    ): Boolean {
        val isHomeRange = range.isHome || range.id == RangeLocation.HOME_RANGE_ID
        if (session.sessionType == SessionType.DRY_FIRE) return isHomeRange
        if (isHomeRange) return false
        if (session.rangeId == range.id) return true
        val loc = session.location?.trim()?.takeIf { it.isNotEmpty() } ?: return false
        if (loc.equals(range.name.trim(), ignoreCase = true)) return true
        if (!previousName.isNullOrBlank() && loc.equals(previousName.trim(), ignoreCase = true)) return true
        if (session.rangeId.isNullOrBlank() && RoundCountCalculator.slugify(loc) == range.id) return true
        return false
    }

    /**
     * Derives candidate RangeLocation entries from unique non-Home locations in existing sessions
     * that aren't already present in [existingRanges].
     */
    fun extractSeedRangesFromSessions(
        sessions: List<Session>,
        existingRanges: List<RangeLocation>
    ): List<RangeLocation> {
        val existingNames = existingRanges.map { it.name.trim().lowercase() }.toMutableSet()
        val existingIds = existingRanges.map { it.id }.toMutableSet()
        val seeds = mutableListOf<RangeLocation>()

        sessions
            .filter { it.sessionType != SessionType.DRY_FIRE }
            .mapNotNull { it.location?.trim()?.takeIf { loc -> loc.isNotEmpty() } }
            .forEach { locName ->
                val norm = locName.lowercase()
                if (isHomeName(locName) || norm in existingNames) return@forEach
                val baseId = RoundCountCalculator.slugify(locName)
                if (baseId == RangeLocation.HOME_RANGE_ID || baseId in existingIds) return@forEach
                existingNames.add(norm)
                existingIds.add(baseId)
                seeds.add(
                    RangeLocation(
                        id = baseId,
                        name = locName,
                        radiusFeet = RangeLocation.DEFAULT_RADIUS_FEET,
                        mapsUrl = buildGoogleMapsLookupUrl(locName),
                        isHome = false,
                        autoTrackEnabled = true
                    )
                )
            }
        return seeds
    }

    fun encodeQueryParam(value: String): String {
        val sb = StringBuilder(value.length)
        for (byte in value.encodeToByteArray()) {
            val c = byte.toInt() and 0xFF
            val ch = c.toChar()
            if (ch in 'A'..'Z' || ch in 'a'..'z' || ch in '0'..'9' || ch == '-' || ch == '_' || ch == '.' || ch == '~') {
                sb.append(ch)
            } else if (ch == ' ') {
                sb.append('+')
            } else {
                sb.append('%')
                sb.append(c.toString(16).uppercase().padStart(2, '0'))
            }
        }
        return sb.toString()
    }
}
