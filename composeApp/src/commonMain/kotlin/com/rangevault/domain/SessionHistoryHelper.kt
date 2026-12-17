package com.rangevault.domain

import com.rangevault.i18n.tr
import com.rangevault.model.Session
import com.rangevault.model.SessionType
import com.rangevault.model.TargetMetrics

data class SessionMonthGroup(
    val monthKey: String, // "YYYY-MM"
    val year: Int,
    val month: Int,
    val sessions: List<Session>,
    val totalRounds: Int,
    val totalDryFireMinutes: Int,
    val liveFireCount: Int,
    val dryFireCount: Int
)

data class SessionFilterSummary(
    val sessionCount: Int,
    val liveFireCount: Int,
    val dryFireCount: Int,
    val totalRounds: Int,
    val totalDryFireMinutes: Int
)

data class AnalyticsChartBucket(
    val label: String,         // e.g. "2026-12" or "2026-12-10"
    val shortLabel: String,    // e.g. "Dec '26" or "12/10"
    val pointCount: Int,
    val avgMeanRadiusMoa: Double,
    val avgMeanRadiusIn: Double,
    val avgExtremeSpreadMoa: Double,
    val avgExtremeSpreadIn: Double,
    val avgRingScorePercent: Double,
    val representativePoint: AnalyzedTargetPoint
)

object SessionHistoryHelper {

    fun parseYear(isoDate: String): Int? =
        isoDate.take(4).toIntOrNull()?.takeIf { it in 1900..2100 }

    fun parseMonth(isoDate: String): Int? =
        if (isoDate.length >= 7) isoDate.substring(5, 7).toIntOrNull()?.takeIf { it in 1..12 } else null

    fun extractDistinctYears(sessions: List<Session>): List<Int> =
        sessions.mapNotNull { parseYear(it.sessionDate) }.distinct().sortedDescending()

    fun extractDistinctAnalyticsYears(points: List<AnalyzedTargetPoint>): List<Int> =
        points.mapNotNull { parseYear(it.sessionDate) }.distinct().sortedDescending()

    fun filterSessions(
        sessions: List<Session>,
        firearmId: String? = null,
        sessionType: SessionType? = null,
        year: Int? = null,
        searchQuery: String = ""
    ): List<Session> {
        val needle = searchQuery.trim().lowercase()
        return sessions.filter { s ->
            val okGun = firearmId == null || firearmId in s.firearmIds
            val okType = sessionType == null || s.sessionType == sessionType
            val okYear = year == null || parseYear(s.sessionDate) == year
            val okQuery = needle.isEmpty() || matchesSearch(s, needle)
            okGun && okType && okYear && okQuery
        }
    }

    private fun matchesSearch(s: Session, needle: String): Boolean {
        if (s.sessionDate.lowercase().contains(needle)) return true
        if (s.notes?.lowercase()?.contains(needle) == true) return true
        if (s.location?.lowercase()?.contains(needle) == true) return true
        if (s.instructorOrOrg?.lowercase()?.contains(needle) == true) return true
        for (entry in s.firearmEntries) {
            if (entry.firearmNameSnapshot.lowercase().contains(needle)) return true
            if (entry.ammoBrand?.lowercase()?.contains(needle) == true) return true
            if (entry.ammoType?.lowercase()?.contains(needle) == true) return true
            if (entry.ammoGrain != null && "${entry.ammoGrain}gr".contains(needle)) return true
            for (drill in entry.drills) {
                if (drill.name.lowercase().contains(needle)) return true
                if (drill.scoreOrNotes?.lowercase()?.contains(needle) == true) return true
            }
        }
        return false
    }

    fun summarizeSessions(sessions: List<Session>): SessionFilterSummary {
        var live = 0
        var dry = 0
        var rounds = 0
        var dryMin = 0
        for (s in sessions) {
            rounds += s.totalRounds
            if (s.sessionType == SessionType.DRY_FIRE) {
                dry++
                dryMin += s.durationMinutes ?: 0
            } else {
                live++
            }
        }
        return SessionFilterSummary(
            sessionCount = sessions.size,
            liveFireCount = live,
            dryFireCount = dry,
            totalRounds = rounds,
            totalDryFireMinutes = dryMin
        )
    }

