package com.rangevault.domain

import com.rangevault.model.CalibrationMode
import com.rangevault.model.Firearm
import com.rangevault.model.FirearmType
import com.rangevault.model.Session
import com.rangevault.model.SessionPhoto
import com.rangevault.model.ShotMarker
import com.rangevault.model.TargetAnalysis
import com.rangevault.model.TargetCalibration
import com.rangevault.model.TargetGeometryType
import com.rangevault.model.TargetMetrics
import com.rangevault.model.TargetPreset
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

const val PREF_SHOOTER_HANDEDNESS = "shooter_handedness"

enum class ShooterHandedness(val storageKey: String) {
    RIGHT("right"),
    LEFT("left");

    companion object {
        fun fromStorageKey(raw: String?): ShooterHandedness = when (raw?.trim()?.lowercase()) {
            "left", "lh", "l" -> LEFT
            else -> RIGHT
        }
    }
}

data class PoiCoachingHint(
    val title: String,
    val detail: String,
    val isOnCenter: Boolean
)

data class AnalyzedTargetPoint(
    val sessionId: String,
    val sessionDate: String,
    val location: String?,
    val firearmId: String?,
    val firearmName: String,
    val firearmType: FirearmType = FirearmType.PISTOL,
    val photo: SessionPhoto,
    val analysis: TargetAnalysis
)

