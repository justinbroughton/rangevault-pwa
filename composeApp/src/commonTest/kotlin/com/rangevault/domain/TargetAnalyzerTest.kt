package com.rangevault.domain

import com.rangevault.model.CalibrationMode
import com.rangevault.model.CaliberSpec
import com.rangevault.model.ShotMarker
import com.rangevault.model.TargetCalibration
import com.rangevault.model.TargetPreset
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TargetAnalyzerTest {

    @Test
    fun moaConversionMatchesTrueBallisticFormula() {
        // 1.0472 inches at 100 yards = 1.00 MOA
        val moa100 = TargetAnalyzer.inchesToMoa(1.04719755, 100)
        assertTrue(abs(moa100 - 1.0) < 0.001, "Expected ~1.0 MOA, got $moa100")

        // 2.618 inches at 25 yards = 10.0 MOA
        val moa25 = TargetAnalyzer.inchesToMoa(2.61799, 25)
        assertTrue(abs(moa25 - 10.0) < 0.01, "Expected ~10.0 MOA, got $moa25")
    }

    @Test
    fun portraitAspectRatioCalibrationComputesExactInchesAndMoa() {
        // Portrait 3:4 image (aspectRatio = 0.75) with 12" Splatterburst centered at (0.5, 0.5)
        // radiusNorm = 0.40 of width -> 6.0 inches horizontally is 0.40 normX; 6.0 inches vertically is 0.30 normY
        val cal = TargetCalibration(centerX = 0.5, centerY = 0.5, radiusNorm = 0.40, aspectRatio = 0.75)

        // Two shots: one at +1.5" right, one at -1.5" left (extreme spread = 3.0", mean radius = 1.5", POI centered)
        val (x1, y1) = TargetAnalyzer.toNormalized(1.5, 0.0, cal, 12.0)
        val (x2, y2) = TargetAnalyzer.toNormalized(-1.5, 0.0, cal, 12.0)
        val (x3, y3) = TargetAnalyzer.toNormalized(0.0, 1.5, cal, 12.0)
        val (x4, y4) = TargetAnalyzer.toNormalized(0.0, -1.5, cal, 12.0)

        val result = TargetAnalyzer.analyze(
            preset = TargetPreset.SPLATTERBURST_12,
            targetDiameterIn = 12.0,
            distanceYds = 25,
            calibration = cal,
            rawShots = listOf(ShotMarker(x1, y1), ShotMarker(x2, y2), ShotMarker(x3, y3), ShotMarker(x4, y4)),
            opticClickMoa = 1.0
        )

        assertEquals(4, result.metrics.shotCount)
        assertEquals(3.0, result.metrics.extremeSpreadIn)
        assertEquals(1.5, result.metrics.meanRadiusIn)
        assertEquals(3.0, result.metrics.horizontalSpreadIn)
        assertEquals(3.0, result.metrics.verticalSpreadIn)
        assertEquals(0.0, result.metrics.poiOffsetXIn)
        assertEquals(0.0, result.metrics.poiOffsetYIn)
        // All 4 shots are at radius 1.5" -> inside 9-ring (radius 2.0") -> 9 pts each = 36/40 (90%)
        assertEquals(36, result.metrics.ringScoreTotal)
        assertEquals(40, result.metrics.ringScoreMax)
        assertEquals(90.0, result.metrics.ringScorePercent)
        assertEquals(0, result.metrics.elevationClicks)
        assertEquals(0, result.metrics.windageClicks)
    }

    @Test
    fun poiShiftComputesCorrectOpticClickDirections() {
        val cal = TargetCalibration(centerX = 0.5, centerY = 0.5, radiusNorm = 0.40, aspectRatio = 0.75)
        // 3 shots clustered tightly around (+1.05" Right, +2.10" High) at 25 yds
        // At 25 yds, 1 MOA = 0.2618", so +1.05" Right ≈ +4.01 MOA Right -> dial 4 clicks LEFT (-4)
        // +2.10" High ≈ +8.02 MOA High -> dial 8 clicks DOWN (-8)
        val (sx, sy) = TargetAnalyzer.toNormalized(1.0472, 2.0944, cal, 12.0)
        val result = TargetAnalyzer.analyze(
            preset = TargetPreset.SPLATTERBURST_12,
            targetDiameterIn = 12.0,
            distanceYds = 25,
            calibration = cal,
            rawShots = listOf(ShotMarker(sx, sy), ShotMarker(sx, sy), ShotMarker(sx, sy)),
            opticClickMoa = 1.0
        )

        assertEquals(-8, result.metrics.elevationClicks)
        assertEquals(-4, result.metrics.windageClicks)
        assertTrue(TargetAnalyzer.formatOpticClicks(result.metrics).contains("8 Down"))
        assertTrue(TargetAnalyzer.formatOpticClicks(result.metrics).contains("4 Left"))
    }

    @Test
    fun splatterburst12RingScoringCoversAllRingsAndMisses() {
        assertEquals(10, TargetAnalyzer.scoreShotRing(0.5, TargetPreset.SPLATTERBURST_12, 12.0))
        assertEquals(9, TargetAnalyzer.scoreShotRing(1.5, TargetPreset.SPLATTERBURST_12, 12.0))
        assertEquals(8, TargetAnalyzer.scoreShotRing(3.5, TargetPreset.SPLATTERBURST_12, 12.0))
        assertEquals(7, TargetAnalyzer.scoreShotRing(5.5, TargetPreset.SPLATTERBURST_12, 12.0))
        assertEquals(0, TargetAnalyzer.scoreShotRing(6.5, TargetPreset.SPLATTERBURST_12, 12.0))
    }

    @Test
    fun lineBreakerGaugeScoringAndEdgeToEdgeSpreadRespectCaliber() {
        // 12" Splatterburst bullseye radius = 1.00".
        // 9mm bullet radius = 0.1775" -> shot center at 1.12" breaks the 1.00" line (1.12 - 0.1775 = 0.9425 <= 1.00) -> 10 pts
        assertEquals(10, TargetAnalyzer.scoreShotRing(1.12, TargetPreset.SPLATTERBURST_12, 12.0, CaliberSpec.CAL_9MM.diameterIn))
        // .22 LR bullet radius = 0.1115" -> shot center at 1.15" does NOT break 1.00" line (1.15 - 0.1115 = 1.0385 > 1.00) -> 9 pts
        assertEquals(9, TargetAnalyzer.scoreShotRing(1.15, TargetPreset.SPLATTERBURST_12, 12.0, CaliberSpec.CAL_22_LR.diameterIn))

        // Two .45 ACP shots (0.452" diam) 1.00" apart center-to-center on a 3" Splatterburst
        val cal = TargetCalibration(centerX = 0.5, centerY = 0.5, radiusNorm = 0.20, aspectRatio = 1.0)
        val (x1, y1) = TargetAnalyzer.toNormalized(-0.5, 0.0, cal, 3.0)
        val (x2, y2) = TargetAnalyzer.toNormalized(0.5, 0.0, cal, 3.0)
        val result = TargetAnalyzer.analyze(
            preset = TargetPreset.SPLATTERBURST_3,
            targetDiameterIn = 3.0,
            distanceYds = 10,
            calibration = cal,
            rawShots = listOf(ShotMarker(x1, y1), ShotMarker(x2, y2)),
            caliberDiameterIn = CaliberSpec.CAL_45_ACP.diameterIn
        )
        assertEquals(1.0, result.metrics.extremeSpreadIn)
        assertEquals(1.45, result.metrics.edgeToEdgeSpreadIn)
        assertEquals(CaliberSpec.CAL_45_ACP, CaliberSpec.fromCaliberString(".45 ACP"))
        assertEquals(CaliberSpec.CAL_9MM, CaliberSpec.fromCaliberString("9mm Luger"))
    }

    @Test
    fun twoPointRulerCalibrationComputesExactInchesAcrossAspectRatios() {
        // Portrait 3:4 photo (aspectRatio = 0.75) where a 6.0" horizontal ruler spans 0.30 normX (0.05 normX/in)
        val cal = TargetCalibration(
            centerX = 0.50,
            centerY = 0.50,
            aspectRatio = 0.75,
            calibrationMode = CalibrationMode.TWO_POINT_RULER,
            rulerX1 = 0.35,
            rulerY1 = 0.70,
            rulerX2 = 0.65,
            rulerY2 = 0.70,
            rulerLengthIn = 6.0
        )
        assertTrue(abs(TargetAnalyzer.normUnitsPerInchX(cal, 12.0) - 0.05) < 1e-6)

        // Two shots 2.0" apart vertically: normUnitsPerInchY = 0.05 * 0.75 = 0.0375 -> 2.0" = 0.075 normY
        val s1 = ShotMarker(0.50, 0.50 - 0.0375) // +1.0" up
        val s2 = ShotMarker(0.50, 0.50 + 0.0375) // -1.0" down
        val res = TargetAnalyzer.analyze(
            preset = TargetPreset.SIGHT_IN_GRID_1,
            targetDiameterIn = 6.0,
            distanceYds = 25,
            calibration = cal,
            rawShots = listOf(s1, s2),
            caliberDiameterIn = CaliberSpec.CAL_9MM.diameterIn
        )
        assertEquals(2.0, res.metrics.extremeSpreadIn)
        assertEquals(2.0, res.metrics.verticalSpreadIn)
        assertEquals(0.0, res.metrics.horizontalSpreadIn)
        assertEquals(0, res.metrics.ringScoreMax)
        assertEquals("Sight-In Grid", res.metrics.scoreSummaryLabel)
    }

    @Test
    fun nraB8UspsaAndIdpaRegulationGaugeScoring() {
        val cal = TargetCalibration(centerX = 0.5, centerY = 0.5, radiusNorm = 0.277, aspectRatio = 1.0)
        // NRA B-8: X (0.5"), 10 (1.5"), 9 (2.5"), 8 (3.8") -> 37-1X / 40
        val b8Shots = listOf(0.5 to 0.0, 1.5 to 0.0, 2.5 to 0.0, 3.8 to 0.0).map { (dx, dy) ->
            val (nx, ny) = TargetAnalyzer.toNormalized(dx, dy, cal, TargetPreset.B8_BULLSEYE.defaultDiameterIn)
            ShotMarker(nx, ny)
        }
        val b8 = TargetAnalyzer.analyze(TargetPreset.B8_BULLSEYE, 5.54, 25, cal, b8Shots, caliberDiameterIn = 0.355)
        assertEquals(37, b8.metrics.ringScoreTotal)
        assertEquals(40, b8.metrics.ringScoreMax)
        assertEquals(1, b8.metrics.xCount)
        assertEquals("37-1X / 40", b8.metrics.scoreSummaryLabel)

        // USPSA Metric (Minor): Torso A (0,0), line-breaking Torso A edge (3.10", 0 with 9mm r=0.1775" -> breaks 3.0"!),
        // Head A (0, +10.5"), Torso C (4.5", 0), Torso D (7.5", 0) -> 3A 1C 1D = 19/25
        val uspsaCal = TargetCalibration(
            centerX = 0.5, centerY = 0.5, aspectRatio = 1.0,
            calibrationMode = CalibrationMode.TWO_POINT_RULER,
            rulerX1 = 0.2, rulerY1 = 0.5, rulerX2 = 0.8, rulerY2 = 0.5, rulerLengthIn = 18.0
        )
        val uspsaShots = listOf(0.0 to 0.0, 3.10 to 0.0, 0.0 to 10.5, 4.5 to 0.0, 7.5 to 0.0).map { (dx, dy) ->
            val (nx, ny) = TargetAnalyzer.toNormalized(dx, dy, uspsaCal, 6.0)
            ShotMarker(nx, ny)
        }
        val uspsa = TargetAnalyzer.analyze(TargetPreset.USPSA_A_ZONE, 6.0, 15, uspsaCal, uspsaShots, caliberDiameterIn = 0.355)
        assertEquals(19, uspsa.metrics.ringScoreTotal)
        assertEquals(25, uspsa.metrics.ringScoreMax)
        assertEquals("3A 1C 1D • 19/25", uspsa.metrics.scoreSummaryLabel)

        // IDPA Silhouette: Chest -0 (0,0), Head -0 (0, +10.5"), Body -1 (5.0", 0), Outer -3 (7.5", 0) -> Down 4
        val idpaShots = listOf(0.0 to 0.0, 0.0 to 10.5, 5.0 to 0.0, 7.5 to 0.0).map { (dx, dy) ->
            val (nx, ny) = TargetAnalyzer.toNormalized(dx, dy, uspsaCal, 8.0)
            ShotMarker(nx, ny)
        }
        val idpa = TargetAnalyzer.analyze(TargetPreset.IDPA_SILHOUETTE, 8.0, 10, uspsaCal, idpaShots, caliberDiameterIn = 0.355)
        assertEquals(16, idpa.metrics.ringScoreTotal)
        assertEquals(20, idpa.metrics.ringScoreMax)
        assertTrue(idpa.metrics.scoreSummaryLabel?.startsWith("Down 4") == true, "Got ${idpa.metrics.scoreSummaryLabel}")
    }
}
