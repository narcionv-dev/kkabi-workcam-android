package com.kkabi.workcam.domain

/**
 * 바코드 후보 정리·대표 선택 — 순수 Kotlin(Android 의존 없음).
 *
 * - 여러 스캔 패스(원본 → 고대비 → 확대 크롭)와 한 컷의 여러 박스에서 읽힌 원문을 중복 없이 모은다.
 * - GS1/GTIN 으로 해석되는 신호가 있는지 판단해 추가 패스를 돌릴지 정한다.
 * - 대표 1건은 LOT → GTIN → 첫 값 순으로 고른다(ML Kit 이 돌려준 순서 유지).
 * - Alcon WATER CLUB 스티커 코드(`A3Y2B5X5` 등)처럼 GTIN·LOT 로 해석되지 않는 값은 유용 신호가 아니다.
 */
object BarcodeSelectionPolicy {

    /** 바코드 원문 하나를 GS1/GTIN 규칙으로 해석한 결과. */
    data class Parsed(
        val rawValue: String,
        val format: String = "",
        val gtin: String? = null,
        val lot: String? = null,
        val expiry: String? = null
    ) {
        val isUseful: Boolean get() = gtin != null || lot != null
    }

    fun parse(rawValue: String, format: String = ""): Parsed {
        val raw = rawValue.trim()
        if (raw.isEmpty()) return Parsed(rawValue = raw, format = format)
        val gs1 = Gs1Parser.parse(raw)
        val gtin = gs1.gtin ?: GtinParser.normalize(raw)
        val lot = gs1.lot
            ?.let { LotParser.sanitizeInput(it) }
            ?.takeIf { it.isNotEmpty() }
        return Parsed(
            rawValue = raw,
            format = format,
            gtin = gtin,
            lot = lot,
            expiry = gs1.expiry
        )
    }

    /** 공백·빈 값 제거, 중복 제거(처음 순서 유지). */
    fun distinct(rawValues: List<String>): List<String> =
        rawValues.map { it.trim() }.filter { it.isNotEmpty() }.distinct()

    /** GTIN·LOT 으로 해석되는 바코드가 하나라도 있는가 — 추가 스캔 패스가 필요한지 판단한다. */
    fun hasUsefulSignal(rawValues: List<String>): Boolean =
        distinct(rawValues).any { parse(it).isUseful }

    /** 유효 후보(GTIN·LOT 으로 해석되는 원문)만 중복 없이. */
    fun usefulCandidates(rawValues: List<String>): List<String> =
        distinct(rawValues).filter { parse(it).isUseful }

    /** 대표 바코드 1건: LOT 있는 것 → GTIN 있는 것 → 나머지 첫 값. */
    fun choosePrimary(rawValues: List<String>): String? {
        val unique = distinct(rawValues)
        if (unique.isEmpty()) return null
        return unique.firstOrNull { parse(it).lot != null }
            ?: unique.firstOrNull { parse(it).gtin != null }
            ?: unique.first()
    }
}
