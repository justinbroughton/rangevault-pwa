package com.rangevault.domain

import androidx.compose.ui.graphics.ImageBitmap
import com.rangevault.model.ShotMarker
import com.rangevault.model.TargetCalibration
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Pure-Kotlin offline computer-vision analyzer for 12" Splatterburst & bullseye targets.
 * Shared across Android (ARGB IntArray) and iOS (RGBA ByteArray) so both mobile apps produce
 * identical calibration, candidate shot markers, and ragged-cluster warnings.
 */
object SplatterburstCv {

    const val CV_MAX_DIM: Int = 480

    data class CvResult(
        val calibration: TargetCalibration,
        val candidateShots: List<ShotMarker>,
        val autoCalibrated: Boolean,
        val hasRaggedCluster: Boolean
    )

    /**
     * Analyzes an image represented as packed 32-bit ARGB pixels (`0xAARRGGBB`, length >= width * height).
     */
    fun analyzeArgbPixels(
        pixels: IntArray,
        width: Int,
        height: Int,
        naturalWidth: Int = width,
        naturalHeight: Int = height
    ): CvResult {
        if (width <= 2 || height <= 2 || pixels.size < width * height) {
            return fallbackResult(naturalWidth, naturalHeight)
        }
        val rgba = ByteArray(width * height * 4)
        var out = 0
        for (i in 0 until width * height) {
            val px = pixels[i]
            rgba[out++] = ((px ushr 16) and 0xFF).toByte()
            rgba[out++] = ((px ushr 8) and 0xFF).toByte()
            rgba[out++] = (px and 0xFF).toByte()
            rgba[out++] = ((px ushr 24) and 0xFF).toByte()
        }
        return analyzeRgbaBytes(rgba, width, height, naturalWidth, naturalHeight)
    }

