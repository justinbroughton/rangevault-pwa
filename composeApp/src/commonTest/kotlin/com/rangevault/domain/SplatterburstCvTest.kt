package com.rangevault.domain

import com.rangevault.model.CaliberSpec
import com.rangevault.model.TargetCalibration
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SplatterburstCvTest {

    @Test
    fun detectsDarkDiscRedBullseyeAndChartreuseShotInRgbaBuffer() {
        val w = 200
        val h = 200
        val rgba = ByteArray(w * h * 4)

        fun setPixel(x: Int, y: Int, r: Int, g: Int, b: Int) {
            val idx = (y * w + x) * 4
            rgba[idx] = r.toByte()
            rgba[idx + 1] = g.toByte()
            rgba[idx + 2] = b.toByte()
            rgba[idx + 3] = 255.toByte()
        }

        // Light gray cardboard background
        for (y in 0 until h) {
            for (x in 0 until w) {
                setPixel(x, y, 210, 205, 195)
            }
        }

        // Dark 12" circular target disc centered at (100, 100), radius 70
        for (y in 0 until h) {
            for (x in 0 until w) {
                val dist = hypot((x - 100).toDouble(), (y - 100).toDouble())
                if (dist <= 70.0) {
                    setPixel(x, y, 24, 24, 26)
                }
                // Red center bullseye
                if (dist <= 10.0) {
                    setPixel(x, y, 210, 42, 42)
                }
            }
        }

        // Single chartreuse splatter shot at (120, 88), radius 5
        for (y in 0 until h) {
            for (x in 0 until w) {
                val dist = hypot((x - 120).toDouble(), (y - 88).toDouble())
                if (dist <= 5.0) {
                    setPixel(x, y, 210, 235, 55)
                }
            }
        }

        val res = SplatterburstCv.analyzeRgbaBytes(rgba, w, h, w, h)
        assertTrue(res.autoCalibrated, "Expected target disc to auto-calibrate")
        assertTrue(abs(res.calibration.centerX - 0.5) < 0.03, "Center X should be ~0.5, got ${res.calibration.centerX}")
        assertTrue(abs(res.calibration.centerY - 0.5) < 0.03, "Center Y should be ~0.5, got ${res.calibration.centerY}")
        assertEquals(1, res.candidateShots.size, "Expected exactly 1 chartreuse splatter shot")
        val shot = res.candidateShots.first()
        assertTrue(abs(shot.x - 0.60) < 0.03, "Shot X should be ~0.60, got ${shot.x}")
        assertTrue(abs(shot.y - 0.44) < 0.03, "Shot Y should be ~0.44, got ${shot.y}")
    }

    @Test
    fun roiRedetectFindsShotsOnlyInsideAlignedSmall3InchBullseyeOnMultiTargetSheet() {
        val fullW = 400
        val fullH = 400
        val argb = IntArray(fullW * fullH) { 0xFFD8D4CC.toInt() }

        fun drawDisc(cx: Int, cy: Int, r: Int, color: Int) {
            for (y in (cy - r).coerceAtLeast(0)..(cy + r).coerceAtMost(fullH - 1)) {
                for (x in (cx - r).coerceAtLeast(0)..(cx + r).coerceAtMost(fullW - 1)) {
                    if (hypot((x - cx).toDouble(), (y - cy).toDouble()) <= r) {
                        argb[y * fullW + x] = color
                    }
                }
            }
        }

        // Top-left 3" bullseye at (100, 100), radius 48 px -> 2 chartreuse hits inside
        drawDisc(100, 100, 48, 0xFF18181A.toInt())
        drawDisc(100, 100, 8, 0xFFD22A2A.toInt())
        drawDisc(88, 92, 6, 0xFFD2EB37.toInt())
        drawDisc(114, 110, 6, 0xFFD2EB37.toInt())

        // Bottom-right 3" bullseye at (300, 300), radius 48 px -> 1 hit that MUST be ignored
        drawDisc(300, 300, 48, 0xFF18181A.toInt())
        drawDisc(295, 305, 7, 0xFFD2EB37.toInt())

        val cal = TargetCalibration(
            centerX = 100.0 / fullW,
            centerY = 100.0 / fullH,
            radiusNorm = 48.0 / fullW,
            aspectRatio = 1.0
        )

        val x0 = 50
        val y0 = 50
        val cropW = 100
        val cropH = 100
        val crop = IntArray(cropW * cropH)
        for (cy in 0 until cropH) {
            for (cx in 0 until cropW) {
                crop[cy * cropW + cx] = argb[(y0 + cy) * fullW + (x0 + cx)]
            }
        }

        val res = SplatterburstCv.detectSplatterInRoiArgb(
            cropPixels = crop,
            cropWidth = cropW,
            cropHeight = cropH,
            cropOriginX = x0,
            cropOriginY = y0,
            fullWidth = fullW,
            fullHeight = fullH,
            calibration = cal,
            targetDiameterIn = 3.0,
            caliberDiameterIn = CaliberSpec.CAL_9MM.diameterIn,
            sensitivity = 0.5f
        )

        assertEquals(2, res.candidateShots.size, "Expected exactly 2 shots inside top-left 3\" bullseye")
        assertTrue(res.candidateShots.all { it.x < 0.45 && it.y < 0.45 }, "Shots should map back to top-left normalized quadrant")
    }
}
