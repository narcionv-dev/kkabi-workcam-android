package com.kkabi.workcam.ocr

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.google.mlkit.vision.barcode.BarcodeScanner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.kkabi.workcam.domain.Gs1Parser
import com.kkabi.workcam.domain.GtinParser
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
 * - 지원 포맷: DataMatrix, EAN-13, UPC-A, Code128.
 * - GS1 AI `(01)` GTIN / `(17)` EXP / `(10)` LOT 는 [Gs1Parser] 로 해석하고,
 *   여러 바코드 중 LOT/GTIN 이 있는 값을 우선 고른다.
 * - [BarcodeScanner] 와 [Bitmap] 은 성공·실패·취소와 무관하게 finally 에서 해제한다.
 *   취소된 경우에도 ML Kit 작업이 비트맵을 읽고 있을 수 있어 [NonCancellable] 로 끝날 때까지 기다린 뒤 닫는다.
 */
class MlKitBarcodeReader : BarcodeReader {

    override suspend fun scan(photoFile: File): BarcodeResult? = withContext(Dispatchers.IO) {
        if (!photoFile.isFile) return@withContext null
        val bitmap = decodeSampledBitmap(photoFile, MAX_DIMENSION) ?: return@withContext null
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
        try {
            val image = InputImage.fromBitmap(bitmap, 0)
            val task = scanner.process(image)
            val barcodes = try {
                task.await()
            } catch (e: CancellationException) {
                withContext(NonCancellable) { runCatching { task.await() } }
                throw e
            }
            val results = barcodes.mapNotNull { barcode ->
                val raw = barcode.rawValue ?: return@mapNotNull null
                BarcodeResult(rawValue = raw, format = formatName(barcode.format))
            }
            results.firstOrNull { !Gs1Parser.parse(it.rawValue).lot.isNullOrEmpty() }
                ?: results.firstOrNull {
                    GtinParser.normalize(it.rawValue) != null || Gs1Parser.parse(it.rawValue).gtin != null
                }
                ?: results.firstOrNull()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { scanner.close() }
            runCatching {
                if (!bitmap.isRecycled) bitmap.recycle()
            }
        }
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

    private companion object {
        const val MAX_DIMENSION = 2048
    }
}
