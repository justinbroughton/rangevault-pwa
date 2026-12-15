package com.rangevault.domain

import androidx.compose.ui.graphics.ImageBitmap
import com.rangevault.model.ShotMarker
import com.rangevault.model.TargetCalibration
import com.rangevault.model.TargetGeometryType
import com.rangevault.model.TargetPreset
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class TargetDetectorMode(val label: String) {
    AUTO("Auto"),
    SPLATTERBURST("Splatterburst"),
    PAPER_DARK_HOLES("Paper / Cardboard");

    fun resolveForPreset(preset: TargetPreset): TargetDetectorMode = when (this) {
        AUTO -> if (preset.isSplatterburst) SPLATTERBURST else PAPER_DARK_HOLES
        SPLATTERBURST -> SPLATTERBURST
        PAPER_DARK_HOLES -> PAPER_DARK_HOLES
    }
}

/**
 * Pure-Kotlin offline dark-hole computer-vision detector for light paper and tan cardboard targets
 * (USPSA Metric, IDPA Silhouette, 1" Sight-In Grid, NRA B-8 light areas, and custom paper targets).
 *
 * Uses a fast O(W*H) summed-area table (integral image) to estimate local background luminance so
 * uneven indoor shooting-stall shadows don't cause false positives, then filters dark achromatic
 * blobs by caliber-scaled area, elongation, and solidity.
 */
object PaperTargetCv {

    private const val MAX_WORK_DIM = 640

    fun detectDarkHolesInRoi(
        bitmap: ImageBitmap,
        preset: TargetPreset,
        calibration: TargetCalibration,
        targetDiameterIn: Double,
        caliberDiameterIn: Double = 0.355,
        sensitivity: Float = 0.5f
    ): SplatterburstCv.CvResult {
        val fullW = bitmap.width
        val fullH = bitmap.height
        if (fullW <= 8 || fullH <= 8) {
            return SplatterburstCv.CvResult(calibration, emptyList(), autoCalibrated = false, hasRaggedCluster = false)
        }

        val (minInX, maxInX, minInY, maxInY) = scanBoundsInches(preset, targetDiameterIn)
        val (leftNorm, topNorm) = TargetAnalyzer.toNormalized(minInX, maxInY, calibration, targetDiameterIn)
        val (rightNorm, bottomNorm) = TargetAnalyzer.toNormalized(maxInX, minInY, calibration, targetDiameterIn)

        val x0 = floor(min(leftNorm, rightNorm) * fullW).toInt().coerceIn(0, fullW - 1)
        val x1 = ceil(max(leftNorm, rightNorm) * fullW).toInt().coerceIn(x0 + 1, fullW)
        val y0 = floor(min(topNorm, bottomNorm) * fullH).toInt().coerceIn(0, fullH - 1)
        val y1 = ceil(max(topNorm, bottomNorm) * fullH).toInt().coerceIn(y0 + 1, fullH)

        val cropW = (x1 - x0).coerceAtLeast(1)
        val cropH = (y1 - y0).coerceAtLeast(1)
        val cropPixels = IntArray(cropW * cropH)
        bitmap.readPixels(
            buffer = cropPixels,
            startX = x0,
            startY = y0,
            width = cropW,
            height = cropH
        )

        return detectDarkHolesInRoiArgb(
            cropPixels = cropPixels,
            cropWidth = cropW,
            cropHeight = cropH,
            cropOriginX = x0,
            cropOriginY = y0,
            fullWidth = fullW,
            fullHeight = fullH,
            preset = preset,
            calibration = calibration,
            targetDiameterIn = targetDiameterIn,
            caliberDiameterIn = caliberDiameterIn,
            sensitivity = sensitivity
        )
    }

