package com.kkabi.workcam.domain

import java.text.Normalizer

/**
 * GTIN 파서 — 순수 Kotlin(Android 의존 없음).
 *
 * - GS1 `(01)` 라벨이 붙은 값, 또는 14자리 GTIN / EAN-13(13자리) / UPC-A(12자리)를 찾는다.
 * - EAN-13 은 앞에 0, UPC-A 는 앞에 00 을 붙여 14자리 GTIN 으로 정규화한다.
 * - GS1 mod-10 체크디짓을 검증해 통과한 값만 돌려준다.
 */
object GtinParser {

    const val GTIN_LENGTH = 14
    const val MAX_CANDIDATES = 3

    private val labeled01Regex = Regex("\\(\\s*01\\s*\\)\\s*[:：]?\\s*([0-9|OoIl][0-9|OoIl \\t\\r\\n-]{9,24})")
    private val rawGs1PrefixRegex = Regex("(?<![A-Z0-9])01([0-9]{14})")
    private val plainCandidateRegex = Regex("(?<![A-Z0-9])([0-9]{12,14})(?![A-Z0-9])")
    private val lotLabelSpanRegex = Regex(
        "(?:LOT\\s*\\(\\s*10\\s*\\)|LOT\\s*NO\\.?|LOT|로트\\s*번호|로트|\\(\\s*10\\s*\\))\\s*[:：\\-]?\\s*[A-Z0-9|][A-Z0-9| \\t\\r\\n-]{2,40}",
        RegexOption.IGNORE_CASE
    )

    /**
     * 입력값을 14자리 GTIN 으로 정규화하고 체크디짓을 검증한다.
     * 12자리(UPC-A), 13자리(EAN-13), 14자리 GTIN 만 허용하며 유효하지 않으면 null.
     */
    fun normalize(raw: String?): String? {
        val text = raw?.let { Normalizer.normalize(it, Normalizer.Form.NFKC) } ?: return null
        val digits = text.filter { it in '0'..'9' }
        val gtin14 = when (digits.length) {
            14 -> digits
            13 -> "0$digits"
            12 -> "00$digits"
            else -> return null
        }
        return gtin14.takeIf { isValidCheckDigit(it) }
    }

    /** 14자리 GTIN 의 GS1 mod-10 체크디짓 검증. */
    fun isValidCheckDigit(gtin: String): Boolean {
        if (gtin.length != GTIN_LENGTH || gtin.any { it !in '0'..'9' }) return false
        var sum = 0
        for (i in 0 until GTIN_LENGTH - 1) {
            val digit = gtin[i] - '0'
            sum += if (i % 2 == 0) digit * 3 else digit
        }
        val expected = (10 - sum % 10) % 10
        return expected == (gtin[GTIN_LENGTH - 1] - '0')
    }

    /**
     * OCR 텍스트에서 유효한 GTIN 을 뽑는다. `(01)` 라벨이 붙은 값 → GS1 원문 접두 `01` →
     * 라벨 없는 12~14자리 숫자 순으로, 중복 없이 최대 [limit]개.
     */
    fun extract(rawText: String, limit: Int = MAX_CANDIDATES): List<String> {
        if (rawText.isBlank() || limit <= 0) return emptyList()
        val text = Normalizer.normalize(rawText, Normalizer.Form.NFKC).uppercase()
        val result = ArrayList<String>()

        fun add(value: String?) {
            if (value != null && result.none { it == value }) result += value
        }

        // (10)/LOT 라벨 뒤의 LOT 값은 GTIN 후보에서 제외하기 위해 마스킹한다.
        val masked = StringBuilder(text)
        lotLabelSpanRegex.findAll(text).forEach { match ->
            val end = minOf(match.range.last + 1, masked.length)
            for (i in match.range.first until end) masked.setCharAt(i, ' ')
        }

        labeled01Regex.findAll(masked.toString()).forEach { match ->
            val digits = match.groupValues[1]
                .replace("O", "0").replace("o", "0")
                .replace("I", "1").replace("l", "1").replace("|", "1")
                .filter { it in '0'..'9' }
            add(normalize(digits))
        }

        val maskedText = masked.toString()
        rawGs1PrefixRegex.findAll(maskedText).forEach { match ->
            add(normalize(match.groupValues[1]))
        }

        plainCandidateRegex.findAll(maskedText).forEach { match ->
            add(normalize(match.groupValues[1]))
        }

        return result.take(limit)
    }
}
