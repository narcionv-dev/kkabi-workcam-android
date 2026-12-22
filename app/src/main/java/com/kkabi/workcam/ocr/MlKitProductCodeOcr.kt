package com.kkabi.workcam.ocr

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import com.kkabi.workcam.domain.LabelRecognizer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.File

/**
 * ML Kit Text Recognition v2 한국어 모델(`text-recognition-korean`, 한글+라틴 내장) 기반 온디바이스 OCR.
 *
 * - 모델이 APK 에 함께 들어있어 Play Services·인터넷 연결 없이 기기 안에서만 동작한다.
 *   한국어 패키지가 라틴 모델도 함께 들어 있어 기존 라틴 단독 의존성은 대체했다(중복 에셋 충돌 방지).
 * - 사진은 최대 2048px 로 표본 추출해 디코딩하고, 처리 뒤 비트맵과 인식기를 바로 해제한다.
 * - 취소돼도 ML Kit 작업이 끝난 뒤에 해제하도록 [NonCancellable] 로 한 번 더 기다린다.
 * - 예외는 삼키고 빈 결과를 돌려준다(OCR 은 제안용이라 실패해도 직접 입력·수동 폴더 저장은 그대로 가능).
 */
class MlKitProductCodeOcr : ProductCodeOcr {

    override suspend fun recognize(photoFile: File, codeLimit: Int): OcrTextResult =
        withContext(Dispatchers.IO) {
            if (!photoFile.isFile) return@withContext OcrTextResult()
            val bitmap = decodeSampledBitmap(photoFile, MAX_OCR_DIMENSION)
                ?: return@withContext OcrTextResult()
            val recognizer: TextRecognizer =
                TextRecognition.getClient(KoreanTextRecognizerOptions.Builder().build())
            try {
                val image = InputImage.fromBitmap(bitmap, 0)
                val task = recognizer.process(image)
                val result = try {
                    task.await()
                } catch (e: CancellationException) {
                    // 화면이 닫혀 취소돼도 ML Kit 작업이 비트맵을 읽는 중일 수 있으므로,
                    // 작업이 끝난 뒤에 비트맵·인식기를 해제하도록 여기서 한 번 더 기다린다.
                    withContext(NonCancellable) { runCatching { task.await() } }
                    throw e
                }
                val rawText = result.text.orEmpty()
                val codes = if (codeLimit > 0) {
                    // LOT 로 읽히는 토큰(L007MGZ2HM 등)은 제품 코드 제안에서 제외한다.
                    LabelRecognizer.productCodeCandidates(rawText, codeLimit)
                } else {
                    emptyList()
                }
                OcrTextResult(rawText = rawText, productCodes = codes)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                OcrTextResult()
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
