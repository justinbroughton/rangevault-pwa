package com.rangevault.domain

import com.rangevault.model.DrillEntry
import com.rangevault.model.Firearm
import com.rangevault.model.FirearmEntry
import com.rangevault.model.FirearmType
import com.rangevault.model.Session
import com.rangevault.model.SessionPhoto
import com.rangevault.model.SessionType
import com.rangevault.model.TargetAnalysis
import com.rangevault.model.TargetMetrics
import kotlin.test.Test
import kotlin.test.assertEquals

class MultiFirearmAnalyticsTest {

    private fun makePhoto(id: String, firearmId: String?, distanceYds: Int, meanRadiusMoa: Double, esIn: Double, scorePct: Double): SessionPhoto =
        SessionPhoto(
            photoId = id,
            firearmId = firearmId,
            distanceYds = distanceYds,
            analysis = TargetAnalysis(
                distanceYds = distanceYds,
                metrics = TargetMetrics(
                    shotCount = 5,
                    meanRadiusMoa = meanRadiusMoa,
                    extremeSpreadMoa = esIn * 4.0,
                    extremeSpreadIn = esIn,
                    ringScoreMax = 50,
                    ringScoreTotal = ((scorePct / 100.0) * 50).toInt(),
                    ringScorePercent = scorePct
                )
            )
        )

    @Test
    fun extractAnalyticsPointsSeparatesMultiGunSessionPhotosAndPropagatesFirearmType() {
        val pistol = Firearm(id = "g19", name = "Glock 19", caliber = "9mm", firearmType = FirearmType.PISTOL)
        val rifle = Firearm(id = "ar15", name = "AR-15", caliber = "5.56 / .223", firearmType = FirearmType.RIFLE)
        val session = Session(
            id = "s1",
            sessionDate = "2026-12-20",
            sessionType = SessionType.LIVE_FIRE,
            firearmIds = listOf("g19", "ar15"),
            firearmEntries = listOf(
                FirearmEntry(firearmId = "g19", firearmNameSnapshot = "Glock 19", roundsFired = 50),
                FirearmEntry(firearmId = "ar15", firearmNameSnapshot = "AR-15", roundsFired = 40)
            ),
            photos = listOf(
                makePhoto("p1", "g19", 15, 6.2, 2.5, 86.0),
                makePhoto("p2", "ar15", 100, 1.4, 1.5, 96.0),
                makePhoto("p3", "ar15", 50, 1.8, 1.0, 94.0)
            )
        )

        val points = TargetAnalyzer.extractAnalyticsPoints(listOf(session), listOf(pistol, rifle))
        assertEquals(3, points.size)

        val pistolPoints = points.filter { it.firearmId == "g19" }
        val riflePoints = points.filter { it.firearmId == "ar15" }
        assertEquals(1, pistolPoints.size)
        assertEquals(FirearmType.PISTOL, pistolPoints.first().firearmType)
        assertEquals(2, riflePoints.size)
        assertEquals(FirearmType.RIFLE, riflePoints.first().firearmType)

        val breakdowns = TargetAnalyzer.summarizeByFirearm(points)
        assertEquals(2, breakdowns.size)
        assertEquals("ar15", breakdowns[0].firearmId)
        assertEquals(FirearmType.RIFLE, breakdowns[0].firearmType)
        assertEquals(2, breakdowns[0].summary.targetCount)
        assertEquals("g19", breakdowns[1].firearmId)
        assertEquals(1, breakdowns[1].summary.targetCount)
    }

    @Test
    fun dryFireAnalyticsFiltersByFirearmType() {
        val pistol = Firearm(id = "g19", name = "Glock 19", caliber = "9mm", firearmType = FirearmType.PISTOL)
        val rifle = Firearm(id = "ar15", name = "AR-15", caliber = "5.56 / .223", firearmType = FirearmType.RIFLE)
        val s1 = Session(
            id = "df1",
            sessionDate = "2026-12-20",
            sessionType = SessionType.DRY_FIRE,
            durationMinutes = 15,
            firearmIds = listOf("g19"),
            firearmEntries = listOf(
                FirearmEntry(
                    firearmId = "g19",
                    firearmNameSnapshot = "Glock 19",
                    drills = listOf(DrillEntry(name = "Draw", bestTimeSec = 1.2, avgTimeSec = 1.3, repCount = 5))
                )
            )
        )
        val s2 = Session(
            id = "df2",
            sessionDate = "2026-12-21",
            sessionType = SessionType.DRY_FIRE,
            durationMinutes = 10,
            firearmIds = listOf("ar15"),
            firearmEntries = listOf(
                FirearmEntry(
                    firearmId = "ar15",
                    firearmNameSnapshot = "AR-15",
                    drills = listOf(DrillEntry(name = "Low Ready", bestTimeSec = 0.9, avgTimeSec = 1.0, repCount = 5))
                )
            )
        )

        val pts = DryFireAnalyticsHelper.extractDryFirePoints(listOf(s1, s2), listOf(pistol, rifle))
        assertEquals(2, pts.size)
        val rifleOnly = DryFireAnalyticsHelper.filterPoints(pts, firearmType = FirearmType.RIFLE)
        assertEquals(listOf("ar15"), rifleOnly.map { it.firearmId })
        assertEquals(
            10,
            DryFireAnalyticsHelper.computeDryFireMinutes(
                sessions = listOf(s1, s2),
                firearmType = FirearmType.RIFLE,
                firearms = listOf(pistol, rifle)
            )
        )
    }
}
