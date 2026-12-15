package com.rangevault.domain

import com.rangevault.model.Firearm
import com.rangevault.model.Session
import com.rangevault.model.SessionPhoto
import com.rangevault.model.ShotMarker
import com.rangevault.model.TargetAnalysis
import com.rangevault.model.TargetCalibration
import com.rangevault.model.TargetMetrics
import com.rangevault.model.TargetPreset
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class AnalyzedTargetPoint(
    val sessionId: String,
    val sessionDate: String,
    val location: String?,
    val firearmId: String?,
    val firearmName: String,
    val photo: SessionPhoto,
    val analysis: TargetAnalysis
)

data class AccuracySummary(
    val targetCount: Int = 0,
    val totalShots: Int = 0,
    val avgMeanRadiusMoa: Double = 0.0,
    val avgExtremeSpreadMoa: Double = 0.0,
    val avgMeanRadiusIn: Double = 0.0,
    val avgExtremeSpreadIn: Double = 0.0,
    val avgScorePercent: Double = 0.0,
    val bestGroupPoint: AnalyzedTargetPoint? = null,
    val avgPoiXIn: Double = 0.0,
    val avgPoiYIn: Double = 0.0,
    val avgPoiXMoa: Double = 0.0,
    val avgPoiYMoa: Double = 0.0
)

/**
 * Pure-Kotlin ballistics & target group geometry calculator.
 * Uses true MOA (1 MOA = 1.04719755" at 100 yards = 0.0104719755" per yard).
 */
object TargetAnalyzer {

    const val INCHES_PER_MOA_PER_YARD = 0.0104719755

    /**
     * Converts a normalized image point (0..1, 0..1) into inches relative to the target center (POA).
     * Positive X = Right, Positive Y = Up.
     */
    fun toInchesFromCenter(
        normX: Double,
        normY: Double,
        calibration: TargetCalibration,
        targetDiameterIn: Double
    ): Pair<Double, Double> {
        val safeRadiusX = calibration.radiusNorm.coerceAtLeast(0.01)
        val safeAspect = calibration.aspectRatio.coerceIn(0.2, 5.0)
        val safeRadiusY = safeRadiusX * safeAspect
        val halfDiameter = targetDiameterIn.coerceAtLeast(0.5) / 2.0

        val dxIn = ((normX - calibration.centerX) / safeRadiusX) * halfDiameter
        val dyIn = -(((normY - calibration.centerY) / safeRadiusY) * halfDiameter)
        return dxIn to dyIn
    }

    /**
     * Converts inches relative to target center (+Right, +Up) back to normalized image coordinates.
     */
    fun toNormalized(
        dxIn: Double,
        dyIn: Double,
        calibration: TargetCalibration,
        targetDiameterIn: Double
    ): Pair<Double, Double> {
        val safeRadiusX = calibration.radiusNorm.coerceAtLeast(0.01)
        val safeAspect = calibration.aspectRatio.coerceIn(0.2, 5.0)
        val safeRadiusY = safeRadiusX * safeAspect
        val halfDiameter = targetDiameterIn.coerceAtLeast(0.5) / 2.0

        val normX = calibration.centerX + (dxIn / halfDiameter) * safeRadiusX
        val normY = calibration.centerY - (dyIn / halfDiameter) * safeRadiusY
        return normX to normY
    }

    fun inchesToMoa(inches: Double, distanceYds: Int): Double {
        val yds = distanceYds.coerceAtLeast(1).toDouble()
        return inches / (yds * INCHES_PER_MOA_PER_YARD)
    }

    /**
     * Scores a single shot against standard concentric target rings scaled to targetDiameterIn.
     * Applies standard line-breaker (gauge) scoring: if the outer edge of the bullet hole
     * (radiusFromCenterIn - caliberDiameterIn / 2) touches a higher ring, it earns the higher score.
     * - 10 pts: Bullseye center
     * -  9 pts: Inner 9-ring
     * -  8 pts: Middle 8-ring
     * -  7 pts: Outer 7-ring
     * -  0 pts: Outside target ring
     */
    fun scoreShotRing(
        radiusFromCenterIn: Double,
        preset: TargetPreset,
        targetDiameterIn: Double,
        caliberDiameterIn: Double = 0.355
    ): Int {
        val scale = if (preset.defaultDiameterIn > 0.0) {
            targetDiameterIn.coerceAtLeast(0.5) / preset.defaultDiameterIn
        } else 1.0
        val bulletRadiusIn = caliberDiameterIn.coerceIn(0.0, 1.0) / 2.0
        val effectiveRadius = (radiusFromCenterIn - bulletRadiusIn).coerceAtLeast(0.0)
        val rBull = preset.bullseyeRadiusIn * scale
        val r9 = preset.ring9RadiusIn * scale
        val r8 = preset.ring8RadiusIn * scale
        val r7 = preset.ring7RadiusIn * scale
        return when {
            effectiveRadius <= rBull -> 10
            effectiveRadius <= r9 -> 9
            effectiveRadius <= r8 -> 8
            effectiveRadius <= r7 -> 7
            else -> 0
        }
    }

