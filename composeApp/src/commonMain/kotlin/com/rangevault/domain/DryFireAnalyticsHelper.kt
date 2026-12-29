package com.rangevault.domain

import com.rangevault.i18n.AppLocale
import com.rangevault.model.DrillEntry
import com.rangevault.model.Firearm
import com.rangevault.model.FirearmType
import com.rangevault.model.Session
import com.rangevault.model.SessionType
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlin.math.roundToInt

data class DryFireStringPoint(
    val id: String,
    val sessionId: String,
    val sessionDate: String,
    val firearmId: String,
    val firearmName: String,
    val firearmType: FirearmType = FirearmType.PISTOL,
    val drillName: String,
    val repTimesSec: List<Double>,
    val repCount: Int,
    val bestTimeSec: Double,
    val avgTimeSec: Double,
    val parTimeSec: Double? = null,
    val underParCount: Int? = null,
    val notes: String? = null
)

data class DryFireSummary(
    val stringCount: Int = 0,
    val totalReps: Int = 0,
    val totalMinutes: Int = 0,
    val bestTimeSec: Double? = null,
    val averageTimeSec: Double? = null,
    val underParCount: Int = 0,
    val parTrackedReps: Int = 0
) {
    val underParPercent: Double?
        get() = if (parTrackedReps > 0) (underParCount * 100.0) / parTrackedReps else null
}

data class DryFireChartBucket(
    val label: String,
    val fullDateLabel: String,
    val pointCount: Int,
    val bestTimeSec: Double,
    val avgTimeSec: Double,
    val parTimeSec: Double? = null,
    val representative: DryFireStringPoint
)

object DryFireAnalyticsHelper {

    fun buildDrillEntry(
        drillName: String,
        repTimesSec: List<Double>,
        parTimeSec: Double?,
        notes: String? = null
    ): DrillEntry {
        val cleanTimes = repTimesSec.filter { it > 0.0 }.map { round2(it) }
        val bestSec = cleanTimes.minOrNull()
        val avgSec = if (cleanTimes.isNotEmpty()) round2(cleanTimes.average()) else null
        val beatParCount = if (parTimeSec != null && cleanTimes.isNotEmpty()) {
            cleanTimes.count { it <= parTimeSec + 0.005 }
        } else null

        val summaryParts = buildList {
            if (cleanTimes.isNotEmpty()) {
                add("${cleanTimes.size} reps")
                bestSec?.let { add("Best ${DryFireTimerEngine.formatSeconds(it)}s") }
                avgSec?.let { add("Avg ${DryFireTimerEngine.formatSeconds(it)}s") }
                if (parTimeSec != null && beatParCount != null) {
                    add("Par ${DryFireTimerEngine.formatSeconds(parTimeSec)}s ($beatParCount/${cleanTimes.size} under)")
                }
            } else if (parTimeSec != null) {
                add("Par ${DryFireTimerEngine.formatSeconds(parTimeSec)}s")
            }
            notes?.takeIf { it.isNotBlank() }?.let { add(it.trim()) }
        }

        return DrillEntry(
            name = drillName.trim().ifBlank { "Dry-Fire Par Timer" },
            parTimeSec = parTimeSec?.let { round2(it) },
            firstShotSec = cleanTimes.firstOrNull(),
            bestTimeSec = bestSec,
            avgTimeSec = avgSec,
            repCount = cleanTimes.size.takeIf { it > 0 },
            underParCount = beatParCount,
            repTimesSec = cleanTimes,
            scoreOrNotes = summaryParts.joinToString(" • ").ifBlank { null }
        )
    }

