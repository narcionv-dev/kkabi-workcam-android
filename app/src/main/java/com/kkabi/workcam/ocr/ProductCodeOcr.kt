package com.kkabi.workcam.ocr

import com.kkabi.workcam.domain.ProductCodeParser
import java.io.File

/**
 * 사진에서 글자를 읽어 온디바이스 OCR 결과(원문 텍스트 + 제품 코드 후보)를 돌려준다.
 *
 * - [rawText] 는 한글·영문이 섞인 인식 원문으로 폴더 자동 분류([com.kkabi.workcam.domain.FolderAutoClassifier])에 쓴다.
 * - [productCodes] 는 [ProductCodeParser] 규칙으로 뽑은 제품 코드(품번·모델코드) 후보다.
 */
data class OcrTextResult(
    val rawText: String = "",
    val productCodes: List<String> = emptyList()
)

/**
 * 사진 파일에서 텍스트를 읽는 온디바이스 OCR 계약.
 *
 * 구현은 기기 안에서만 동작해야 하며 네트워크·추가 위험 권한을 쓰지 않는다.
 * 단위 테스트에서는 가짜 구현으로 갈아 끼울 수 있다.
 */
interface ProductCodeOcr {
    /**
     * [photoFile] 안의 글자를 인식해 원문과 제품 코드 후보([codeLimit]개까지)를 돌려준다.
     * 인식 실패·글자 없음이면 빈 결과를 반환하고 예외를 던지지 않는다.
     */
    suspend fun recognize(
        photoFile: File,
        codeLimit: Int = ProductCodeParser.MAX_CANDIDATES
    ): OcrTextResult

    /** 제품 코드 후보만 필요한 호출부용 편의 함수. */
    suspend fun suggestCodes(
        photoFile: File,
        limit: Int = ProductCodeParser.MAX_CANDIDATES
    ): List<String> = recognize(photoFile, limit).productCodes
}
