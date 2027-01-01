package com.rangevault.domain

import com.rangevault.model.AmmoPreset
import com.rangevault.model.Firearm
import com.rangevault.model.MaintenanceLog
import com.rangevault.model.RangeLocation
import com.rangevault.model.ServiceType
import com.rangevault.model.Session
import com.rangevault.model.SessionType
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus

enum class CleaningHealthStatus {
    OK,
    WARNING,
    DUE
}

data class CleaningHealth(
    val roundsSinceCleaning: Int,
    val cleaningIntervalRounds: Int,
    val progress: Float,
    val percent: Int,
    val status: CleaningHealthStatus
)

data class ActivityCounts(
    val liveFire: Int = 0,
    val dryFire: Int = 0,
    val classes: Int = 0,
    val matches: Int = 0,
    val totalRounds: Int = 0,
    val totalSpend: Double = 0.0
) {
    val totalSessions: Int get() = liveFire + dryFire + classes + matches
}

data class ActivityRollup(
    val rolling30Days: ActivityCounts,
    val yearToDate: ActivityCounts
)

data class AutocompleteMemory(
    val locations: List<String>,
    val instructors: List<String>,
    val ammoBrands: List<String>,
    val drillNames: List<String>,
    val ammoPresets: List<AmmoPreset>,
    val mostRecentLocation: String?,
    val ammoTypes: List<String> = emptyList(),
    val ammoGrains: List<Int> = emptyList(),
    val targetDistancesYds: List<Int> = emptyList()
)

/**
 * Pure domain calculations for atomic round-count deltas, cleaning health bars,
 * dashboard rollups, autocomplete suggestions, and PII masking.
 */
object RoundCountCalculator {

    /**
     * Computes the exact per-firearm round count delta when creating, editing, or deleting a session.
     * - Create: oldSession = null, newSession = created
     * - Edit: oldSession = previous, newSession = updated
     * - Delete: oldSession = deleted, newSession = null
     *
     * DRY_FIRE sessions always contribute 0 rounds.
     */
    fun calculateSessionRoundDeltas(
        oldSession: Session?,
        newSession: Session?
    ): Map<String, Int> {
        val deltas = mutableMapOf<String, Int>()

        if (oldSession != null && oldSession.sessionType != SessionType.DRY_FIRE) {
            for (entry in oldSession.firearmEntries) {
                if (entry.firearmId.isNotBlank() && entry.roundsFired > 0) {
                    deltas[entry.firearmId] = (deltas[entry.firearmId] ?: 0) - entry.roundsFired
                }
            }
        }

        if (newSession != null && newSession.sessionType != SessionType.DRY_FIRE) {
            for (entry in newSession.firearmEntries) {
                if (entry.firearmId.isNotBlank() && entry.roundsFired > 0) {
                    deltas[entry.firearmId] = (deltas[entry.firearmId] ?: 0) + entry.roundsFired
                }
            }
        }

        return deltas.filterValues { it != 0 }
    }

    /**
     * When a firearm's baselineRounds changes from oldBaseline to newBaseline,
     * lifetimeRounds adjusts by the exact difference (newBaseline - oldBaseline).
     */
    fun calculateBaselineDelta(oldBaseline: Int, newBaseline: Int): Int {
        return newBaseline.coerceAtLeast(0) - oldBaseline.coerceAtLeast(0)
    }

    /**
     * Normalizes a session before saving: enforces 0 rounds on DRY_FIRE,
     * recalculates totalRounds and firearmIds cleanly.
     */
    fun normalizeSession(session: Session): Session {
        val normalizedEntries = session.firearmEntries.map { entry ->
            val rounds = if (session.sessionType == SessionType.DRY_FIRE) 0 else entry.roundsFired.coerceAtLeast(0)
            entry.copy(
                roundsFired = rounds,
                ammoBrand = entry.ammoBrand?.trim()?.takeIf { it.isNotEmpty() },
                ammoType = entry.ammoType?.trim()?.takeIf { it.isNotEmpty() },
                drills = entry.drills
                    .filter { it.name.isNotBlank() }
                    .map { it.copy(name = it.name.trim(), scoreOrNotes = it.scoreOrNotes?.trim()?.takeIf { s -> s.isNotEmpty() }) }
            )
        }
        val total = normalizedEntries.sumOf { it.roundsFired }
        val firearmIds = normalizedEntries.map { it.firearmId }.filter { it.isNotBlank() }.distinct()
        val isDryFire = session.sessionType == SessionType.DRY_FIRE
        return session.copy(
            sessionDate = session.sessionDate.trim(),
            rangeId = if (isDryFire) RangeLocation.HOME_RANGE_ID else session.rangeId?.trim()?.takeIf { it.isNotEmpty() && it != RangeLocation.HOME_RANGE_ID },
            location = if (isDryFire) RangeLocation.HOME_RANGE_NAME else session.location?.trim()?.takeIf { it.isNotEmpty() },
            instructorOrOrg = session.instructorOrOrg?.trim()?.takeIf { it.isNotEmpty() },
            notes = session.notes?.trim()?.takeIf { it.isNotEmpty() },
            totalRounds = total,
            firearmIds = firearmIds,
            firearmEntries = normalizedEntries,
            isActiveVisit = if (isDryFire) false else session.isActiveVisit
        )
    }