    /**
     * Pure-Kotlin ARGB ROI dark-hole detector (directly unit-testable in commonTest / desktopTest).
     */
    fun detectDarkHolesInRoiArgb(
        cropPixels: IntArray,
        cropWidth: Int,
        cropHeight: Int,
        cropOriginX: Int,
        cropOriginY: Int,
        fullWidth: Int,
        fullHeight: Int,
        preset: TargetPreset,
        calibration: TargetCalibration,
        targetDiameterIn: Double,
        caliberDiameterIn: Double = 0.355,
        sensitivity: Float = 0.5f
    ): SplatterburstCv.CvResult {
        if (cropWidth <= 4 || cropHeight <= 4 || cropPixels.size < cropWidth * cropHeight ||
            fullWidth <= 4 || fullHeight <= 4
        ) {
            return SplatterburstCv.CvResult(calibration, emptyList(), autoCalibrated = false, hasRaggedCluster = false)
        }

        // Optional integer decimation so very large crops stay snappy (< 35ms) on mobile
        val stride = max(1, ceil(max(cropWidth, cropHeight).toDouble() / MAX_WORK_DIM.toDouble()).toInt())
        val w = max(4, cropWidth / stride)
        val h = max(4, cropHeight / stride)

        val lum = IntArray(w * h)
        val sat = IntArray(w * h)
        val integral = LongArray((w + 1) * (h + 1))

        for (y in 0 until h) {
            val srcY = min(cropHeight - 1, y * stride)
            val srcRow = srcY * cropWidth
            val dstRow = y * w
            val intRow = (y + 1) * (w + 1)
            val prevIntRow = y * (w + 1)
            var rowSum = 0L

            for (x in 0 until w) {
                val srcX = min(cropWidth - 1, x * stride)
                val px = cropPixels[srcRow + srcX]
                val r = (px ushr 16) and 0xFF
                val g = (px ushr 8) and 0xFF
                val b = px and 0xFF
                val l = ((299 * r + 587 * g + 114 * b) / 1000).coerceIn(0, 255)
                val s = max(r, max(g, b)) - min(r, min(g, b))
                lum[dstRow + x] = l
                sat[dstRow + x] = s
                rowSum += l
                integral[intRow + x + 1] = integral[prevIntRow + x + 1] + rowSum
            }
        }

        val sens = sensitivity.coerceIn(0f, 1f)
        val unitsPerInX = TargetAnalyzer.normUnitsPerInchX(calibration, targetDiameterIn)
        val safeCaliber = caliberDiameterIn.coerceIn(0.17, 0.75)
        val bulletRadiusWorkPx = ((unitsPerInX * (safeCaliber / 2.0) * fullWidth) / stride.toDouble()).coerceIn(2.0, 40.0)
        val expectedHoleArea = PI * bulletRadiusWorkPx * bulletRadiusWorkPx

        // Local background neighborhood (~3x bullet diameter) for illumination-invariant contrast
        val bgHalf = (bulletRadiusWorkPx * 3.2).roundToInt().coerceIn(8, 44)
        val minContrastDrop = (58.0 - (sens - 0.5) * 38.0).coerceIn(30.0, 88.0)
        val maxHoleLum = (108.0 + (sens - 0.5) * 44.0).coerceIn(78.0, 142.0)
        val maxHoleSat = (58 + ((sens - 0.5) * 26.0).roundToInt()).coerceIn(38, 82)
        val minLocalBgLum = (82.0 - (sens - 0.5) * 16.0).coerceIn(66.0, 96.0)

        val mask = ByteArray(w * h)
        for (y in 1 until h - 1) {
            val fullY = cropOriginY + y * stride + stride * 0.5
            val normY = fullY / fullHeight.toDouble()
            val yA = max(0, y - bgHalf)
            val yB = min(h - 1, y + bgHalf)
            val rowOff = y * w

            for (x in 1 until w - 1) {
                val l = lum[rowOff + x]
                if (l > maxHoleLum) continue
                if (sat[rowOff + x] > maxHoleSat) continue

                val fullX = cropOriginX + x * stride + stride * 0.5
                val normX = fullX / fullWidth.toDouble()
                val (dxIn, dyIn) = TargetAnalyzer.toInchesFromCenter(normX, normY, calibration, targetDiameterIn)
                if (!isInsideScanShape(dxIn, dyIn, preset, targetDiameterIn)) continue

                val xA = max(0, x - bgHalf)
                val xB = min(w - 1, x + bgHalf)
                val count = ((xB - xA + 1) * (yB - yA + 1)).toDouble()
                val sum = integral[(yB + 1) * (w + 1) + (xB + 1)] -
                    integral[yA * (w + 1) + (xB + 1)] -
                    integral[(yB + 1) * (w + 1) + xA] +
                    integral[yA * (w + 1) + xA]
                val localMean = sum.toDouble() / count

                if (localMean >= minLocalBgLum && (localMean - l) >= minContrastDrop) {
                    mask[rowOff + x] = 1
                }
            }
        }

        // Light noise suppression: require at least 4 dark neighbors in 3x3 (strips 1px perforation dots & thin lines)
        val minNeighbors = if (bulletRadiusWorkPx < 3.5) 3 else 4
        val clean = ByteArray(w * h)
        for (y in 1 until h - 1) {
            val rowOff = y * w
            for (x in 1 until w - 1) {
                if (mask[rowOff + x].toInt() == 0) continue
                var count = 0
                for (ky in -1..1) {
                    val kOff = (y + ky) * w + x
                    count += mask[kOff - 1].toInt() + mask[kOff].toInt() + mask[kOff + 1].toInt()
                }
                if (count >= minNeighbors) {
                    clean[rowOff + x] = 1
                }
            }
        }

        // BFS connected components with caliber-aware area & shape filtering
        val minAreaFactor = (0.30 - (sens - 0.5) * 0.16).coerceIn(0.16, 0.45)
        val minBlobArea = max(6, (expectedHoleArea * minAreaFactor).roundToInt())
        val maxBlobArea = max(minBlobArea * 8, (expectedHoleArea * 8.5).roundToInt())

        val visited = BooleanArray(w * h)
        val queue = IntArray(w * h)

        data class HoleBlob(
            val normX: Double,
            val normY: Double,
            val area: Int,
            val darknessScore: Double,
            val isLargeCluster: Boolean
        )
        val blobs = mutableListOf<HoleBlob>()

        for (y in 1 until h - 1) {
            for (x in 1 until w - 1) {
                val start = y * w + x
                if (clean[start].toInt() == 0 || visited[start]) continue

                var head = 0
                var tail = 0
                queue[tail++] = start
                visited[start] = true

                var sumX = 0.0
                var sumY = 0.0
                var sumLum = 0.0
                var minX = x
                var maxX = x
                var minY = y
                var maxY = y

                while (head < tail) {
                    val curr = queue[head++]
                    val py = curr / w
                    val px = curr - py * w
                    sumX += px
                    sumY += py
                    sumLum += lum[curr]
                    if (px < minX) minX = px
                    if (px > maxX) maxX = px
                    if (py < minY) minY = py
                    if (py > maxY) maxY = py

                    val n1 = curr - 1
                    val n2 = curr + 1
                    val n3 = curr - w
                    val n4 = curr + w
                    if (px > 0 && clean[n1].toInt() != 0 && !visited[n1]) { visited[n1] = true; queue[tail++] = n1 }
                    if (px < w - 1 && clean[n2].toInt() != 0 && !visited[n2]) { visited[n2] = true; queue[tail++] = n2 }
                    if (py > 0 && clean[n3].toInt() != 0 && !visited[n3]) { visited[n3] = true; queue[tail++] = n3 }
                    if (py < h - 1 && clean[n4].toInt() != 0 && !visited[n4]) { visited[n4] = true; queue[tail++] = n4 }
                }

                val area = tail
                if (area < minBlobArea || area > maxBlobArea) continue

                val bw = maxX - minX + 1
                val bh = maxY - minY + 1
                val elongation = max(bw, bh).toDouble() / max(1, min(bw, bh)).toDouble()
                val fillRatio = area.toDouble() / max(1, bw * bh).toDouble()

                // Reject thin lines, text strokes, staples, and hollow shapes
                if (elongation > 2.8) continue
                if (fillRatio < 0.34) continue
                if (area < expectedHoleArea * 0.5 && elongation > 2.2) continue

                // Surround check: a real bullet hole on paper/cardboard is surrounded by light target material
                // on at least 3 of 4 cardinal sides (allows adjacent holes in a cluster while rejecting edge shadows).
                val pad = max(3, (bulletRadiusWorkPx * 0.9).roundToInt())
                val midX = (minX + maxX) / 2
                val midY = (minY + maxY) / 2
                val northLum = lum[max(0, minY - pad) * w + midX]
                val southLum = lum[min(h - 1, maxY + pad) * w + midX]
                val westLum = lum[midY * w + max(0, minX - pad)]
                val eastLum = lum[midY * w + min(w - 1, maxX + pad)]
                val surroundFloor = (minLocalBgLum + 8.0).roundToInt()
                val brightSides = listOf(northLum, southLum, westLum, eastLum).count { it >= surroundFloor }
                if (brightSides < 3) continue

                val meanLum = sumLum / area.toDouble()
                val cxWork = sumX / area.toDouble()
                val cyWork = sumY / area.toDouble()
                val fullCenterX = cropOriginX + cxWork * stride + stride * 0.5
                val fullCenterY = cropOriginY + cyWork * stride + stride * 0.5

                val isCluster = (area > expectedHoleArea * 3.8) ||
                    (area > expectedHoleArea * 2.9 && elongation > 1.35)
                blobs.add(
                    HoleBlob(
                        normX = (fullCenterX / fullWidth.toDouble()).coerceIn(0.0, 1.0),
                        normY = (fullCenterY / fullHeight.toDouble()).coerceIn(0.0, 1.0),
                        area = area,
                        darknessScore = (255.0 - meanLum) * fillRatio,
                        isLargeCluster = isCluster
                    )
                )
            }
        }

        val topBlobs = blobs.sortedByDescending { it.darknessScore }.take(40)
        return SplatterburstCv.CvResult(
            calibration = calibration,
            candidateShots = topBlobs.map { ShotMarker(x = it.normX, y = it.normY) },
            autoCalibrated = false,
            hasRaggedCluster = topBlobs.any { it.isLargeCluster }
        )
    }

