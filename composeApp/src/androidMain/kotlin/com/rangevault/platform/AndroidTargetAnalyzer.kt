package com.rangevault.platform

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.net.Uri
import android.util.Base64
import androidx.exifinterface.media.ExifInterface
import com.rangevault.model.ShotMarker
import com.rangevault.model.TargetCalibration
import java.io.ByteArrayOutputStream
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Native offline Android Bitmap computer-vision analyzer for 12" Splatterburst & bullseye targets.
 * Mirrors webMain/js/target-analyzer.mjs so Android and Web produce identical metrics & thumbnails.
 */
object AndroidTargetAnalyzer {

    private const val MAX_DECODE_EDGE = 1600
    private const val CV_MAX_DIM = 480
    private const val PREVIEW_MAX_EDGE = 960
    private const val MAX_THUMBNAIL_DATA_URL_CHARS = 42_000

    private data class CvOutput(
        val calibration: TargetCalibration,
        val candidateShots: List<ShotMarker>,
        val autoCalibrated: Boolean,
        val hasRaggedCluster: Boolean
    )

    fun processImageUri(context: Context, uri: Uri): CapturedPhotoResult {
        val bitmap = decodeOrientedBitmap(context, uri)
            ?: throw IllegalArgumentException("Could not decode selected image.")
        try {
            return processBitmap(bitmap)
        } finally {
            bitmap.recycle()
        }
    }

    fun processBitmap(source: Bitmap): CapturedPhotoResult {
        val cv = analyzeBitmap(source)
        val previewDataUrl = encodeJpegDataUrl(source, PREVIEW_MAX_EDGE, 82)
        val thumbnailDataUrl = encodeSyncedThumbnailDataUrl(source)
        val photoId = PlatformBridge.generateUuid()
        val byteSize = previewDataUrl.length * 3 / 4

        return CapturedPhotoResult(
            photoId = photoId,
            previewDataUrl = previewDataUrl,
            thumbnailDataUrl = thumbnailDataUrl,
            byteSize = byteSize,
            mimeType = "image/jpeg",
            calibration = cv.calibration,
            candidateShots = cv.candidateShots,
            autoCalibrated = cv.autoCalibrated,
            hasRaggedCluster = cv.hasRaggedCluster
        )
    }

    private fun decodeOrientedBitmap(context: Context, uri: Uri): Bitmap? {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, bounds)
        }
        val rawW = bounds.outWidth
        val rawH = bounds.outHeight
        if (rawW <= 0 || rawH <= 0) return null

        var sampleSize = 1
        while (max(rawW / sampleSize, rawH / sampleSize) > MAX_DECODE_EDGE * 2) {
            sampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = resolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        } ?: return null

        val orientation = runCatching {
            resolver.openInputStream(uri)?.use { stream ->
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            } ?: ExifInterface.ORIENTATION_NORMAL
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
        }

        val oriented = if (!matrix.isIdentity) {
            val rotated = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
            if (rotated !== decoded) decoded.recycle()
            rotated
        } else {
            decoded
        }

        val longEdge = max(oriented.width, oriented.height)
        if (longEdge <= MAX_DECODE_EDGE) return oriented

        val scale = MAX_DECODE_EDGE.toFloat() / longEdge.toFloat()
        val scaledW = max(1, (oriented.width * scale).roundToInt())
        val scaledH = max(1, (oriented.height * scale).roundToInt())
        val scaled = Bitmap.createScaledBitmap(oriented, scaledW, scaledH, true)
        if (scaled !== oriented) oriented.recycle()
        return scaled
    }

    private fun encodeJpegDataUrl(source: Bitmap, maxEdge: Int, quality: Int): String {
        val longEdge = max(source.width, source.height)
        val target = if (longEdge > maxEdge) {
            val scale = maxEdge.toFloat() / longEdge.toFloat()
            val tw = max(1, (source.width * scale).roundToInt())
            val th = max(1, (source.height * scale).roundToInt())
            Bitmap.createScaledBitmap(source, tw, th, true)
        } else {
            source
        }
        val bytes = ByteArrayOutputStream().use { baos ->
            target.compress(Bitmap.CompressFormat.JPEG, quality, baos)
            baos.toByteArray()
        }
        if (target !== source) target.recycle()
        val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
        return "data:image/jpeg;base64,$b64"
    }

    private fun encodeSyncedThumbnailDataUrl(source: Bitmap): String {
        val attempts = listOf(
            420 to 65,
            360 to 55,
            280 to 48
        )
        var lastUrl = ""
        for ((maxEdge, quality) in attempts) {
            lastUrl = encodeJpegDataUrl(source, maxEdge, quality)
            if (lastUrl.length <= MAX_THUMBNAIL_DATA_URL_CHARS) return lastUrl
        }
        return lastUrl
    }

    private fun analyzeBitmap(source: Bitmap): CvOutput {
        val naturalW = max(1, source.width)
        val naturalH = max(1, source.height)
        val aspectRatio = naturalW.toDouble() / naturalH.toDouble()

        val scale = min(1.0, CV_MAX_DIM.toDouble() / max(naturalW, naturalH).toDouble())
        val w = max(32, (naturalW * scale).roundToInt())
        val h = max(32, (naturalH * scale).roundToInt())

        val work = if (w != naturalW || h != naturalH) {
            Bitmap.createScaledBitmap(source, w, h, true)
        } else {
            source
        }

        val pixels = IntArray(w * h)
        work.getPixels(pixels, 0, w, 0, 0, w, h)
        if (work !== source) work.recycle()

        // 1. Detect dark circular target disc via X/Y density projections
        val rowDark = IntArray(h)
        val colDark = IntArray(w)
        for (y in 0 until h) {
            var rowSum = 0
            val rowOff = y * w
            for (x in 0 until w) {
                val px = pixels[rowOff + x]
                val r = Color.red(px)
                val g = Color.green(px)
                val b = Color.blue(px)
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
                    val px = pixels[rowOff + x]
                    val r = Color.red(px)
                    val g = Color.green(px)
                    val b = Color.blue(px)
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
                val px = pixels[rowOff + x]
                val r = Color.red(px)
                val g = Color.green(px)
                val b = Color.blue(px)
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
                    if (px > 0 && cleanMask[n1].toInt() != 0 && !visited[n1]) { visited[n1] = true; queue[tail++] = n1 }
                    if (px < w - 1 && cleanMask[n2].toInt() != 0 && !visited[n2]) { visited[n2] = true; queue[tail++] = n2 }
                    if (py > 0 && cleanMask[n3].toInt() != 0 && !visited[n3]) { visited[n3] = true; queue[tail++] = n3 }
                    if (py < h - 1 && cleanMask[n4].toInt() != 0 && !visited[n4]) { visited[n4] = true; queue[tail++] = n4 }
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

        return CvOutput(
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
