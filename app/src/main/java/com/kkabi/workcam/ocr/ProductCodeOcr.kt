package com.kkabi.workcam.ocr

import java.io.File

/**
 * 사진 파일에서 텍스트를 읽어 제품 코드 후보를 제안하는 온디바이스 OCR 계약.
 *
 * 구현은 기기 안에서만 동작해야 하며 네트워크·추가 위험 권한을 쓰지 않는다.
 * 단위 테스트에서는 가짜 구현으로 갈아 끼울 수 있다.
 */
interface ProductCodeOcr {
    /**
     * [photoFile] 안의 글자를 인식해 [ProductCodeParser] 규칙으로 제품 코드 후보를 우선순위대로 돌려준다.
     * 인식 실패·글자 없음·후보 없음이면 빈 목록을 반환하고 예외를 던지지 않는다.
     */
    suspend fun suggestCodes(photoFile: File, limit: Int = 6): List<String>
}
