package com.rangevault.domain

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
}
