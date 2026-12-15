package com.rangevault.domain

import com.rangevault.model.CalibrationMode
import com.rangevault.model.CaliberSpec
import com.rangevault.model.TargetCalibration
import com.rangevault.model.TargetPreset
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Real-image JVM verification against the sample non-circular test targets in C:\temp (skipped if absent on CI).
 */
class PaperTargetCvRealImageTest {

    @Test
    fun detectsAllFiveHolesOnRealSample1InGridImage() {
        val file = File("C:\\temp\\sample-1in-grid-target.png")
        if (!file.exists()) return
        val img = ImageIO.read(file)
        val w = img.width
        val h = img.height
        val pixels = IntArray(w * h)
        img.getRGB(0, 0, w, h, pixels, 0, w)

        val cal = TargetCalibration(
            centerX = 600.0 / w,
            centerY = 800.0 / h,
            aspectRatio = w.toDouble() / h.toDouble(),
            calibrationMode = CalibrationMode.TWO_POINT_RULER,
            rulerX1 = 600.0 / w,
            rulerY1 = 800.0 / h,
            rulerX2 = 700.0 / w,
            rulerY2 = 800.0 / h,
            rulerLengthIn = 1.0
        )

        val res = PaperTargetCv.detectDarkHolesInRoiArgb(
            cropPixels = pixels,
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
        assertEquals(5, res.candidateShots.size, "Expected all 5 holes on C:\\temp\\sample-1in-grid-target.png, got ${res.candidateShots}")
    }

    @Test
    fun detectsAllSixHolesOnRealSampleUspsaCardboardPhoto() {
        val file = File("C:\\temp\\sample-uspsa-target.jpg")
        if (!file.exists()) return
        val img = ImageIO.read(file)
        val w = img.width
        val h = img.height
        val pixels = IntArray(w * h)
        img.getRGB(0, 0, w, h, pixels, 0, w)

        // Approximate user-aligned 6" USPSA A-box ruler on sample-uspsa-target.jpg
        val cal = TargetCalibration(
            centerX = 0.495,
            centerY = 0.505,
            aspectRatio = w.toDouble() / h.toDouble(),
            calibrationMode = CalibrationMode.TWO_POINT_RULER,
            rulerX1 = 0.370,
            rulerY1 = 0.505,
            rulerX2 = 0.618,
            rulerY2 = 0.505,
            rulerLengthIn = 6.0
        )

        val res = PaperTargetCv.detectDarkHolesInRoiArgb(
            cropPixels = pixels,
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
        assertEquals(6, res.candidateShots.size, "Expected all 6 holes on C:\\temp\\sample-uspsa-target.jpg, got ${res.candidateShots}")
    }
}