data class FirearmAccuracyBreakdown(
    val firearmId: String?,
    val firearmName: String,
    val firearmType: FirearmType,
    val summary: AccuracySummary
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

    data class ShotScoreResult(
        val points: Int,
        val maxPoints: Int,
        val zoneLabel: String?,
        val isX: Boolean = false,
        val pointsDown: Int = 0
    )

    /**
     * Unified scale factor: normalized horizontal image units (0..1) per physical inch.
     * Supports both Circle Ring calibration and 2-Point Reference Ruler calibration seamlessly.
     */
    fun normUnitsPerInchX(
        calibration: TargetCalibration,
        targetDiameterIn: Double
    ): Double {
        val safeAspect = calibration.aspectRatio.coerceIn(0.2, 5.0)
        if (calibration.calibrationMode == CalibrationMode.TWO_POINT_RULER) {
            val x1 = calibration.rulerX1
            val y1 = calibration.rulerY1
            val x2 = calibration.rulerX2
            val y2 = calibration.rulerY2
            if (x1 != null && y1 != null && x2 != null && y2 != null) {
                val dxNorm = x2 - x1
                val dyNormInX = (y2 - y1) / safeAspect
                val spanNormX = hypot(dxNorm, dyNormInX)
                if (spanNormX >= 0.005) {
                    val safeLen = calibration.rulerLengthIn.coerceIn(0.25, 48.0)
                    return spanNormX / safeLen
                }
            }
        }
        val safeRadiusX = calibration.radiusNorm.coerceAtLeast(0.01)
        val halfDiameter = targetDiameterIn.coerceAtLeast(0.5) / 2.0
        return safeRadiusX / halfDiameter
    }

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
        val unitsPerInX = normUnitsPerInchX(calibration, targetDiameterIn).coerceAtLeast(1e-5)
        val safeAspect = calibration.aspectRatio.coerceIn(0.2, 5.0)
        val unitsPerInY = unitsPerInX * safeAspect

        val dxIn = (normX - calibration.centerX) / unitsPerInX
        val dyIn = -((normY - calibration.centerY) / unitsPerInY)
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
        val unitsPerInX = normUnitsPerInchX(calibration, targetDiameterIn).coerceAtLeast(1e-5)
        val safeAspect = calibration.aspectRatio.coerceIn(0.2, 5.0)
        val unitsPerInY = unitsPerInX * safeAspect

        val normX = calibration.centerX + dxIn * unitsPerInX
        val normY = calibration.centerY - dyIn * unitsPerInY
        return normX to normY
    }

    fun inchesToMoa(inches: Double, distanceYds: Int): Double {
        val yds = distanceYds.coerceAtLeast(1).toDouble()
        return inches / (yds * INCHES_PER_MOA_PER_YARD)
    }

    /**
     * Exact signed-distance check for an axis-aligned scoring rectangle with line-breaker (gauge) credit.
     */
    fun isInsideRectWithGauge(
        dxIn: Double,
        dyIn: Double,
        rectCenterX: Double,
        rectCenterY: Double,
        halfWidthIn: Double,
        halfHeightIn: Double,
        bulletRadiusIn: Double
    ): Boolean {
        val ox = (abs(dxIn - rectCenterX) - halfWidthIn).coerceAtLeast(0.0)
        val oy = (abs(dyIn - rectCenterY) - halfHeightIn).coerceAtLeast(0.0)
        return hypot(ox, oy) <= bulletRadiusIn
    }

    /**
     * Scores a single shot against standard concentric target rings scaled to targetDiameterIn.
     * Applies standard line-breaker (gauge) scoring: if the outer edge of the bullet hole
     * (radiusFromCenterIn - caliberDiameterIn / 2) touches a higher ring, it earns the higher score.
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
     * Regulation preset-aware line-breaker (gauge) scoring for Splatterburst, NRA B-8, USPSA Metric,
     * IDPA Silhouette, and 1" Sight-In Grid targets.
     */
    fun scoreShot(
        dxIn: Double,
        dyIn: Double,
        preset: TargetPreset,
        targetDiameterIn: Double,
        caliberDiameterIn: Double = 0.355
    ): ShotScoreResult {
        val bulletR = caliberDiameterIn.coerceIn(0.0, 1.0) / 2.0
        val dist = hypot(dxIn, dyIn)
        val effR = (dist - bulletR).coerceAtLeast(0.0)

        return when (preset.geometry) {
            TargetGeometryType.NRA_B8 -> {
                // Official NRA B-8 25-yd timed/rapid fire radii (inches)
                when {
                    effR <= 0.8475 -> ShotScoreResult(10, 10, "X", isX = true)
                    effR <= 1.68 -> ShotScoreResult(10, 10, "10")
                    effR <= 2.77 -> ShotScoreResult(9, 10, "9")
                    effR <= 4.00 -> ShotScoreResult(8, 10, "8")
                    effR <= 5.50 -> ShotScoreResult(7, 10, "7")
                    effR <= 7.00 -> ShotScoreResult(6, 10, "6")
                    else -> ShotScoreResult(0, 10, "M")
                }
            }
            TargetGeometryType.USPSA_METRIC -> {
                // Official USPSA Metric silhouette (POA centered in 6"x11" torso A-zone; shoulder at +7.5" Y, head at +10.5" Y)
                val inTorsoA = isInsideRectWithGauge(dxIn, dyIn, 0.0, 0.0, 3.0, 5.5, bulletR)
                val inHeadA = isInsideRectWithGauge(dxIn, dyIn, 0.0, 10.5, 2.0, 1.0, bulletR)
                if (inTorsoA || inHeadA) return ShotScoreResult(5, 5, "A")

                val inTorsoC = isInsideRectWithGauge(dxIn, dyIn, 0.0, -1.0, 6.0, 8.5, bulletR)
                val inHeadC = isInsideRectWithGauge(dxIn, dyIn, 0.0, 10.5, 3.0, 3.0, bulletR)
                if (inTorsoC || inHeadC) return ShotScoreResult(3, 5, "C")

                val inTorsoD = isInsideRectWithGauge(dxIn, dyIn, 0.0, -4.0, 9.0, 11.5, bulletR)
                if (inTorsoD) return ShotScoreResult(1, 5, "D")

                ShotScoreResult(0, 5, "M")
            }
            TargetGeometryType.IDPA_SILHOUETTE -> {
                // Official IDPA silhouette (8" chest -0 circle centered at POA, shoulder at +7.5" Y, 6"x6" head -0 at +10.5" Y)
                val inChestZero = effR <= 4.0
                val inHeadZero = isInsideRectWithGauge(dxIn, dyIn, 0.0, 10.5, 3.0, 3.0, bulletR)
                if (inChestZero || inHeadZero) return ShotScoreResult(5, 5, "-0", pointsDown = 0)

                val inBodyMinus1 = isInsideRectWithGauge(dxIn, dyIn, 0.0, -1.0, 6.0, 8.5, bulletR)
                if (inBodyMinus1) return ShotScoreResult(4, 5, "-1", pointsDown = 1)

                val inOuterMinus3 = isInsideRectWithGauge(dxIn, dyIn, 0.0, -4.0, 9.0, 11.5, bulletR)
                if (inOuterMinus3) return ShotScoreResult(2, 5, "-3", pointsDown = 3)

                ShotScoreResult(0, 5, "M", pointsDown = 5)
            }
            TargetGeometryType.SIGHT_IN_GRID -> {
                ShotScoreResult(0, 0, null)
            }
            TargetGeometryType.CONCENTRIC_CIRCLE -> {
                val pts = scoreShotRing(dist, preset, targetDiameterIn, caliberDiameterIn)
                ShotScoreResult(pts, 10, if (pts > 0) "$pts" else "M")
            }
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
                    opticClickMoa = safeClickMoa,
                    scoreSummaryLabel = if (preset.geometry == TargetGeometryType.SIGHT_IN_GRID) "Sight-In Grid" else null
                )
            )
        }

        val inchPoints = rawShots.map { shot ->
            toInchesFromCenter(shot.x, shot.y, calibration, safeDiameter)
        }

        val scoreResults = inchPoints.map { (dx, dy) ->
            scoreShot(dx, dy, preset, safeDiameter, safeCaliber)
        }

        val scoredShots = rawShots.mapIndexed { idx, shot ->
            val sr = scoreResults[idx]
            shot.copy(ringScore = sr.points, zoneLabel = sr.zoneLabel)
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

        val elevationClicks = (-poiYMoa / safeClickMoa).roundToInt()
        val windageClicks = (-poiXMoa / safeClickMoa).roundToInt()

        val scoreTotal = scoreResults.sumOf { it.points }
        val scoreMax = scoreResults.sumOf { it.maxPoints }
        val scorePct = if (scoreMax > 0) (scoreTotal * 100.0) / scoreMax else 0.0
        val xCount = scoreResults.count { it.isX }

        val scoreSummaryLabel = when (preset.geometry) {
            TargetGeometryType.NRA_B8 -> "${scoreTotal}-${xCount}X / $scoreMax"
            TargetGeometryType.USPSA_METRIC -> {
                val aCount = scoreResults.count { it.zoneLabel == "A" }
                val cCount = scoreResults.count { it.zoneLabel == "C" }
                val dCount = scoreResults.count { it.zoneLabel == "D" }
                val mCount = scoreResults.count { it.zoneLabel == "M" }
                val parts = buildList {
                    if (aCount > 0) add("${aCount}A")
                    if (cCount > 0) add("${cCount}C")
                    if (dCount > 0) add("${dCount}D")
                    if (mCount > 0) add("${mCount}M")
                }.joinToString(" ")
                "$parts • $scoreTotal/$scoreMax"
            }
            TargetGeometryType.IDPA_SILHOUETTE -> {
                val totalDown = scoreResults.sumOf { it.pointsDown }
                val z0 = scoreResults.count { it.zoneLabel == "-0" }
                val z1 = scoreResults.count { it.zoneLabel == "-1" }
                val z3 = scoreResults.count { it.zoneLabel == "-3" }
                val zm = scoreResults.count { it.zoneLabel == "M" }
                val detail = buildList {
                    if (z0 > 0) add("${z0}×-0")
                    if (z1 > 0) add("${z1}×-1")
                    if (z3 > 0) add("${z3}×-3")
                    if (zm > 0) add("${zm}M")
                }.joinToString(", ")
                if (totalDown == 0) "Clean · 0 Down ($detail)" else "Down $totalDown ($detail)"
            }
            TargetGeometryType.SIGHT_IN_GRID -> "Sight-In Grid"
            TargetGeometryType.CONCENTRIC_CIRCLE -> "$scoreTotal / $scoreMax pts"
        }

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
            xCount = xCount,
            scoreSummaryLabel = scoreSummaryLabel,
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

    fun formatPoiSummary(metrics: TargetMetrics, isSpanish: Boolean = false): String {
        val vDir = when {
            metrics.poiOffsetYIn > 0.05 -> "${formatDecimal(metrics.poiOffsetYIn)}\" ${if (isSpanish) "Alto" else "High"}"
            metrics.poiOffsetYIn < -0.05 -> "${formatDecimal(abs(metrics.poiOffsetYIn))}\" ${if (isSpanish) "Bajo" else "Low"}"
            else -> if (isSpanish) "Centrado V" else "Centered V"
        }
        val hDir = when {
            metrics.poiOffsetXIn > 0.05 -> "${formatDecimal(metrics.poiOffsetXIn)}\" ${if (isSpanish) "Der." else "Right"}"
            metrics.poiOffsetXIn < -0.05 -> "${formatDecimal(abs(metrics.poiOffsetXIn))}\" ${if (isSpanish) "Izq." else "Left"}"
            else -> if (isSpanish) "Centrado H" else "Centered H"
        }
        return "$vDir, $hDir"
    }

    /**
     * Handedness-aware pistol/handgun POI diagnostic coaching.
     * Mirrors horizontal diagnostic cues automatically between Right-Handed and Left-Handed shooters.
     */
    fun diagnosePoiCoaching(
        metrics: TargetMetrics,
        handedness: ShooterHandedness,
        isSpanish: Boolean = false
    ): PoiCoachingHint {
        val x = metrics.poiOffsetXIn
        val y = metrics.poiOffsetYIn
        val distIn = hypot(x, y)
        val distMoa = hypot(metrics.poiOffsetXMoa, metrics.poiOffsetYMoa)

        if (distIn < 0.35 && distMoa < 2.0) {
            return PoiCoachingHint(
                title = if (isSpanish) "Centrado — Sin desvío sistemático" else "Centered — On-Call POI",
                detail = if (isSpanish) {
                    "Tu punto de impacto promedio está prácticamente centrado. Mantén la misma presión de empuñe y jalón recto del gatillo."
                } else {
                    "Your average point of impact is right on point of aim. Keep your current grip pressure and straight-back trigger press."
                },
                isOnCenter = true
            )
        }

        // Normalize horizontal axis so +supportAxis means pulling toward support/weak hand:
        // Right-handed: Left (-X) is support side. Left-handed: Right (+X) is support side.
        val supportSide = if (handedness == ShooterHandedness.RIGHT) -x else x
        val absH = abs(supportSide)
        val absV = abs(y)
        val handTag = if (handedness == ShooterHandedness.LEFT) {
            if (isSpanish) "zurdo" else "left-handed"
        } else {
            if (isSpanish) "diestro" else "right-handed"
        }

        val hasV = absV >= 0.30 && absV >= absH * 0.45
        val hasH = absH >= 0.30 && absH >= absV * 0.45

        return when {
            // Low + Support-side (RH Low-Left / LH Low-Right)
            hasV && y < 0 && hasH && supportSide > 0 -> PoiCoachingHint(
                title = if (isSpanish) "Anticipación de retroceso / tirón ($handTag)" else "Recoil Anticipation / Trigger Jerk ($handTag)",
                detail = if (isSpanish) {
                    val dir = if (handedness == ShooterHandedness.LEFT) "abajo-derecha" else "abajo-izquierda"
                    "Patrón clásico $dir en tirador $handTag: jalar el gatillo bruscamente o anticipar el disparo. Practica tiro en seco enfocándote en mantener la mira quieta al momento del clic."
                } else {
                    val dir = if (handedness == ShooterHandedness.LEFT) "low-right" else "low-left"
                    "Classic $dir pattern for a $handTag shooter: jerking the trigger or anticipating recoil. Run dry-fire wall drills pressing straight back with zero front-sight dip."
                },
                isOnCenter = false
            )
            // Low + Strong-side (RH Low-Right / LH Low-Left)
            hasV && y < 0 && hasH && supportSide < 0 -> PoiCoachingHint(
                title = if (isSpanish) "Apretar dedos inferiores / golpear gatillo" else "Tightening Lower Fingers / Slapping Trigger",
                detail = if (isSpanish) {
                    "Apretar el meñique o golpear el gatillo jala los tiros hacia abajo del lado fuerte. Aísla el dedo índice y mantén constante la presión de la mano de apoyo."
                } else {
                    "Squeezing your lower firing-hand fingers or slapping the trigger pulls impacts low toward your strong side. Isolate your trigger finger and keep support-hand clamp steady."
                },
                isOnCenter = false
            )
            // High + Support-side (RH High-Left / LH High-Right)
            hasV && y > 0 && hasH && supportSide > 0 -> PoiCoachingHint(
                title = if (isSpanish) "Empujar con el talón de la mano" else "Heeling / Pushing Grip Upward",
                detail = if (isSpanish) {
                    "Empujar con la palma hacia adelante y arriba al anticipar el disparo desvía los impactos hacia arriba y hacia tu mano de apoyo. Bloquea las muñecas en posición neutra."
                } else {
                    "Pushing the heel of your palm upward against anticipated recoil shifts shots high toward your support side. Keep a neutral wrist lock and consistent support-hand pressure."
                },
                isOnCenter = false
            )
            // High + Strong-side (RH High-Right / LH High-Left)
            hasV && y > 0 && hasH && supportSide < 0 -> PoiCoachingHint(
                title = if (isSpanish) "Quebrar muñeca hacia arriba / pulgar" else "Breaking Wrist Up / Strong-Side Push",
                detail = if (isSpanish) {
                    "Elevar la boca del cañón o presionar con el pulgar fuerte desplaza el impacto alto hacia el lado fuerte. Verifica alineación de miras y bloqueo de muñecas."
                } else {
                    "Lifting the muzzle as the shot breaks or pushing with your strong-hand thumb drives shots high toward your strong side. Lock your wrists and confirm your sight hold."
                },
                isOnCenter = false
            )
            // Pure Low
            hasV && y < 0 -> PoiCoachingHint(
                title = if (isSpanish) "Empujar hacia abajo / anticipar el retroceso" else "Pushing Muzzle Down / Anticipating Recoil",
                detail = if (isSpanish) {
                    "Bajar ligeramente la muñeca justo antes del disparo (o altura de miras baja). Comprueba tu seguimiento de mira en tiro en seco."
                } else {
                    "Breaking the wrist downward right before ignition (or low elevation hold). Watch your front sight/dot through the break during dry-fire reps."
                },
                isOnCenter = false
            )
            // Pure High
            hasV && y > 0 -> PoiCoachingHint(
                title = if (isSpanish) "Muñeca hacia arriba / punto de mira alto" else "Breaking Wrist Up / High Hold",
                detail = if (isSpanish) {
                    "Anticipar levantando la mano, o bien tus miras impactan alto a esta distancia. Confirma primero en tiro en seco."
                } else {
                    "Heeling upward before the break, or your sight hold/elevation prints slightly high at this distance. Verify with calm dry-fire reps."
                },
                isOnCenter = false
            )
            // Pure Support-side (RH Left / LH Right)
            supportSide > 0 -> PoiCoachingHint(
                title = if (isSpanish) "Poco dedo en el gatillo ($handTag)" else "Too Little Trigger Finger ($handTag)",
                detail = if (isSpanish) {
                    "Colocar solo la punta del dedo empuja el arma hacia tu mano de apoyo. Usa el centro de la yema del índice y jala recto hacia atrás."
                } else {
                    "Too little finger on the trigger face pushes shots toward your support side. Center the pad of your index fingertip and press straight to the rear."
                },
                isOnCenter = false
            )
            // Pure Strong-side (RH Right / LH Left)
            else -> PoiCoachingHint(
                title = if (isSpanish) "Demasiado dedo en el gatillo / pulgar ($handTag)" else "Too Much Trigger Finger / Thumbing ($handTag)",
                detail = if (isSpanish) {
                    "Meter demasiado el dedo índice o presionar con el pulgar empuja los tiros hacia tu lado fuerte. Centra la yema del dedo en el gatillo."
                } else {
                    "Hooking too much finger into the trigger guard or pushing with your thumb drives shots toward your strong side. Center the pad of your finger on the trigger."
                },
                isOnCenter = false
            )
        }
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
        val firearmTypes = firearms.associate { it.id to it.firearmType }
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
                val fType = fId?.let { firearmTypes[it] } ?: FirearmType.PISTOL

                points.add(
                    AnalyzedTargetPoint(
                        sessionId = session.id,
                        sessionDate = session.sessionDate,
                        location = session.location,
                        firearmId = fId,
                        firearmName = fName,
                        firearmType = fType,
                        photo = photo,
                        analysis = analysis
                    )
                )
            }
        }
        return points.sortedBy { it.sessionDate }
    }

    fun summarizeByFirearm(points: List<AnalyzedTargetPoint>): List<FirearmAccuracyBreakdown> {
        if (points.isEmpty()) return emptyList()
        return points
            .groupBy { it.firearmId ?: it.firearmName }
            .values
            .map { group ->
                val sample = group.first()
                FirearmAccuracyBreakdown(
                    firearmId = sample.firearmId,
                    firearmName = sample.firearmName,
                    firearmType = sample.firearmType,
                    summary = summarizePoints(group)
                )
            }
            .sortedWith(
                compareByDescending<FirearmAccuracyBreakdown> { it.summary.targetCount }
                    .thenBy { it.summary.avgMeanRadiusMoa }
            )
    }

    fun summarizePoints(points: List<AnalyzedTargetPoint>): AccuracySummary {
        if (points.isEmpty()) return AccuracySummary()
        val n = points.size
        val best = points.filter { it.analysis.metrics.shotCount >= 2 }
            .minByOrNull { it.analysis.metrics.meanRadiusMoa }
            ?: points.minByOrNull { it.analysis.metrics.meanRadiusMoa }

        val scoredPoints = points.filter { it.analysis.metrics.ringScoreMax > 0 }
        val avgScorePct = if (scoredPoints.isNotEmpty()) {
            round1(scoredPoints.sumOf { it.analysis.metrics.ringScorePercent } / scoredPoints.size)
        } else 0.0

        return AccuracySummary(
            targetCount = n,
            totalShots = points.sumOf { it.analysis.metrics.shotCount },
            avgMeanRadiusMoa = round2(points.sumOf { it.analysis.metrics.meanRadiusMoa } / n),
            avgExtremeSpreadMoa = round2(points.sumOf { it.analysis.metrics.extremeSpreadMoa } / n),
            avgMeanRadiusIn = round2(points.sumOf { it.analysis.metrics.meanRadiusIn } / n),
            avgExtremeSpreadIn = round2(points.sumOf { it.analysis.metrics.extremeSpreadIn } / n),
            avgScorePercent = avgScorePct,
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
