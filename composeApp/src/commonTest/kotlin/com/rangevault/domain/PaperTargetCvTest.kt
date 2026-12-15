package com.rangevault.domain

import com.rangevault.model.CalibrationMode
import com.rangevault.model.CaliberSpec
import com.rangevault.model.TargetCalibration
import com.rangevault.model.TargetPreset
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PaperTargetCvTest {

    @Test
    fun detectsDarkHolesOnWhiteSightInGridIgnoringRedLinesAndOrangeDiamond() {
        val w = 400
        val h = 480
        val argb = IntArray(w * h)

        // Warm white paper with subtle vertical lighting gradient (shadow at top -> brighter at bottom)
        for (y in 0 until h) {
            val shade = (224 + (y * 24) / h).coerceIn(210, 248)
            for (x in 0 until w) {
                argb[y * w + x] = (0xFF shl 24) or (shade shl 16) or ((shade - 3) shl 8) or (shade - 8)
            }
        }

        // 1" grid lines (40 px = 1.00") in red-orange
        val cx = 200
        val cy = 240
        val redGrid = 0xFFD74B2D.toInt()
        for (ix in -4..4) {
            val gx = cx + ix * 40
            for (y in 40 until 440) argb[y * w + gx] = redGrid
        }
        for (iy in -5..5) {
            val gy = cy + iy * 40
            for (x in 40 until 360) argb[gy * w + x] = redGrid
        }

        // Orange 1" center diamond aim point (must NOT be detected as a bullet hole)
        for (y in (cy - 20)..(cy + 20)) {
            for (x in (cx - 20)..(cx + 20)) {
                if (abs(x - cx) + abs(y - cy) <= 20) {
                    argb[y * w + x] = 0xFFEB5F23.toInt()
                }
            }
        }

        // 4 punched 9mm holes (0.355" = 14.2 px diam -> radius ~7 px)
        val holeCenters = listOf(180 to 210, 224 to 196, 250 to 228, 195 to 260)
        for ((hx, hy) in holeCenters) {
            for (y in (hy - 8)..(hy + 8)) {
                for (x in (hx - 8)..(hx + 8)) {
                    if (hypot((x - hx).toDouble(), (y - hy).toDouble()) <= 7.0) {
                        argb[y * w + x] = 0xFF1A1A1C.toInt()
                    }
                }
            }
        }

        val cal = TargetCalibration(
            centerX = cx.toDouble() / w,
            centerY = cy.toDouble() / h,
            aspectRatio = w.toDouble() / h.toDouble(),
            calibrationMode = CalibrationMode.TWO_POINT_RULER,
            rulerX1 = cx.toDouble() / w,
            rulerY1 = cy.toDouble() / h,
            rulerX2 = (cx + 40).toDouble() / w,
            rulerY2 = cy.toDouble() / h,
            rulerLengthIn = 1.0
        )

        val res = PaperTargetCv.detectDarkHolesInRoiArgb(
            cropPixels = argb,
            cropWidth = w,
            cropHeight = h,
            cropOriginX = 0,
            cropOriginY = 0,
            fullWidth = w,
            fullHeight = h,
            preset = TargetPreset.SIGHT_IN_GRID_1,
            calibration = cal,
            targetDiameterIn = 6.0,
            caliberDiameterIn = CaliberSpec.CAL_9MM.diameterIn,
            sensitivity = 0.5f
        )

        assertEquals(4, res.candidateShots.size, "Expected 4 dark holes on 1\" grid, got ${res.candidateShots.size}")
    }

    @Test
    fun detectsDarkHolesOnTanUspsaCardboardIgnoringDarkBackgroundAndPerforations() {
        val w = 450
        val h = 600
        // Dark indoor range backstop behind cardboard
        val argb = IntArray(w * h) { 0xFF282A2E.toInt() }

        // Tan USPSA cardboard silhouette centered at (225, 340), scale: 18 px = 1.00" (18" = 324 px)
        val cx = 225
        val cy = 340
        val pxPerIn = 18.0
        val tanColor = 0xFFC5A37A.toInt()

        for (y in 0 until h) {
            for (x in 0 until w) {
                val dxIn = (x - cx) / pxPerIn
                val dyIn = -(y - cy) / pxPerIn
                val inTorso = abs(dxIn) <= 9.0 && abs(dyIn) <= 12.0
                val inHead = abs(dxIn) <= 3.0 && dyIn in 7.5..13.5
                if (inTorso || inHead) {
                    argb[y * w + x] = tanColor
                }
            }
        }

        // Perforated A-zone dashed lines (1 px dark tan specks — must NOT trigger false holes)
        val perfColor = 0xFF7D6245.toInt()
        for (py in (cy - 99)..(cy + 99) step 4) {
            argb[py * w + (cx - 54)] = perfColor
            argb[py * w + (cx + 54)] = perfColor
        }

        // 5 punched 9mm dark holes (radius ~3.2 px at 18 px/in -> draw 4 px realistic tear)
        val holes = listOf(
            cx - 10 to cy - 20,
            cx + 15 to cy + 5,
            cx - 22 to cy + 28,
            cx + 54 to cy + 10, // on A-zone line
            cx + 90 to cy + 30  // in C-zone
        )
        for ((hx, hy) in holes) {
            for (y in (hy - 5)..(hy + 5)) {
                for (x in (hx - 5)..(hx + 5)) {
                    if (hypot((x - hx).toDouble(), (y - hy).toDouble()) <= 4.0) {
                        argb[y * w + x] = 0xFF1F1D1B.toInt()
                    }
                }
            }
        }

        val cal = TargetCalibration(
            centerX = cx.toDouble() / w,
            centerY = cy.toDouble() / h,
            aspectRatio = w.toDouble() / h.toDouble(),
            calibrationMode = CalibrationMode.TWO_POINT_RULER,
            rulerX1 = (cx - 54).toDouble() / w,
            rulerY1 = cy.toDouble() / h,
            rulerX2 = (cx + 54).toDouble() / w,
            rulerY2 = cy.toDouble() / h,
            rulerLengthIn = 6.0
        )

        val res = PaperTargetCv.detectDarkHolesInRoiArgb(
            cropPixels = argb,
            cropWidth = w,
            cropHeight = h,
            cropOriginX = 0,
            cropOriginY = 0,
            fullWidth = w,
            fullHeight = h,
            preset = TargetPreset.USPSA_A_ZONE,
            calibration = cal,
            targetDiameterIn = 6.0,
            caliberDiameterIn = CaliberSpec.CAL_9MM.diameterIn,
            sensitivity = 0.5f
        )

        assertEquals(5, res.candidateShots.size, "Expected 5 dark holes on USPSA cardboard, got ${res.candidateShots.size}")
        assertTrue(TargetDetectorMode.AUTO.resolveForPreset(TargetPreset.USPSA_A_ZONE) == TargetDetectorMode.PAPER_DARK_HOLES)
        assertTrue(TargetDetectorMode.AUTO.resolveForPreset(TargetPreset.SPLATTERBURST_3) == TargetDetectorMode.SPLATTERBURST)
    }
}
