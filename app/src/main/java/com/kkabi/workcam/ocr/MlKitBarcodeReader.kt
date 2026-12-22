package com.kkabi.workcam.ocr

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Rect
import com.google.mlkit.vision.barcode.BarcodeScanner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.kkabi.workcam.domain.BarcodeSelectionPolicy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.File

/**
 * ML Kit Barcode Scanning **오프라인 번들 모델**(`com.google.mlkit:barcode-scanning`) 기반
 * 온디바이스 바코드 리더.
 *
 * - 모델이 APK 에 함께 들어있어 Play Services 다운로드·인터넷 연결 없이 기기 안에서만 동작한다.
 * - 지원 포맷: DataMatrix, EAN-13, UPC-A, Code128. (Alcon WATER CLUB 스티커의 QR 은 읽지 않는다.)
 * - **오프라인 다중 패스**: 1패스(원본)에서 GTIN·LOT 신호를 못 읽었을 때만
 *   2패스(고대비/그레이스케일) → 3패스(중앙·상하·좌우 분할 2배 확대 크롭)를 순서대로 재시도한다.
 * - 한 컷에 바코드가 여러 개(2~5박스) 잡히면 대표 1건([BarcodeResult.rawValue])과 함께
 *   모든 후보([BarcodeResult.candidates])를 남긴다.
 * - [BarcodeScanner] 와 모든 [Bitmap] 은 성공·실패·취소와 무관하게 finally 에서 해제한다.
 *   취소된 경우에도 ML Kit 작업이 비트맵을 읽고 있을 수 있어 [NonCancellable] 로 끝날 때까지 기다린 뒤 닫는다.
 */
class MlKitBarcodeReader : BarcodeReader {

    override suspend fun scan(photoFile: File): BarcodeResult? = withContext(Dispatchers.IO) {
        if (!photoFile.isFile) return@withContext null
        val baseBitmap = decodeSampledBitmap(photoFile, MAX_DIMENSION) ?: return@withContext null
        val scanner: BarcodeScanner = BarcodeScanning.getClient(
            BarcodeScannerOptions.Builder()
                .setBarcodeFormats(
                    Barcode.FORMAT_DATA_MATRIX,
                    Barcode.FORMAT_EAN_13,
                    Barcode.FORMAT_UPC_A,
                    Barcode.FORMAT_CODE_128
                )
                .build()
        )
        val detected = LinkedHashMap<String, BarcodeCandidate>()

        fun addAll(found: List<BarcodeCandidate>) {
            for (candidate in found) {
                val raw = candidate.rawValue.trim()
                if (raw.isNotEmpty() && !detected.containsKey(raw)) {
                    detected[raw] = candidate.copy(rawValue = raw)
                }
            }
        }

        fun hasUsefulSignal(): Boolean =
            BarcodeSelectionPolicy.hasUsefulSignal(detected.keys.toList())

        try {
            // 1패스 — 원본
            addAll(scanBitmap(scanner, baseBitmap))

            // 2패스 — GTIN·LOT 신호를 아직 못 읽었을 때만 고대비/그레이스케일
            if (!hasUsefulSignal()) {
                val enhanced = createHighContrastBitmap(baseBitmap)
                if (enhanced != null) {
                    try {
                        addAll(scanBitmap(scanner, enhanced))
                    } finally {
                        recycleQuietly(enhanced)
                    }
                }
            }

            // 3패스 — 그래도 못 읽었을 때만 중앙·상하·좌우 분할 2배 확대 크롭
            if (!hasUsefulSignal()) {
                for (region in CROP_REGIONS) {
                    val cropped = createCropBitmap(
                        src = baseBitmap,
                        left = region.left,
                        top = region.top,
                        right = region.right,
                        bottom = region.bottom,
                        scale = CROP_SCALE
                    ) ?: continue
                    try {
                        addAll(scanBitmap(scanner, cropped))
                    } finally {
                        recycleQuietly(cropped)
                    }
                }
            }

            val rawValues = detected.keys.toList()
            val primary = BarcodeSelectionPolicy.choosePrimary(rawValues) ?: return@withContext null
            val primaryCandidate = detected[primary]
            BarcodeResult(
                rawValue = primary,
                format = primaryCandidate?.format.orEmpty(),
                candidates = rawValues.mapNotNull { detected[it] }
            )
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { scanner.close() }
            recycleQuietly(baseBitmap)
        }
    }