    /**
     * Analyzes an image represented as tightly packed 8-bit RGBA bytes (`[R, G, B, A, ...]`,
     * length >= width * height * 4).
     */
    fun analyzeRgbaBytes(
        rgba: ByteArray,
        width: Int,
        height: Int,
        naturalWidth: Int = width,
        naturalHeight: Int = height
    ): CvResult {
        if (width <= 2 || height <= 2 || rgba.size < width * height * 4) {
            return fallbackResult(naturalWidth, naturalHeight)
        }

        val safeNatW = max(1, naturalWidth)
        val safeNatH = max(1, naturalHeight)
        val aspectRatio = safeNatW.toDouble() / safeNatH.toDouble()

        val w = width
        val h = height

        // 1. Detect dark circular target disc via X/Y density projections
        val rowDark = IntArray(h)
        val colDark = IntArray(w)
        for (y in 0 until h) {
            var rowSum = 0
            val rowOff = y * w
            for (x in 0 until w) {
                val base = (rowOff + x) * 4
                val r = rgba[base].toInt() and 0xFF
                val g = rgba[base + 1].toInt() and 0xFF
                val b = rgba[base + 2].toInt() and 0xFF
                val lum = 0.299 * r + 0.587 * g + 0.114 * b
                val sat = max(r, max(g, b)) - min(r, min(g, b))
                if (lum < 88.0 && sat < 65) {
                    rowSum++
                    colDark[x]++
                }
            }
            rowDark[y] = rowSum
        }

        val maxRowDark = rowDark.maxOrNull() ?: 0
        val maxColDark = colDark.maxOrNull() ?: 0

        var cx = w * 0.5
        var cy = h * 0.5
        var radiusPx = min(w, h) * 0.38
        var autoCalibrated = false

        if (maxRowDark > w * 0.25 && maxColDark > h * 0.20) {
            val rowThresh = max(12, (maxRowDark * 0.16).roundToInt())
            val colThresh = max(12, (maxColDark * 0.16).roundToInt())

            val (yMin, yMax) = longestSpan(rowDark, rowThresh)
            val (xMin, xMax) = longestSpan(colDark, colThresh)

            if (yMax > yMin + 30 && xMax > xMin + 30) {
                cx = (xMin + xMax) / 2.0
                cy = (yMin + yMax) / 2.0
                radiusPx = (((xMax - xMin) + (yMax - yMin)) / 4.0) * 1.018
                autoCalibrated = true
            }
        }

        // 2. Refine center (POA) using the red center bullseye
        if (autoCalibrated) {
            val searchR = radiusPx * 0.28
            val x0 = max(0, floor(cx - searchR).toInt())
            val x1 = min(w - 1, ceil(cx + searchR).toInt())
            val y0 = max(0, floor(cy - searchR).toInt())
            val y1 = min(h - 1, ceil(cy + searchR).toInt())

            var redSumX = 0.0
            var redSumY = 0.0
            var redCount = 0
            val searchRSq = searchR * searchR

            for (y in y0..y1) {
                val rowOff = y * w
                for (x in x0..x1) {
                    val dx = x - cx
                    val dy = y - cy
                    if (dx * dx + dy * dy > searchRSq) continue
                    val base = (rowOff + x) * 4
                    val r = rgba[base].toInt() and 0xFF
                    val g = rgba[base + 1].toInt() and 0xFF
                    val b = rgba[base + 2].toInt() and 0xFF
                    if (r > 125 && r - g > 48 && r - b > 48) {
                        redSumX += x
                        redSumY += y
                        redCount++
                    }
                }
            }
            if (redCount >= 30) {
                cx = redSumX / redCount
                cy = redSumY / redCount
            }
        }

        // 3. Detect chartreuse splatter shot candidates inside the 12" rim
        val rawMask = ByteArray(w * h)
        val innerLimitSq = (radiusPx * 0.92).pow(2)

        for (y in 1 until h - 1) {
            val dy = y - cy
            val rowOff = y * w
            for (x in 1 until w - 1) {
                val dx = x - cx
                if (dx * dx + dy * dy > innerLimitSq) continue
                val base = (rowOff + x) * 4
                val r = rgba[base].toInt() and 0xFF
                val g = rgba[base + 1].toInt() and 0xFF
                val b = rgba[base + 2].toInt() and 0xFF
                if (r >= 145 && g >= 148 && b <= 145 && (g - b) >= 42 && (r - b) >= 35) {
                    rawMask[rowOff + x] = 1
                }
            }
        }

        // Morphological thinning rejection: thin yellow ring lines have <= 5 of 9 neighbors
        val cleanMask = ByteArray(w * h)
        for (y in 1 until h - 1) {
            val rowOff = y * w
            for (x in 1 until w - 1) {
                if (rawMask[rowOff + x].toInt() == 0) continue
                var count = 0
                for (ky in -1..1) {
                    val kOff = (y + ky) * w + x
                    count += rawMask[kOff - 1].toInt() + rawMask[kOff].toInt() + rawMask[kOff + 1].toInt()
                }
                if (count >= 7) {
                    cleanMask[rowOff + x] = 1
                }
            }
        }

        // BFS connected components
        val visited = BooleanArray(w * h)
        val minBlobArea = max(12, (radiusPx * 0.022).pow(2).roundToInt())
        val singleShotRefArea = max(45, (radiusPx * 0.055).pow(2).roundToInt())

        data class Blob(val x: Double, val y: Double, val area: Int, val isLargeCluster: Boolean)
        val blobs = mutableListOf<Blob>()
        val queue = IntArray(w * h)

        for (y in 1 until h - 1) {
            for (x in 1 until w - 1) {
                val start = y * w + x
                if (cleanMask[start].toInt() == 0 || visited[start]) continue

                var head = 0
                var tail = 0
                queue[tail++] = start
                visited[start] = true

                var sumX = 0.0
                var sumY = 0.0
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
                    if (px < minX) minX = px
                    if (px > maxX) maxX = px
                    if (py < minY) minY = py
                    if (py > maxY) maxY = py

                    val n1 = curr - 1
                    val n2 = curr + 1
                    val n3 = curr - w
                    val n4 = curr + w
                    if (px > 0 && cleanMask[n1].toInt() != 0 && !visited[n1]) {
                        visited[n1] = true
                        queue[tail++] = n1
                    }
                    if (px < w - 1 && cleanMask[n2].toInt() != 0 && !visited[n2]) {
                        visited[n2] = true
                        queue[tail++] = n2
                    }
                    if (py > 0 && cleanMask[n3].toInt() != 0 && !visited[n3]) {
                        visited[n3] = true
                        queue[tail++] = n3
                    }
                    if (py < h - 1 && cleanMask[n4].toInt() != 0 && !visited[n4]) {
                        visited[n4] = true
                        queue[tail++] = n4
                    }
                }

                val area = tail
                if (area < minBlobArea) continue

                val bw = maxX - minX + 1
                val bh = maxY - minY + 1
                val elongation = max(bw, bh).toDouble() / max(1, min(bw, bh)).toDouble()
                val fillRatio = area.toDouble() / max(1, bw * bh).toDouble()

                if (elongation > 3.2 && fillRatio < 0.45) continue
                if (area < minBlobArea * 2 && elongation > 2.6) continue

                blobs.add(
                    Blob(
                        x = (sumX / area) / w.toDouble(),
                        y = (sumY / area) / h.toDouble(),
                        area = area,
                        isLargeCluster = area > singleShotRefArea * 2.2
                    )
                )
            }
        }