    private data class InchBounds(val minX: Double, val maxX: Double, val minY: Double, val maxY: Double)

    private fun scanBoundsInches(preset: TargetPreset, targetDiameterIn: Double): InchBounds {
        return when (preset.geometry) {
            TargetGeometryType.USPSA_METRIC,
            TargetGeometryType.IDPA_SILHOUETTE -> InchBounds(-8.7, 8.7, -15.2, 13.2)
            TargetGeometryType.SIGHT_IN_GRID -> InchBounds(-5.6, 5.6, -6.6, 6.6)
            TargetGeometryType.NRA_B8 -> InchBounds(-6.6, 6.6, -6.6, 6.6)
            TargetGeometryType.CONCENTRIC_CIRCLE -> {
                val r = (targetDiameterIn.coerceIn(1.0, 48.0) / 2.0) * 0.94
                InchBounds(-r, r, -r, r)
            }
        }
    }

    private fun isInsideScanShape(
        dxIn: Double,
        dyIn: Double,
        preset: TargetPreset,
        targetDiameterIn: Double
    ): Boolean {
        return when (preset.geometry) {
            TargetGeometryType.USPSA_METRIC,
            TargetGeometryType.IDPA_SILHOUETTE -> {
                // Authentic chamfered silhouette staying ~0.4" inside cardboard edge:
                // Torso spans -15.0"..+7.1" Y (shoulder top is +7.5" above A-box center) with 3" corner chamfers;
                // Head sits above shoulders (+6.8"..+12.8" Y, ±2.6" X).
                val ax = kotlin.math.abs(dxIn)
                val inTorsoBox = ax <= 8.5 && dyIn in -14.8..7.1
                val topShoulderOk = dyIn <= 4.3 || (ax + (dyIn - 4.3)) <= 8.5
                val bottomCornerOk = dyIn >= -11.5 || (ax + (-11.5 - dyIn)) <= 8.5
                val inTorso = inTorsoBox && topShoulderOk && bottomCornerOk
                val inHead = ax <= 2.6 && dyIn in 6.8..12.8
                inTorso || inHead
            }
            TargetGeometryType.SIGHT_IN_GRID -> {
                kotlin.math.abs(dxIn) <= 5.5 && kotlin.math.abs(dyIn) <= 6.5
            }
            TargetGeometryType.NRA_B8 -> {
                hypot(dxIn, dyIn) <= 6.5
            }
            TargetGeometryType.CONCENTRIC_CIRCLE -> {
                val maxR = (targetDiameterIn.coerceIn(1.0, 48.0) / 2.0) * 0.94
                hypot(dxIn, dyIn) <= maxR
            }
        }
    }
}