    /** 한 비트맵을 스캔한다. 취소돼도 ML Kit 작업이 끝날 때까지 [NonCancellable] 로 기다린다. */
    private suspend fun scanBitmap(scanner: BarcodeScanner, bitmap: Bitmap): List<BarcodeCandidate> {
        val image = InputImage.fromBitmap(bitmap, 0)
        val task = scanner.process(image)
        val barcodes = try {
            task.await()
        } catch (e: CancellationException) {
            withContext(NonCancellable) { runCatching { task.await() } }
            throw e
        }
        return barcodes.mapNotNull { barcode ->
            val raw = barcode.rawValue ?: return@mapNotNull null
            BarcodeCandidate(rawValue = raw, format = formatName(barcode.format))
        }
    }

    /** 그레이스케일 + 고대비(1.7배, 검정 기준 -90) 비트맵. 반사·저대비 사진에서 바코드 검출을 돕는다. */
    private fun createHighContrastBitmap(src: Bitmap): Bitmap? = runCatching {
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val colorMatrix = ColorMatrix().apply {
            setSaturation(0f)
            postConcat(
                ColorMatrix(
                    floatArrayOf(
                        CONTRAST, 0f, 0f, 0f, CONTRAST_OFFSET,
                        0f, CONTRAST, 0f, 0f, CONTRAST_OFFSET,
                        0f, 0f, CONTRAST, 0f, CONTRAST_OFFSET,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
        }
        val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(colorMatrix)
        }
        canvas.drawBitmap(src, 0f, 0f, paint)
        out
    }.getOrNull()

    /** [src] 의 일부 영역([left]..[right], [top]..[bottom] 비율)을 [scale] 배로 확대한 비트맵. */
    private fun createCropBitmap(
        src: Bitmap,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        scale: Float
    ): Bitmap? = runCatching {
        val srcW = src.width
        val srcH = src.height
        if (srcW <= 0 || srcH <= 0) return null
        val l = (srcW * left).toInt().coerceIn(0, srcW - 1)
        val t = (srcH * top).toInt().coerceIn(0, srcH - 1)
        val r = (srcW * right).toInt().coerceIn(l + 1, srcW)
        val b = (srcH * bottom).toInt().coerceIn(t + 1, srcH)
        val regionW = r - l
        val regionH = b - t
        // 가로·세로에 같은 배율을 써서 종횡비를 유지한다(상한 MAX_CROP_DIMENSION).
        val effectiveScale = minOf(
            scale,
            MAX_CROP_DIMENSION.toFloat() / regionW.coerceAtLeast(1),
            MAX_CROP_DIMENSION.toFloat() / regionH.coerceAtLeast(1)
        ).coerceAtLeast(1f)
        val outW = (regionW * effectiveScale).toInt().coerceIn(1, MAX_CROP_DIMENSION)
        val outH = (regionH * effectiveScale).toInt().coerceIn(1, MAX_CROP_DIMENSION)
        val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        canvas.drawBitmap(src, Rect(l, t, r, b), Rect(0, 0, outW, outH), paint)
        out
    }.getOrNull()

    private fun recycleQuietly(bitmap: Bitmap?) {
        runCatching { if (bitmap != null && !bitmap.isRecycled) bitmap.recycle() }
    }

    private fun decodeSampledBitmap(file: File, maxDimension: Int): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        val longest = maxOf(bounds.outWidth, bounds.outHeight)
        while (longest / (sample * 2) >= maxDimension) {
            sample *= 2
        }
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        BitmapFactory.decodeFile(file.absolutePath, options)
    }.getOrNull()

    private fun formatName(format: Int): String = when (format) {
        Barcode.FORMAT_DATA_MATRIX -> "DataMatrix"
        Barcode.FORMAT_EAN_13 -> "EAN-13"
        Barcode.FORMAT_UPC_A -> "UPC-A"
        Barcode.FORMAT_CODE_128 -> "Code128"
        else -> format.toString()
    }

    private data class CropRegion(val left: Float, val top: Float, val right: Float, val bottom: Float)

    private companion object {
        const val MAX_DIMENSION = 2048
        const val MAX_CROP_DIMENSION = 2048
        const val CROP_SCALE = 2f
        const val CONTRAST = 1.7f
        const val CONTRAST_OFFSET = -90f

        /** 3패스 확대 크롭 영역 — 중앙, 상단, 하단, 왼쪽, 오른쪽. */
        val CROP_REGIONS = listOf(
            CropRegion(0.15f, 0.15f, 0.85f, 0.85f),
            CropRegion(0.0f, 0.0f, 1.0f, 0.55f),
            CropRegion(0.0f, 0.45f, 1.0f, 1.0f),
            CropRegion(0.0f, 0.0f, 0.55f, 1.0f),
            CropRegion(0.45f, 0.0f, 1.0f, 1.0f)
        )
    }
}
