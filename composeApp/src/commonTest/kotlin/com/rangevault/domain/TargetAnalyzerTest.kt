package com.rangevault.domain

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
}