        val topBlobs = blobs.sortedByDescending { it.area }.take(40)
        val hasRaggedCluster = topBlobs.any { it.isLargeCluster }

        return CvResult(
            calibration = TargetCalibration(
                centerX = (cx / w.toDouble()).coerceIn(0.0, 1.0),
                centerY = (cy / h.toDouble()).coerceIn(0.0, 1.0),
                radiusNorm = (radiusPx / w.toDouble()).coerceIn(0.08, 0.49),
                aspectRatio = aspectRatio
            ),
            candidateShots = topBlobs.map {
                ShotMarker(x = it.x.coerceIn(0.0, 1.0), y = it.y.coerceIn(0.0, 1.0))
            },
            autoCalibrated = autoCalibrated,
            hasRaggedCluster = hasRaggedCluster
        )
    }

    private fun fallbackResult(naturalWidth: Int, naturalHeight: Int): CvResult {
        val aspectRatio = max(1, naturalWidth).toDouble() / max(1, naturalHeight).toDouble()
        return CvResult(
            calibration = TargetCalibration(
                centerX = 0.5,
                centerY = 0.5,
                radiusNorm = 0.38,
                aspectRatio = aspectRatio
            ),
            candidateShots = emptyList(),
            autoCalibrated = false,
            hasRaggedCluster = false
        )
    }

    /**
     * On-demand Splatterburst shot detection strictly inside the user-aligned target circle.
     * Reads pixels directly from the decoded [ImageBitmap] in commonMain (Android, iOS, and Web)
     * at full preview resolution so small 2"-6" targets and multi-bullseye sheets keep crisp detail.
     */
    fun detectSplatterInRoi(
        bitmap: ImageBitmap,
        calibration: TargetCalibration,
        targetDiameterIn: Double,
        caliberDiameterIn: Double = 0.355,
        sensitivity: Float = 0.5f
    ): CvResult {
        val fullW = bitmap.width
        val fullH = bitmap.height
        if (fullW <= 4 || fullH <= 4) {
            return CvResult(
                calibration = calibration,
                candidateShots = emptyList(),
                autoCalibrated = false,
                hasRaggedCluster = false
            )
        }

        val cxPx = calibration.centerX * fullW
        val cyPx = calibration.centerY * fullH
        val radiusPx = (TargetAnalyzer.normUnitsPerInchX(calibration, targetDiameterIn) * (targetDiameterIn.coerceAtLeast(0.5) / 2.0) * fullW)
            .coerceAtLeast(10.0)

        val x0 = floor(cxPx - radiusPx - 2.0).toInt().coerceIn(0, fullW - 1)
        val y0 = floor(cyPx - radiusPx - 2.0).toInt().coerceIn(0, fullH - 1)
        val x1 = ceil(cxPx + radiusPx + 2.0).toInt().coerceIn(x0 + 1, fullW)
        val y1 = ceil(cyPx + radiusPx + 2.0).toInt().coerceIn(y0 + 1, fullH)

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

        return detectSplatterInRoiArgb(
            cropPixels = cropPixels,
            cropWidth = cropW,
            cropHeight = cropH,
            cropOriginX = x0,
            cropOriginY = y0,
            fullWidth = fullW,
            fullHeight = fullH,
            calibration = calibration,
            targetDiameterIn = targetDiameterIn,
            caliberDiameterIn = caliberDiameterIn,
            sensitivity = sensitivity
        )
    }

    /**
     * Pure-Kotlin ARGB ROI Splatterburst detector (directly unit-testable in commonTest).
     * Scales area and morphological thinning thresholds to [caliberDiameterIn] / [targetDiameterIn].
     */
    fun detectSplatterInRoiArgb(
        cropPixels: IntArray,
        cropWidth: Int,
        cropHeight: Int,
        cropOriginX: Int,
        cropOriginY: Int,
        fullWidth: Int,
        fullHeight: Int,
        calibration: TargetCalibration,
        targetDiameterIn: Double,
        caliberDiameterIn: Double = 0.355,
        sensitivity: Float = 0.5f
    ): CvResult {
        if (cropWidth <= 2 || cropHeight <= 2 || cropPixels.size < cropWidth * cropHeight ||
            fullWidth <= 2 || fullHeight <= 2
        ) {
            return CvResult(
                calibration = calibration,
                candidateShots = emptyList(),
                autoCalibrated = false,
                hasRaggedCluster = false
            )
        }

        val sens = sensitivity.coerceIn(0f, 1f)
        val cxLocal = calibration.centerX * fullWidth - cropOriginX
        val cyLocal = calibration.centerY * fullHeight - cropOriginY
        val radiusPx = (TargetAnalyzer.normUnitsPerInchX(calibration, targetDiameterIn) * (targetDiameterIn.coerceAtLeast(0.5) / 2.0) * fullWidth)
            .coerceAtLeast(10.0)
        // Scan up to 94% of outer rim so shots near the edge of 2"-3" targets are caught while ignoring outer yellow border
        val innerLimitSq = (radiusPx * 0.94).pow(2)

        // Sensitivity-tuned chartreuse splatter thresholds (sens = 0.5 matches baseline 12" thresholds)
        val delta = (0.5f - sens) // positive when strict (0), negative when sensitive (1)
        val minR = (145 + (delta * 44f)).roundToInt().coerceIn(110, 175)
        val minG = (148 + (delta * 44f)).roundToInt().coerceIn(115, 178)
        val maxB = (145 - (delta * 36f)).roundToInt().coerceIn(115, 170)
        val minGb = (42 + (delta * 28f)).roundToInt().coerceIn(22, 65)
        val minRb = (35 + (delta * 26f)).roundToInt().coerceIn(18, 55)

        val w = cropWidth
        val h = cropHeight
        val rawMask = ByteArray(w * h)

        for (y in 1 until h - 1) {
            val dy = y - cyLocal
            val rowOff = y * w
            for (x in 1 until w - 1) {
                val dx = x - cxLocal
                if (dx * dx + dy * dy > innerLimitSq) continue
                val px = cropPixels[rowOff + x]
                val r = (px ushr 16) and 0xFF
                val g = (px ushr 8) and 0xFF
                val b = px and 0xFF
                if (r >= minR && g >= minG && b <= maxB && (g - b) >= minGb && (r - b) >= minRb) {
                    rawMask[rowOff + x] = 1
                }
            }
        }

        // Adaptive morphological thinning: preserve small 2"-3" splatter dots while rejecting thin printed ring lines
        val minNeighbors = when {
            radiusPx < 55.0 -> if (sens >= 0.7f) 4 else 5
            sens >= 0.75f -> 6
            else -> 7
        }
        val cleanMask = ByteArray(w * h)
        for (y in 1 until h - 1) {
            val rowOff = y * w
            for (x in 1 until w - 1) {
                if (rawMask[rowOff + x].toInt() == 0) continue
                var count = 0
                for (ky in -1..1) {
                    val kOff = (y + ky) * w + x
                    count += rawMask[kOff - 1].toInt() + rawMask[kOff].toInt() + rawMask[kOff + 1].toInt()
                }
                if (count >= minNeighbors) {
                    cleanMask[rowOff + x] = 1
                }
            }
        }

        // Caliber- & target-size-aware area thresholds
        val safeTargetDiam = targetDiameterIn.coerceIn(1.0, 48.0)
        val safeCaliber = caliberDiameterIn.coerceIn(0.17, 0.75)
        val bulletRadiusPx = radiusPx * (safeCaliber / safeTargetDiam)
        val expectedBulletArea = PI * bulletRadiusPx * bulletRadiusPx
        val areaScale = (1.15 - sens * 0.45) // 1.15 (strict) .. 0.70 (sensitive)
        val caliberMinArea = expectedBulletArea * 0.14 * areaScale
        val rimCappedMinArea = radiusPx * radiusPx * 0.0045 * areaScale
        val minBlobArea = max(5, min(caliberMinArea, rimCappedMinArea).roundToInt())
        val singleShotRefArea = max(24, (expectedBulletArea * 1.15).roundToInt())

        val visited = BooleanArray(w * h)
        val queue = IntArray(w * h)

        data class RoiBlob(val x: Double, val y: Double, val area: Int, val isLargeCluster: Boolean)
        val blobs = mutableListOf<RoiBlob>()

        for (y in 1 until h - 1) {
            for (x in 1 until w - 1) {
                val start = y * w + x
                if (cleanMask[start].toInt() == 0 || visited[start]) continue

                var head = 0
                var tail = 0
                queue[tail++] = start
                visited[start] = true

                var sumX = 0.0
                var sumY = 0.0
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
                    if (px < minX) minX = px
                    if (px > maxX) maxX = px
                    if (py < minY) minY = py
                    if (py > maxY) maxY = py

                    val n1 = curr - 1
                    val n2 = curr + 1
                    val n3 = curr - w
                    val n4 = curr + w
                    if (px > 0 && cleanMask[n1].toInt() != 0 && !visited[n1]) {
                        visited[n1] = true
                        queue[tail++] = n1
                    }
                    if (px < w - 1 && cleanMask[n2].toInt() != 0 && !visited[n2]) {
                        visited[n2] = true
                        queue[tail++] = n2
                    }
                    if (py > 0 && cleanMask[n3].toInt() != 0 && !visited[n3]) {
                        visited[n3] = true
                        queue[tail++] = n3
                    }
                    if (py < h - 1 && cleanMask[n4].toInt() != 0 && !visited[n4]) {
                        visited[n4] = true
                        queue[tail++] = n4
                    }
                }

                val area = tail
                if (area < minBlobArea) continue

                val bw = maxX - minX + 1
                val bh = maxY - minY + 1
                val elongation = max(bw, bh).toDouble() / max(1, min(bw, bh)).toDouble()
                val fillRatio = area.toDouble() / max(1, bw * bh).toDouble()

                if (elongation > 3.2 && fillRatio < 0.45) continue
                if (area < minBlobArea * 2 && elongation > 2.6) continue

                val normX = ((cropOriginX + (sumX / area)) / fullWidth.toDouble()).coerceIn(0.0, 1.0)
                val normY = ((cropOriginY + (sumY / area)) / fullHeight.toDouble()).coerceIn(0.0, 1.0)
                blobs.add(
                    RoiBlob(
                        x = normX,
                        y = normY,
                        area = area,
                        isLargeCluster = area > singleShotRefArea * 2.2
                    )
                )
            }
        }

        val topBlobs = blobs.sortedByDescending { it.area }.take(40)
        return CvResult(
            calibration = calibration,
            candidateShots = topBlobs.map { ShotMarker(x = it.x, y = it.y) },
            autoCalibrated = false,
            hasRaggedCluster = topBlobs.any { it.isLargeCluster }
        )
    }

    private fun longestSpan(arr: IntArray, threshold: Int): Pair<Int, Int> {
        var bestStart = 0
        var bestEnd = 0
        var curStart = -1
        for (i in arr.indices) {
            if (arr[i] >= threshold) {
                if (curStart == -1) curStart = i
                if (i - curStart > bestEnd - bestStart) {
                    bestStart = curStart
                    bestEnd = i
                }
            } else {
                curStart = -1
            }
        }
        return bestStart to bestEnd
    }
}