    fun groupByMonth(sessions: List<Session>): List<SessionMonthGroup> {
        if (sessions.isEmpty()) return emptyList()
        val grouped = LinkedHashMap<String, MutableList<Session>>()
        for (s in sessions) {
            val y = parseYear(s.sessionDate) ?: 0
            val m = parseMonth(s.sessionDate) ?: 0
            val key = if (y > 0 && m > 0) "$y-${m.toString().padStart(2, '0')}" else "0000-00"
            grouped.getOrPut(key) { mutableListOf() }.add(s)
        }
        return grouped.entries.map { (key, list) ->
            val y = parseYear(list.first().sessionDate) ?: 0
            val m = parseMonth(list.first().sessionDate) ?: 0
            val summary = summarizeSessions(list)
            SessionMonthGroup(
                monthKey = key,
                year = y,
                month = m,
                sessions = list,
                totalRounds = summary.totalRounds,
                totalDryFireMinutes = summary.totalDryFireMinutes,
                liveFireCount = summary.liveFireCount,
                dryFireCount = summary.dryFireCount
            )
        }
    }

    fun localizedMonthYear(year: Int, month: Int, isEs: Boolean): String {
        if (year <= 0 || month !in 1..12) return tr(isEs, "Undated", "Sin fecha")
        val en = listOf(
            "January", "February", "March", "April", "May", "June",
            "July", "August", "September", "October", "November", "December"
        )
        val es = listOf(
            "Enero", "Febrero", "Marzo", "Abril", "Mayo", "Junio",
            "Julio", "Agosto", "Septiembre", "Octubre", "Noviembre", "Diciembre"
        )
        val name = if (isEs) es[month - 1] else en[month - 1]
        return "$name $year"
    }

    fun shortMonthYear(year: Int, month: Int, isEs: Boolean): String {
        if (year <= 0 || month !in 1..12) return "—"
        val en = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
        val es = listOf("Ene", "Feb", "Mar", "Abr", "May", "Jun", "Jul", "Ago", "Sep", "Oct", "Nov", "Dic")
        val name = if (isEs) es[month - 1] else en[month - 1]
        return "$name '${(year % 100).toString().padStart(2, '0')}"
    }

    /**
     * Converts chronological [AnalyzedTargetPoint]s into monthly average buckets when [bucketMonthly]
     * is true, keeping long multi-year trend charts readable instead of overlapping 100+ dots.
     */
    fun buildAnalyticsChartBuckets(
        points: List<AnalyzedTargetPoint>,
        bucketMonthly: Boolean,
        isEs: Boolean
    ): List<AnalyticsChartBucket> {
        if (points.isEmpty()) return emptyList()
        if (!bucketMonthly) {
            return points.map { pt ->
                val m: TargetMetrics = pt.analysis.metrics
                AnalyticsChartBucket(
                    label = pt.sessionDate,
                    shortLabel = if (pt.sessionDate.length >= 10) pt.sessionDate.substring(5, 10) else pt.sessionDate,
                    pointCount = 1,
                    avgMeanRadiusMoa = m.meanRadiusMoa,
                    avgMeanRadiusIn = m.meanRadiusIn,
                    avgExtremeSpreadMoa = m.extremeSpreadMoa,
                    avgExtremeSpreadIn = m.extremeSpreadIn,
                    avgRingScorePercent = m.ringScorePercent,
                    representativePoint = pt
                )
            }
        }
        val grouped = LinkedHashMap<String, MutableList<AnalyzedTargetPoint>>()
        for (pt in points) {
            val y = parseYear(pt.sessionDate) ?: 0
            val m = parseMonth(pt.sessionDate) ?: 0
            val key = if (y > 0 && m > 0) "$y-${m.toString().padStart(2, '0')}" else pt.sessionDate
            grouped.getOrPut(key) { mutableListOf() }.add(pt)
        }
        return grouped.entries.map { (key, list) ->
            val y = parseYear(list.first().sessionDate) ?: 0
            val m = parseMonth(list.first().sessionDate) ?: 0
            val n = list.size.toDouble().coerceAtLeast(1.0)
            AnalyticsChartBucket(
                label = if (y > 0 && m > 0) localizedMonthYear(y, m, isEs) else key,
                shortLabel = if (y > 0 && m > 0) shortMonthYear(y, m, isEs) else key,
                pointCount = list.size,
                avgMeanRadiusMoa = list.sumOf { it.analysis.metrics.meanRadiusMoa } / n,
                avgMeanRadiusIn = list.sumOf { it.analysis.metrics.meanRadiusIn } / n,
                avgExtremeSpreadMoa = list.sumOf { it.analysis.metrics.extremeSpreadMoa } / n,
                avgExtremeSpreadIn = list.sumOf { it.analysis.metrics.extremeSpreadIn } / n,
                avgRingScorePercent = list.sumOf { it.analysis.metrics.ringScorePercent } / n,
                representativePoint = list.last()
            )
        }
    }
}