    /**
     * Computes complete TargetAnalysis metrics from calibration, distance, preset, caliber, and shots.
     */
    fun analyze(
        preset: TargetPreset,
        targetDiameterIn: Double,
        distanceYds: Int,
        calibration: TargetCalibration,
        rawShots: List<ShotMarker>,
        opticClickMoa: Double = 1.0,
        caliberDiameterIn: Double = 0.355
    ): TargetAnalysis {
        val safeDiameter = targetDiameterIn.coerceIn(1.0, 48.0)
        val safeDistance = distanceYds.coerceIn(1, 1000)
        val safeClickMoa = opticClickMoa.coerceIn(0.05, 4.0)
        val safeCaliber = caliberDiameterIn.coerceIn(0.17, 0.75)

        if (rawShots.isEmpty()) {
            return TargetAnalysis(
                preset = preset,
                targetDiameterIn = safeDiameter,
                caliberDiameterIn = safeCaliber,
                distanceYds = safeDistance,
                calibration = calibration,
                shots = emptyList(),
                metrics = TargetMetrics(
                    mpiNormX = calibration.centerX,
                    mpiNormY = calibration.centerY,
                    opticClickMoa = safeClickMoa
                )
            )
        }

        val inchPoints = rawShots.map { shot ->
            toInchesFromCenter(shot.x, shot.y, calibration, safeDiameter)
        }

        val scoredShots = rawShots.mapIndexed { idx, shot ->
            val (dx, dy) = inchPoints[idx]
            val dist = hypot(dx, dy)
            shot.copy(ringScore = scoreShotRing(dist, preset, safeDiameter, safeCaliber))
        }

        val n = inchPoints.size
        val meanX = inchPoints.sumOf { it.first } / n
        val meanY = inchPoints.sumOf { it.second } / n

        var maxSpread = 0.0
        for (i in 0 until n) {
            for (j in i + 1 until n) {
                val d = hypot(
                    inchPoints[i].first - inchPoints[j].first,
                    inchPoints[i].second - inchPoints[j].second
                )
                if (d > maxSpread) maxSpread = d
            }
        }
        val edgeToEdgeSpread = if (n >= 1) maxSpread + safeCaliber else 0.0

        val radiiFromMpi = inchPoints.map { (x, y) -> hypot(x - meanX, y - meanY) }
        val meanRadius = radiiFromMpi.sum() / n
        val maxRadiusFromMpi = radiiFromMpi.maxOrNull() ?: 0.0

        val minX = inchPoints.minOf { it.first }
        val maxX = inchPoints.maxOf { it.first }
        val minY = inchPoints.minOf { it.second }
        val maxY = inchPoints.maxOf { it.second }
        val horizontalSpread = maxX - minX
        val verticalSpread = maxY - minY

        val poiXMoa = inchesToMoa(meanX, safeDistance)
        val poiYMoa = inchesToMoa(meanY, safeDistance)

        // To move POI back to POA:
        // If POI is HIGH (+poiYMoa), dial DOWN (-elevationClicks).
        // If POI is RIGHT (+poiXMoa), dial LEFT (-windageClicks).
        val elevationClicks = (-poiYMoa / safeClickMoa).roundToInt()
        val windageClicks = (-poiXMoa / safeClickMoa).roundToInt()

        val scoreTotal = scoredShots.sumOf { it.ringScore }
        val scoreMax = n * 10
        val scorePct = if (scoreMax > 0) (scoreTotal * 100.0) / scoreMax else 0.0

        val (mpiNormX, mpiNormY) = toNormalized(meanX, meanY, calibration, safeDiameter)

        val metrics = TargetMetrics(
            shotCount = n,
            extremeSpreadIn = round2(maxSpread),
            extremeSpreadMoa = round2(inchesToMoa(maxSpread, safeDistance)),
            edgeToEdgeSpreadIn = round2(edgeToEdgeSpread),
            meanRadiusIn = round2(meanRadius),
            meanRadiusMoa = round2(inchesToMoa(meanRadius, safeDistance)),
            horizontalSpreadIn = round2(horizontalSpread),
            verticalSpreadIn = round2(verticalSpread),
            poiOffsetXIn = round2(meanX),
            poiOffsetYIn = round2(meanY),
            poiOffsetXMoa = round2(poiXMoa),
            poiOffsetYMoa = round2(poiYMoa),
            mpiNormX = mpiNormX,
            mpiNormY = mpiNormY,
            groupRadiusIn = round2(maxRadiusFromMpi),
            ringScoreTotal = scoreTotal,
            ringScoreMax = scoreMax,
            ringScorePercent = round1(scorePct),
            opticClickMoa = safeClickMoa,
            elevationClicks = elevationClicks,
            windageClicks = windageClicks
        )

        return TargetAnalysis(
            preset = preset,
            targetDiameterIn = safeDiameter,
            caliberDiameterIn = safeCaliber,
            distanceYds = safeDistance,
            calibration = calibration,
            shots = scoredShots,
            metrics = metrics
        )
    }

