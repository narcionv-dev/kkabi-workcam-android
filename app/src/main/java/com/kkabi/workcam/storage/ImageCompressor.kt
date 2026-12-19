package com.kkabi.workcam.storage

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import com.kkabi.workcam.domain.CompressionOption
import java.io.File
import java.io.FileOutputStream

/**
 * 촬영 원본(raw JPEG)을 EXIF 회전 보정 + 해상도/화질 압축 후 최종 파일로 저장하고,
 * 보관함용 썸네일을 만든다.
 */
object ImageCompressor {

    data class Result(
        val width: Int,
        val height: Int,
        val sizeBytes: Long
    )

    fun compress(rawFile: File, outFile: File, option: CompressionOption): Result {
        val orientation = readOrientation(rawFile)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(rawFile.absolutePath, bounds)
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "이미지를 읽을 수 없습니다." }

        val swaps = orientation in setOf(
            ExifInterface.ORIENTATION_TRANSPOSE,
            ExifInterface.ORIENTATION_ROTATE_90,
            ExifInterface.ORIENTATION_TRANSVERSE,
            ExifInterface.ORIENTATION_ROTATE_270
        )
        val orientedW = if (swaps) bounds.outHeight else bounds.outWidth
        val orientedH = if (swaps) bounds.outWidth else bounds.outHeight

        val sampleSize = option.calculateInSampleSize(orientedW, orientedH)
        val decodeOptions = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = BitmapFactory.decodeFile(rawFile.absolutePath, decodeOptions)
            ?: error("이미지 디코딩에 실패했습니다.")

        var bitmap = decoded
        try {
            val matrix = orientationMatrix(orientation)
            if (matrix != null) {
                val oriented = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
                if (oriented !== bitmap) {
                    bitmap.recycle()
                    bitmap = oriented
                }
            }

            val (targetW, targetH) = option.targetSize(bitmap.width, bitmap.height)
            if (targetW > 0 && targetH > 0 && (bitmap.width != targetW || bitmap.height != targetH)) {
                val scaled = Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
                if (scaled !== bitmap) {
                    bitmap.recycle()
                    bitmap = scaled
                }
            }

            outFile.parentFile?.mkdirs()
            FileOutputStream(outFile).use { out ->
                val ok = bitmap.compress(Bitmap.CompressFormat.JPEG, option.quality.coerceIn(1, 100), out)
                require(ok) { "JPEG 저장에 실패했습니다." }
            }
            val width = bitmap.width
            val height = bitmap.height
            return Result(width = width, height = height, sizeBytes = outFile.length())
        } finally {
            // 예외 경로에서도 디코딩한 비트맵을 즉시 해제한다.
            if (!bitmap.isRecycled) bitmap.recycle()
        }
    }

    /** 최종 사진 파일에서 보관함 썸네일을 만든다(짧은 변 기준 maxDimension 이내). */
    fun createThumbnail(photoFile: File, thumbFile: File, maxDimension: Int = 360): Boolean {
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(photoFile.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return false

            var sample = 1
            val longest = maxOf(bounds.outWidth, bounds.outHeight)
            while (longest / (sample * 2) >= maxDimension) sample *= 2
            val decoded = BitmapFactory.decodeFile(
                photoFile.absolutePath,
                BitmapFactory.Options().apply { inSampleSize = sample }
            ) ?: return false

            var bitmap = decoded
            try {
                val currentLongest = maxOf(bitmap.width, bitmap.height)
                if (currentLongest > maxDimension) {
                    val scale = maxDimension.toFloat() / currentLongest.toFloat()
                    val w = (bitmap.width * scale).toInt().coerceAtLeast(1)
                    val h = (bitmap.height * scale).toInt().coerceAtLeast(1)
                    val scaled = Bitmap.createScaledBitmap(bitmap, w, h, true)
                    if (scaled !== bitmap) {
                        bitmap.recycle()
                        bitmap = scaled
                    }
                }
                thumbFile.parentFile?.mkdirs()
                FileOutputStream(thumbFile).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 78, out)
                }
            } finally {
                if (!bitmap.isRecycled) bitmap.recycle()
            }
            true
        }.getOrDefault(false)
    }

    private fun readOrientation(file: File): Int = runCatching {
        ExifInterface(file.absolutePath).getAttributeInt(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.ORIENTATION_NORMAL
        )
    }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

    private fun orientationMatrix(orientation: Int): Matrix? {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            else -> return null
        }
        return matrix
    }
}