    /**
     * Returns the latest ISO date (YYYY-MM-DD) of a CLEANING maintenance log for [firearmId], or null.
     */
    fun latestCleaningDate(firearmId: String, maintenanceLogs: List<MaintenanceLog>): String? =
        maintenanceLogs
            .filter { it.firearmId == firearmId && it.serviceType == ServiceType.CLEANING && it.serviceDate.isNotBlank() }
            .maxOfOrNull { it.serviceDate.trim() }

    /**
     * Computes deterministic rounds fired strictly AFTER the firearm's latest CLEANING date.
     * Same-day cleaning is always assumed to have happened AFTER same-day shooting, regardless of entry order.
     * If windowed history hasn't loaded older sessions covering [lastCleanDate], falls back safely to the stored counter.
     */
    fun calculateRoundsSinceCleaning(
        firearm: Firearm,
        sessions: List<Session>,
        maintenanceLogs: List<MaintenanceLog>,
        hasMoreHistory: Boolean = false
    ): Int {
        if (firearm.isBorrowedOrRented) return 0
        val lastCleanDate = latestCleaningDate(firearm.id, maintenanceLogs)
        if (hasMoreHistory) {
            val oldestLoadedDate = sessions.minOfOrNull { it.sessionDate.trim() }
            if (lastCleanDate == null || oldestLoadedDate == null || lastCleanDate < oldestLoadedDate) {
                return firearm.roundsSinceCleaning.coerceAtLeast(0)
            }
        }
        var total = 0
        for (session in sessions) {
            if (session.sessionType == SessionType.DRY_FIRE) continue
            val sDate = session.sessionDate.trim()
            if (lastCleanDate != null && sDate <= lastCleanDate) continue
            for (entry in session.firearmEntries) {
                if (entry.firearmId == firearm.id && entry.roundsFired > 0) {
                    total += entry.roundsFired
                }
            }
        }
        return total.coerceAtLeast(0)
    }

    /**
     * Estimates a firearm's round count as of [serviceDate] by subtracting live-fire rounds
     * recorded strictly AFTER [serviceDate] from its current lifetime rounds.
     */
    fun calculateRoundCountAtService(
        firearm: Firearm,
        serviceDate: String,
        sessions: List<Session>
    ): Int {
        val targetDate = serviceDate.trim()
        var roundsAfter = 0
        for (session in sessions) {
            if (session.sessionType == SessionType.DRY_FIRE) continue
            if (session.sessionDate.trim() <= targetDate) continue
            for (entry in session.firearmEntries) {
                if (entry.firearmId == firearm.id && entry.roundsFired > 0) {
                    roundsAfter += entry.roundsFired
                }
            }
        }
        return (firearm.lifetimeRounds - roundsAfter).coerceAtLeast(0)
    }

    /**
     * Evaluates cleaning health with amber warning at >= 80% and red alert at >= 100%.
     */
    fun cleaningHealth(firearm: Firearm): CleaningHealth {
        val interval = firearm.cleaningIntervalRounds.coerceAtLeast(1)
        val since = firearm.roundsSinceCleaning.coerceAtLeast(0)
        val rawRatio = since.toFloat() / interval.toFloat()
        val percent = ((since * 100.0) / interval).toInt()
        val status = when {
            since >= interval -> CleaningHealthStatus.DUE
            rawRatio >= 0.80f -> CleaningHealthStatus.WARNING
            else -> CleaningHealthStatus.OK
        }
        return CleaningHealth(
            roundsSinceCleaning = since,
            cleaningIntervalRounds = interval,
            progress = rawRatio.coerceIn(0f, 1f),
            percent = percent,
            status = status
        )
    }