    fun formatPoiSummary(metrics: TargetMetrics): String {
        val vDir = when {
            metrics.poiOffsetYIn > 0.05 -> "${formatDecimal(metrics.poiOffsetYIn)}\" High"
            metrics.poiOffsetYIn < -0.05 -> "${formatDecimal(abs(metrics.poiOffsetYIn))}\" Low"
            else -> "Centered V"
        }
        val hDir = when {
            metrics.poiOffsetXIn > 0.05 -> "${formatDecimal(metrics.poiOffsetXIn)}\" Right"
            metrics.poiOffsetXIn < -0.05 -> "${formatDecimal(abs(metrics.poiOffsetXIn))}\" Left"
            else -> "Centered H"
        }
        return "$vDir, $hDir"
    }

    fun formatOpticClicks(metrics: TargetMetrics): String {
        val parts = buildList {
            if (metrics.elevationClicks > 0) add("${metrics.elevationClicks} Up")
            else if (metrics.elevationClicks < 0) add("${abs(metrics.elevationClicks)} Down")

            if (metrics.windageClicks > 0) add("${metrics.windageClicks} Right")
            else if (metrics.windageClicks < 0) add("${abs(metrics.windageClicks)} Left")
        }
        return if (parts.isEmpty()) {
            "Zeroed (@ ${formatDecimal(metrics.opticClickMoa, 2)} MOA/click)"
        } else {
            "${parts.joinToString(", ")} (@ ${formatDecimal(metrics.opticClickMoa, 2)} MOA)"
        }
    }

    /**
     * Flattens all sessions' analyzed target photos into chronological Analytics data points.
     */
    fun extractAnalyticsPoints(
        sessions: List<Session>,
        firearms: List<Firearm>
    ): List<AnalyzedTargetPoint> {
        val firearmNames = firearms.associate { it.id to it.name }
        val points = mutableListOf<AnalyzedTargetPoint>()

        for (session in sessions) {
            for (photo in session.photos) {
                val analysis = photo.analysis ?: continue
                if (analysis.metrics.shotCount <= 0) continue
                val fId = photo.firearmId ?: session.firearmIds.firstOrNull()
                val fName = fId?.let { id ->
                    firearmNames[id]
                        ?: session.firearmEntries.firstOrNull { it.firearmId == id }?.firearmNameSnapshot
                } ?: session.firearmEntries.firstOrNull()?.firearmNameSnapshot ?: "Unspecified"

                points.add(
                    AnalyzedTargetPoint(
                        sessionId = session.id,
                        sessionDate = session.sessionDate,
                        location = session.location,
                        firearmId = fId,
                        firearmName = fName,
                        photo = photo,
                        analysis = analysis
                    )
                )
            }
        }
        return points.sortedBy { it.sessionDate }
    }

    fun summarizePoints(points: List<AnalyzedTargetPoint>): AccuracySummary {
        if (points.isEmpty()) return AccuracySummary()
        val n = points.size
        val best = points.filter { it.analysis.metrics.shotCount >= 2 }
            .minByOrNull { it.analysis.metrics.meanRadiusMoa }
            ?: points.minByOrNull { it.analysis.metrics.meanRadiusMoa }

        return AccuracySummary(
            targetCount = n,
            totalShots = points.sumOf { it.analysis.metrics.shotCount },
            avgMeanRadiusMoa = round2(points.sumOf { it.analysis.metrics.meanRadiusMoa } / n),
            avgExtremeSpreadMoa = round2(points.sumOf { it.analysis.metrics.extremeSpreadMoa } / n),
            avgMeanRadiusIn = round2(points.sumOf { it.analysis.metrics.meanRadiusIn } / n),
            avgExtremeSpreadIn = round2(points.sumOf { it.analysis.metrics.extremeSpreadIn } / n),
            avgScorePercent = round1(points.sumOf { it.analysis.metrics.ringScorePercent } / n),
            bestGroupPoint = best,
            avgPoiXIn = round2(points.sumOf { it.analysis.metrics.poiOffsetXIn } / n),
            avgPoiYIn = round2(points.sumOf { it.analysis.metrics.poiOffsetYIn } / n),
            avgPoiXMoa = round2(points.sumOf { it.analysis.metrics.poiOffsetXMoa } / n),
            avgPoiYMoa = round2(points.sumOf { it.analysis.metrics.poiOffsetYMoa } / n)
        )
    }

    fun formatDecimal(value: Double, decimals: Int = 2): String {
        val factor = when (decimals) {
            0 -> 1.0
            1 -> 10.0
            else -> 100.0
        }
        val rounded = (value * factor).roundToInt() / factor
        val text = rounded.toString()
        if (decimals == 0) return rounded.roundToInt().toString()
        val dot = text.indexOf('.')
        return if (dot < 0) {
            "$text.${"0".repeat(decimals)}"
        } else {
            val frac = text.substring(dot + 1)
            if (frac.length >= decimals) text.substring(0, dot + 1 + decimals)
            else text + "0".repeat(decimals - frac.length)
        }
    }

    private fun round2(v: Double): Double = (v * 100.0).roundToInt() / 100.0
    private fun round1(v: Double): Double = (v * 10.0).roundToInt() / 10.0
}