    /**
     * Extracts chronological timed dry-fire string points across all DRY_FIRE sessions.
     * Supports both structured `repTimesSec` strings and legacy drills that only stored `bestTimeSec` / `firstShotSec`.
     */
    fun extractDryFirePoints(
        sessions: List<Session>,
        firearms: List<Firearm>
    ): List<DryFireStringPoint> {
        val firearmNameById = firearms.associate { it.id to it.name }
        val firearmTypeById = firearms.associate { it.id to it.firearmType }
        val points = mutableListOf<DryFireStringPoint>()

        sessions
            .filter { it.sessionType == SessionType.DRY_FIRE }
            .sortedWith(compareBy<Session> { it.sessionDate }.thenBy { it.createdAt ?: "" }.thenBy { it.id })
            .forEach { session ->
                session.firearmEntries.forEachIndexed { entryIdx, entry ->
                    val gunName = firearmNameById[entry.firearmId]
                        ?: entry.firearmNameSnapshot.ifBlank { "Unknown Firearm" }
                    entry.drills.forEachIndexed { drillIdx, drill ->
                        val times = drill.repTimesSec.filter { it > 0.0 }
                        val best = times.minOrNull()
                            ?: drill.bestTimeSec?.takeIf { it > 0.0 }
                            ?: drill.firstShotSec?.takeIf { it > 0.0 }
                            ?: return@forEachIndexed
                        val avg = if (times.isNotEmpty()) {
                            round2(times.average())
                        } else {
                            drill.avgTimeSec?.takeIf { it > 0.0 } ?: round2(best)
                        }
                        val reps = times.size.takeIf { it > 0 } ?: drill.repCount?.takeIf { it > 0 } ?: 1
                        val par = drill.parTimeSec?.takeIf { it > 0.0 }
                        val underPar = when {
                            drill.underParCount != null -> drill.underParCount
                            par != null && times.isNotEmpty() -> times.count { it <= par + 0.005 }
                            par != null -> if (best <= par + 0.005) 1 else 0
                            else -> null
                        }
                        points += DryFireStringPoint(
                            id = "${session.id}-$entryIdx-$drillIdx",
                            sessionId = session.id,
                            sessionDate = session.sessionDate,
                            firearmId = entry.firearmId,
                            firearmName = gunName,
                            firearmType = firearmTypeById[entry.firearmId] ?: FirearmType.PISTOL,
                            drillName = drill.name.trim().ifBlank { "Dry-Fire Par Timer" },
                            repTimesSec = times,
                            repCount = reps,
                            bestTimeSec = round2(best),
                            avgTimeSec = round2(avg),
                            parTimeSec = par,
                            underParCount = underPar,
                            notes = drill.scoreOrNotes
                        )
                    }
                }
            }

        return points
    }

    fun extractDistinctDrills(points: List<DryFireStringPoint>): List<String> =
        points.map { it.drillName }.distinct().sortedBy { it.lowercase() }

    fun extractDistinctYears(points: List<DryFireStringPoint>): List<Int> =
        points.mapNotNull { SessionHistoryHelper.parseYear(it.sessionDate) }.distinct().sortedDescending()

    /**
     * Filters points by firearm, drill, year, or rolling time window (`daysWindow`: 30, 90, -1 for YTD, null for ALL).
     */
    fun filterPoints(
        points: List<DryFireStringPoint>,
        firearmId: String? = null,
        firearmType: FirearmType? = null,
        drillName: String? = null,
        year: Int? = null,
        daysWindow: Int? = null,
        todayIso: String? = null
    ): List<DryFireStringPoint> {
        val today = todayIso?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        return points.filter { pt ->
            val okType = firearmType == null || pt.firearmType == firearmType
            val okGun = firearmId == null || pt.firearmId == firearmId
            val okDrill = drillName == null || pt.drillName.equals(drillName, ignoreCase = true)
            val okDate = matchesDateFilter(pt.sessionDate, year, daysWindow, today)
            okType && okGun && okDrill && okDate
        }
    }

    fun computeDryFireMinutes(
        sessions: List<Session>,
        firearmId: String? = null,
        firearmType: FirearmType? = null,
        firearms: List<Firearm> = emptyList(),
        year: Int? = null,
        daysWindow: Int? = null,
        todayIso: String? = null
    ): Int {
        val today = todayIso?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        val typeIds = if (firearmType != null && firearms.isNotEmpty()) {
            firearms.filter { it.firearmType == firearmType }.mapTo(HashSet()) { it.id }
        } else null
        return sessions
            .filter { s ->
                s.sessionType == SessionType.DRY_FIRE &&
                    (firearmId == null || firearmId in s.firearmIds || s.firearmEntries.any { it.firearmId == firearmId }) &&
                    (typeIds == null || s.firearmIds.any { it in typeIds } || s.firearmEntries.any { it.firearmId in typeIds }) &&
                    matchesDateFilter(s.sessionDate, year, daysWindow, today)
            }
            .sumOf { it.durationMinutes ?: 0 }
    }