    /**
     * Computes rolling 30-day and Year-to-Date rollups split by SessionType.
     */
    fun sessionAmmoCost(
        session: Session,
        bucketsById: Map<String, com.rangevault.model.AmmoBucket> = emptyMap()
    ): Double? {
        if (session.sessionType == SessionType.DRY_FIRE) return null
        var sum = 0.0
        var hasAny = false
        for (entry in session.firearmEntries) {
            if (entry.roundsFired <= 0) continue
            val cpr = entry.ammoCprSnapshot?.takeIf { it >= 0.0 && it.isFinite() }
                ?: entry.ammoBucketId?.takeIf { it.isNotBlank() }?.let { id ->
                    bucketsById[id]?.weightedAvgCpr?.takeIf { it >= 0.0 && it.isFinite() }
                }
                ?: continue
            sum += entry.roundsFired * cpr
            hasAny = true
        }
        return if (hasAny) sum else null
    }

    fun sessionRangeCost(
        session: Session,
        rangesById: Map<String, com.rangevault.model.RangeLocation> = emptyMap(),
        rangesByName: Map<String, com.rangevault.model.RangeLocation> = emptyMap()
    ): Double? {
        if (session.sessionType == SessionType.DRY_FIRE) return null
        session.rangeFeeSnapshot?.takeIf { it >= 0.0 && it.isFinite() }?.let { return it }
        if (session.rangeFeeCustom) return null
        val matched = session.rangeId?.let { rangesById[it] }
            ?: session.location?.trim()?.lowercase()?.let { rangesByName[it] }
        return matched?.visitFee?.takeIf { it >= 0.0 && it.isFinite() }
    }

    fun sessionTotalCost(
        session: Session,
        bucketsById: Map<String, com.rangevault.model.AmmoBucket> = emptyMap(),
        rangesById: Map<String, com.rangevault.model.RangeLocation> = emptyMap(),
        rangesByName: Map<String, com.rangevault.model.RangeLocation> = emptyMap()
    ): Double? {
        val ammo = sessionAmmoCost(session, bucketsById)
        val range = sessionRangeCost(session, rangesById, rangesByName)
        if (ammo == null && range == null) return null
        return (ammo ?: 0.0) + (range ?: 0.0)
    }

    fun calculateRollups(
        sessions: List<Session>,
        todayIso: String,
        ammoBuckets: List<com.rangevault.model.AmmoBucket> = emptyList(),
        ranges: List<com.rangevault.model.RangeLocation> = emptyList()
    ): ActivityRollup {
        val today = runCatching { LocalDate.parse(todayIso) }.getOrNull()
            ?: return ActivityRollup(ActivityCounts(), ActivityCounts())
        val thirtyDaysAgo = today.minus(30, DateTimeUnit.DAY)
        val yearStart = LocalDate(today.year, 1, 1)
        val bucketsById = ammoBuckets.associateBy { it.id }
        val rangesById = ranges.associateBy { it.id }
        val rangesByName = ranges.associateBy { it.name.trim().lowercase() }

        var rLive = 0; var rDry = 0; var rClass = 0; var rMatch = 0; var rRounds = 0; var rSpend = 0.0
        var yLive = 0; var yDry = 0; var yClass = 0; var yMatch = 0; var yRounds = 0; var ySpend = 0.0

        for (session in sessions) {
            val d = runCatching { LocalDate.parse(session.sessionDate) }.getOrNull() ?: continue
            val cost = sessionTotalCost(session, bucketsById, rangesById, rangesByName)?.takeIf { it > 0.0 } ?: 0.0
            if (d in thirtyDaysAgo..today) {
                when (session.sessionType) {
                    SessionType.LIVE_FIRE -> rLive++
                    SessionType.DRY_FIRE -> rDry++
                    SessionType.CLASS -> rClass++
                    SessionType.MATCH -> rMatch++
                }
                rRounds += session.totalRounds
                rSpend += cost
            }
            if (d in yearStart..today) {
                when (session.sessionType) {
                    SessionType.LIVE_FIRE -> yLive++
                    SessionType.DRY_FIRE -> yDry++
                    SessionType.CLASS -> yClass++
                    SessionType.MATCH -> yMatch++
                }
                yRounds += session.totalRounds
                ySpend += cost
            }
        }

        return ActivityRollup(
            rolling30Days = ActivityCounts(rLive, rDry, rClass, rMatch, rRounds, rSpend),
            yearToDate = ActivityCounts(yLive, yDry, yClass, yMatch, yRounds, ySpend)
        )
    }

