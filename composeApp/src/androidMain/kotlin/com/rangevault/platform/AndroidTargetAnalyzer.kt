package com.rangevault.platform

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.util.Base64
import androidx.exifinterface.media.ExifInterface
import com.rangevault.domain.SplatterburstCv
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Native offline Android Bitmap computer-vision analyzer for 12" Splatterburst & bullseye targets.
 * Delegates pixel CV to shared [SplatterburstCv] so Android and iOS produce identical metrics.
 */
object AndroidTargetAnalyzer {

    private const val MAX_DECODE_EDGE = 1600
    private const val CV_MAX_DIM = SplatterburstCv.CV_MAX_DIM
    private const val PREVIEW_MAX_EDGE = 1280
    private const val MAX_THUMBNAIL_DATA_URL_CHARS = 42_000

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

    private fun analyzeBitmap(source: Bitmap): SplatterburstCv.CvResult {
        val naturalW = max(1, source.width)
        val naturalH = max(1, source.height)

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

        return SplatterburstCv.analyzeArgbPixels(
            pixels = pixels,
            width = w,
            height = h,
            naturalWidth = naturalW,
            naturalHeight = naturalH
        )
    }
}