    fun summarize(points: List<DryFireStringPoint>, totalMinutes: Int = 0): DryFireSummary {
        if (points.isEmpty()) {
            return DryFireSummary(totalMinutes = totalMinutes)
        }
        val totalReps = points.sumOf { it.repCount }
        val best = points.minOf { it.bestTimeSec }
        // Weighted average across reps when rep counts differ
        val weightedSum = points.sumOf { it.avgTimeSec * it.repCount }
        val avg = if (totalReps > 0) round2(weightedSum / totalReps) else round2(points.map { it.avgTimeSec }.average())
        var underPar = 0
        var parTracked = 0
        points.forEach { pt ->
            if (pt.parTimeSec != null && pt.underParCount != null) {
                underPar += pt.underParCount
                parTracked += pt.repCount
            }
        }
        return DryFireSummary(
            stringCount = points.size,
            totalReps = totalReps,
            totalMinutes = totalMinutes,
            bestTimeSec = round2(best),
            averageTimeSec = avg,
            underParCount = underPar,
            parTrackedReps = parTracked
        )
    }

    fun buildChartBuckets(
        points: List<DryFireStringPoint>,
        bucketMonthly: Boolean,
        locale: AppLocale
    ): List<DryFireChartBucket> {
        if (points.isEmpty()) return emptyList()
        if (!bucketMonthly) {
            return points.map { pt ->
                DryFireChartBucket(
                    label = pt.sessionDate.takeLast(5),
                    fullDateLabel = pt.sessionDate,
                    pointCount = 1,
                    bestTimeSec = pt.bestTimeSec,
                    avgTimeSec = pt.avgTimeSec,
                    parTimeSec = pt.parTimeSec,
                    representative = pt
                )
            }
        }

        val byMonth = LinkedHashMap<String, MutableList<DryFireStringPoint>>()
        for (pt in points) {
            val y = SessionHistoryHelper.parseYear(pt.sessionDate) ?: 0
            val m = SessionHistoryHelper.parseMonth(pt.sessionDate) ?: 0
            val key = if (y > 0 && m > 0) "$y-${m.toString().padStart(2, '0')}" else pt.sessionDate.take(7)
            byMonth.getOrPut(key) { mutableListOf() }.add(pt)
        }
        return byMonth.entries.map { (monthKey, list) ->
            val yr = SessionHistoryHelper.parseYear(list.first().sessionDate) ?: 0
            val mo = SessionHistoryHelper.parseMonth(list.first().sessionDate) ?: 1
            val shortLabel = SessionHistoryHelper.shortMonthYear(yr, mo, locale)
            val fullLabel = SessionHistoryHelper.localizedMonthYear(yr, mo, locale)
            val totalReps = list.sumOf { it.repCount }.coerceAtLeast(1)
            val weightedAvg = list.sumOf { it.avgTimeSec * it.repCount } / totalReps
            val avgPar = list.mapNotNull { it.parTimeSec }.takeIf { it.isNotEmpty() }?.average()
            DryFireChartBucket(
                label = shortLabel,
                fullDateLabel = fullLabel,
                pointCount = list.size,
                bestTimeSec = round2(list.minOf { it.bestTimeSec }),
                avgTimeSec = round2(weightedAvg),
                parTimeSec = avgPar?.let { round2(it) },
                representative = list.last()
            )
        }
    }

    private fun matchesDateFilter(
        sessionDate: String,
        year: Int?,
        daysWindow: Int?,
        today: LocalDate?
    ): Boolean {
        if (year != null) {
            return SessionHistoryHelper.parseYear(sessionDate) == year
        }
        if (today == null || daysWindow == null) return true
        val d = runCatching { LocalDate.parse(sessionDate) }.getOrNull() ?: return true
        return when {
            daysWindow == -1 -> d >= LocalDate(today.year, 1, 1)
            daysWindow > 0 -> d >= today.minus(daysWindow, DateTimeUnit.DAY)
            else -> true
        }
    }

    private fun round2(v: Double): Double = (v * 100.0).roundToInt() / 100.0
}
