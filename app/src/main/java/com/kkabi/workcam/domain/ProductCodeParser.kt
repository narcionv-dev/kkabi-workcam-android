package com.kkabi.workcam.domain

/**
 * 제품 코드(품번·모델코드) 파서 — 순수 정규식(Android 의존 없음).
 *
 * 사진 OCR 텍스트에서 안경테 품번·모델코드로 보이는 후보를 뽑아 제안 칩으로 보여 준다.
 * 예: RB5154, TF5401-F, GG0061O, 49□21-145
 *
 * 규칙:
 * - 영문 대문자·숫자·하이픈으로 이루어진 4~20자 토큰, 영문 ≥ 1자 + 숫자 ≥ 2자.
 * - 크기 표기(49□21-145)는 별도 패턴으로 인식해 `□` 와 `-` 를 표준화한다.
 * - 날짜(2026-12-20)·순수 숫자·영문 단어(BURBERRY)는 후보에서 제외한다.
 * - 사용자가 직접 입력한 코드는 [sanitizeInput] 으로 앞뒤 공백 제거·대문자 통일한다.
 */
object ProductCodeParser {

    const val MAX_CANDIDATES = 6
    const val MAX_INPUT_LENGTH = 24

    private val boxVariants = charArrayOf('□', 'ㅁ', '口', '回', '▢', '▣', '⬜')
    private val dashVariants = charArrayOf('–', '—', '−', '‐', '‑', '~')

    /** 49□21-145 같은 안경 크기 표기. */
    private val sizeSpecRegex = Regex(
        "(?<![A-Z0-9])(\\d{2})\\s*□\\s*(\\d{2})\\s*-\\s*(\\d{2,3})(?![A-Z0-9])"
    )

    /** 영문·숫자·하이픈 토큰(하이픈으로 나뉜 세그먼트 연결 허용). */
    private val codeTokenRegex = Regex("(?<![A-Z0-9-])([A-Z0-9]+(?:-[A-Z0-9]+)*)(?![A-Z0-9-])")

    /** OCR 원문 정규화: 대문자·특수 박스/대시 통일·공백 정리. */
    fun normalizeText(raw: String): String {
        var text = raw.uppercase()
        boxVariants.forEach { variant -> text = text.replace(variant, '□') }
        dashVariants.forEach { variant -> text = text.replace(variant, '-') }
        return text
    }

    /** 사용자가 입력한 제품 코드 정리 — 앞뒤 공백 제거·대문자·연속 공백 제거. 빈 값이면 null. */
    fun sanitizeInput(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        val normalized = trimmed.uppercase().replace(Regex("\\s+"), " ")
        return normalized.take(MAX_INPUT_LENGTH)
    }

    /** 검색어와 제품 코드 일치 여부(대소문자·공백 무시, 부분 일치). 검색어가 비면 항상 true. */
    fun matches(code: String?, query: String): Boolean {
        val q = query.uppercase().replace(Regex("\\s+"), "")
        if (q.isEmpty()) return true
        val c = code?.uppercase()?.replace(Regex("\\s+"), "") ?: return false
        return c.contains(q)
    }

    /**
     * OCR 텍스트에서 제품 코드 후보를 추출한다. 나타난 순서대로 중복 제거해 최대 [limit]개.
     * 테스트·호출부 모두 순수 JVM 에서 동작한다.
     */
    fun extractCandidates(rawText: String, limit: Int = MAX_CANDIDATES): List<String> {
        if (rawText.isBlank() || limit <= 0) return emptyList()
        val text = normalizeText(rawText)
        val found = ArrayList<Pair<Int, String>>()

        sizeSpecRegex.findAll(text).forEach { match ->
            val size = "${match.groupValues[1]}□${match.groupValues[2]}-${match.groupValues[3]}"
            found += match.range.first to size
        }

        codeTokenRegex.findAll(text).forEach { match ->
            val token = match.groupValues[1]
            if (looksLikeProductCode(token)) {
                found += match.range.first to token
            }
        }

        return found
            .sortedBy { it.first }
            .map { it.second }
            .distinct()
            .take(limit)
    }

    private fun looksLikeProductCode(token: String): Boolean {
        if (token.length !in 4..20) return false
        if (token.startsWith('-') || token.endsWith('-') || token.contains("--")) return false
        val letters = token.count { it in 'A'..'Z' }
        val digits = token.count { it in '0'..'9' }
        if (letters < 1 || digits < 2) return false
        // 날짜·전화번호처럼 숫자 세그먼트만 이어지는 토큰 제외.
        val segments = token.split('-')
        val hasLetterSegment = segments.any { seg -> seg.any { it in 'A'..'Z' } && seg.any { it in '0'..'9' } }
        return hasLetterSegment
    }
}
