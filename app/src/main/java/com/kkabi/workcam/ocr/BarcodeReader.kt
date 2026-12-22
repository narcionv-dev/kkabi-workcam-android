package com.kkabi.workcam.ocr

import java.io.File

/** 사진에서 읽은 바코드 후보 1건 — 원문 문자열과 ML Kit 포맷 이름. */
data class BarcodeCandidate(
    val rawValue: String,
    val format: String = ""
)

/**
 * 사진에서 읽은 바코드 결과.
 * [rawValue] 는 대표 1건(LOT → GTIN 우선)이고, [candidates] 는 한 컷·여러 패스에서 읽힌
 * 모든 바코드 후보(대표 포함, 중복 제거)다. 다중 박스 사진에서 대표만 조용히 버리지 않도록 남긴다.
 */
data class BarcodeResult(
    val rawValue: String,
    val format: String = "",
    val candidates: List<BarcodeCandidate> = emptyList()
) {
    /** 대표를 포함한 모든 원문(중복 제거, 대표 우선). */
    val allRawValues: List<String>
        get() = (listOf(rawValue) + candidates.map { it.rawValue })
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
}

/**
 * 사진 파일에서 바코드를 읽는 온디바이스 계약.
 * 구현은 기기 안에서만 동작해야 하며(오프라인 번들 모델), 네트워크·추가 위험 권한을 쓰지 않는다.
 * 단위 테스트에서는 가짜 구현으로 갈아 끼울 수 있다.
 */
interface BarcodeReader {
    /** 바코드를 읽지 못하거나 실패하면 null 을 돌려주고 예외를 던지지 않는다. */
    suspend fun scan(photoFile: File): BarcodeResult?
}