    /**
     * Extracts ordered autocomplete suggestions from cached sessions (most recent first).
     */
    fun buildAutocompleteMemory(sessions: List<Session>): AutocompleteMemory {
        val sorted = sessions.sortedByDescending { it.sessionDate }
        val locations = LinkedHashSet<String>()
        val instructors = LinkedHashSet<String>()
        val ammoBrands = LinkedHashSet<String>()
        val ammoTypes = LinkedHashSet<String>()
        val ammoGrains = LinkedHashSet<Int>()
        val targetDistancesYds = LinkedHashSet<Int>()
        val drillNames = LinkedHashSet<String>()
        val ammoPresets = LinkedHashSet<AmmoPreset>()

        // Default popular presets always available if not already present
        val defaultPresets = listOf(
            AmmoPreset(grain = 124, type = "FMJ"),
            AmmoPreset(grain = 115, type = "FMJ"),
            AmmoPreset(grain = 147, type = "JHP")
        )

        for (s in sorted) {
            if (s.sessionType != SessionType.DRY_FIRE) {
                s.location?.trim()?.takeIf { it.isNotEmpty() && !RangeLocationUtils.isHomeName(it) }?.let { locations.add(it) }
            }
            s.instructorOrOrg?.trim()?.takeIf { it.isNotEmpty() }?.let { instructors.add(it) }
            for (e in s.firearmEntries) {
                e.ammoBrand?.trim()?.takeIf { it.isNotEmpty() }?.let { ammoBrands.add(it) }
                e.ammoType?.trim()?.takeIf { it.isNotEmpty() }?.let { ammoTypes.add(it) }
                e.ammoGrain?.takeIf { it > 0 }?.let { ammoGrains.add(it) }
                if (e.ammoGrain != null || !e.ammoType.isNullOrBlank()) {
                    ammoPresets.add(AmmoPreset(brand = e.ammoBrand?.trim(), grain = e.ammoGrain, type = e.ammoType?.trim()))
                }
                for (d in e.drills) {
                    d.name.trim().takeIf { it.isNotEmpty() }?.let { drillNames.add(it) }
                    d.distanceYds?.takeIf { it > 0 }?.let { targetDistancesYds.add(it) }
                }
            }
            for (p in s.photos) {
                (p.analysis?.distanceYds ?: p.distanceYds)?.takeIf { it > 0 }?.let { targetDistancesYds.add(it) }
            }
        }
        defaultPresets.forEach { ammoPresets.add(it) }

        return AutocompleteMemory(
            locations = locations.toList(),
            instructors = instructors.toList(),
            ammoBrands = ammoBrands.toList(),
            drillNames = drillNames.toList(),
            ammoPresets = ammoPresets.take(8),
            mostRecentLocation = locations.firstOrNull(),
            ammoTypes = ammoTypes.toList(),
            ammoGrains = ammoGrains.toList(),
            targetDistancesYds = targetDistancesYds.toList()
        )
    }

    /**
     * Computes deterministic SHA-256 importHash for idempotent CSV imports:
     * SHA-256(sessionDate | sessionType | normalizedLocation | sorted firearm names | totalRounds).
     */
    fun computeImportHash(
        sessionDate: String,
        sessionType: SessionType,
        firearmNames: List<String>,
        totalRounds: Int,
        location: String? = null
    ): String {
        val canonicalFirearms = firearmNames
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
            .sorted()
            .joinToString(",")
        val canonicalLocation = location?.trim()?.lowercase().orEmpty()
        val payload = "${sessionDate.trim()}|${sessionType.name}|$canonicalLocation|$canonicalFirearms|$totalRounds"
        return Sha256.hashHex(payload)
    }

    /**
     * Masks an email address before displaying in UI labels (PII protection).
     * e.g., "shooter@example.com" -> "sh***@example.com"
     */
    fun maskEmail(email: String?): String? {
        if (email.isNullOrBlank()) return null
        val atIdx = email.indexOf('@')
        if (atIdx <= 0) return "***"
        val local = email.substring(0, atIdx)
        val domain = email.substring(atIdx)
        val visible = local.take(2)
        return "$visible***$domain"
    }

    /**
     * Creates a URL-safe slug from a firearm name for deterministic IDs.
     */
    fun slugify(input: String): String {
        val slug = input.trim().lowercase()
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
        return slug.ifEmpty { "firearm" }
    }
}
