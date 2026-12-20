package com.kkabi.workcam.ocr

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.kkabi.workcam.domain.ProductCodeParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.File

/**
 * ML Kit Text Recognition v2(라틴·숫자 모델 내장) 기반 온디바이스 제품 코드 OCR.
 *
 * - 모델이 APK 에 함께 들어있어 Play Services·인터넷 연결 없이 기기 안에서만 동작한다.
 * - 사진은 최대 2048px 로 표본 추출해 디코딩하고, 처리 뒤 비트맵과 인식기를 바로 해제한다.
 * - 예외는 삼키고 빈 목록을 돌려준다(OCR 은 제안용이라 실패해도 직접 입력은 그대로 가능).
 */
class MlKitProductCodeOcr : ProductCodeOcr {

    override suspend fun suggestCodes(photoFile: File, limit: Int): List<String> =
        withContext(Dispatchers.IO) {
            if (!photoFile.isFile || limit <= 0) return@withContext emptyList()
            val bitmap = decodeSampledBitmap(photoFile, MAX_OCR_DIMENSION)
                ?: return@withContext emptyList()
            val recognizer: TextRecognizer =
                TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            try {
                val image = InputImage.fromBitmap(bitmap, 0)
                val task = recognizer.process(image)
                val result = try {
                    task.await()
                } catch (e: CancellationException) {
                    // 다이얼로그가 닫혀 취소돼도 ML Kit 작업이 비트맵을 읽는 중일 수 있으므로,
                    // 작업이 끝난 뒤에 비트맵·인식기를 해제하도록 여기서 한 번 더 기다린다.
                    withContext(NonCancellable) { runCatching { task.await() } }
                    throw e
                }
                ProductCodeParser.extractCandidates(result.text, limit)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                emptyList()
            } finally {
                runCatching { recognizer.close() }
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

    private companion object {
        const val MAX_OCR_DIMENSION = 2048
    }
}
