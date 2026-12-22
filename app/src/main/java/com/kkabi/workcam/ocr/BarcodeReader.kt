package com.kkabi.workcam.ocr

import java.io.File

/** 사진에서 읽은 바코드 1건 — 원문 문자열과 ML Kit 포맷 이름. */
data class BarcodeResult(
    val rawValue: String,
    val format: String = ""
)

/**
 * 사진 파일에서 바코드를 읽는 온디바이스 계약.
 * 구현은 기기 안에서만 동작해야 하며(오프라인 번들 모델), 네트워크·추가 위험 권한을 쓰지 않는다.
 * 단위 테스트에서는 가짜 구현으로 갈아 끼울 수 있다.
 */
interface BarcodeReader {
    /** 바코드를 읽지 못하거나 실패하면 null 을 돌려주고 예외를 던지지 않는다. */
    suspend fun scan(photoFile: File): BarcodeResult?
}
