package com.kkabi.workcam.domain

import com.kkabi.workcam.data.FilingFolderEntity

/**
 * 폴더 자동 분류 규칙 — 순수 Kotlin(Android 의존 없음).
 *
 * 사진에서 읽은 OCR 텍스트(한글+영문)와 각 폴더의 자동 분류 키워드를 비교해
 * 가장 잘 맞는 폴더 1순위를 추천한다.
 *
 * - 키워드는 쉼표(`,` `，` `、`)·세미콜론·줄바꿈으로 구분하고 앞뒤 공백을 정리한다.
 * - 대소문자·공백을 무시한다(예: `거래 명세서` 키워드는 `거래명세서`·`거 래 명 세 서` 모두와 일치).
 * - 한글 키워드는 조사가 붙어도 찾을 수 있게 부분 문자열로, 영문/숫자 키워드는
 *   다른 영단어 안에 우연히 들어간 경우(`RB` ⊂ `BURBERRY`)를 피하도록 글자 경계를 본다.
 *   영문 키워드 매칭은 세 단계다:
 *   1) 단어 일치 — 키워드가 단어로 나타남(하이픈·공백·구두점 변형 무시: `RAY-BAN` = `RAYBAN` = `ray ban`,
 *      `RB` 는 `RB5154` 처럼 숫자와 붙은 품번도 일치).
 *   2) 접두사 일치 — 4자 이상 키워드가 더 긴 영단어의 앞부분(`FRAME` → `FRAMES`, `TRANSITION` → `TRANSITIONS`).
 *   3) 부분 일치 — 5자 이상 키워드가 다른 글자에 붙어 있어도 토큰 안에 나타남(`NULUX` ⊂ `HOYANULUX`).
 * - 여러 키워드가 맞으면 점수(맞은 키워드 길이 합 + 맞은 키워드 수)가 가장 높은 폴더를 고르고,
 *   동점이면 맞은 키워드 수 → 가장 긴 키워드 순으로 고른 뒤 폴더 순서를 따른다.
 */
data class FolderSuggestion(
    val folder: FilingFolderEntity,
    val matchedKeywords: List<String>,
    val score: Int
)

object FolderAutoClassifier {

    const val MAX_KEYWORDS_LENGTH = 500
    const val MAX_KEYWORD_LENGTH = 20
    const val MAX_KEYWORD_COUNT = 40

    /** 접두사 일치(더 긴 영단어의 앞부분)를 허용하는 최소 키워드 길이. 짧은 약어(ADD·AX 등)의 오매칭을 막는다. */
    private const val PREFIX_MIN_LENGTH = 4

    /** 부분 일치(다른 글자에 붙은 토큰 내부)를 허용하는 최소 키워드 길이. 짧은 약어(RB ⊂ BURBERRY) 오매칭을 막는다. */
    private const val PARTIAL_MIN_LENGTH = 5

    /** 영문 키워드 글자 사이에 들어올 수 있는 구두점·공백(OCR 변형 허용: RAY-BAN / RAY BAN / RAYBAN). */
    private const val ASCII_SEPARATOR_PATTERN = "[\\s\\-_\\u0026./·]*"

    private val keywordSeparators = Regex("[,，、;；\\n\\r]+")
    private val whitespace = Regex("\\s+")
    private val hangulRegex = Regex("[가-힣ㄱ-ㅎㅏ-ㅣ]")

    /** 쉼표 등으로 구분된 키워드 입력을 정리(공백 정리·중복 제거·순서 유지)해 목록으로 만든다. */
    fun parseKeywords(raw: String): List<String> {
        if (raw.isBlank()) return emptyList()
        val seen = HashSet<String>()
        val result = ArrayList<String>()
        raw.split(keywordSeparators).forEach { part ->
            val trimmed = part.trim().replace(whitespace, " ")
            if (trimmed.isEmpty()) return@forEach
            val clipped = trimmed.take(MAX_KEYWORD_LENGTH).trim()
            if (clipped.isEmpty()) return@forEach
            val key = clipped.uppercase().replace(whitespace, "")
            if (seen.add(key)) {
                result += clipped
            }
        }
        return result
    }

    /** 폴더에 저장할 키워드 원문을 정규화한다(쉼표+공백 구분). */
    fun normalizeKeywords(raw: String): String = parseKeywords(raw).joinToString(", ")

    /** 키워드 입력 검증. 문제가 없으면 null, 있으면 사용자에게 보여줄 메시지. 비어 있는 것은 허용. */
    fun validateKeywords(raw: String): String? {
        if (raw.isBlank()) return null
        if (raw.trim().length > MAX_KEYWORDS_LENGTH) {
            return "자동 분류 키워드는 ${MAX_KEYWORDS_LENGTH}자 이하로 입력해 주세요."
        }
        val parts = raw.split(keywordSeparators).map { it.trim().replace(whitespace, " ") }.filter { it.isNotEmpty() }
        if (parts.any { it.length > MAX_KEYWORD_LENGTH }) {
            return "키워드 하나는 ${MAX_KEYWORD_LENGTH}자 이하로 입력해 주세요."
        }
        val distinctCount = parts.map { it.uppercase().replace(whitespace, "") }.distinct().size
        if (distinctCount > MAX_KEYWORD_COUNT) {
            return "키워드는 최대 ${MAX_KEYWORD_COUNT}개까지 넣을 수 있습니다."
        }
        return null
    }

    /**
     * OCR 텍스트 한 벌(또는 여러 장의 텍스트를 이어 붙인 것)에서 가장 잘 맞는 폴더를 고른다.
     * 맞는 키워드가 하나도 없으면 null.
     */
    fun classify(text: String, folders: List<FilingFolderEntity>): FolderSuggestion? {
        val normalizedText = normalizeText(text)
        if (normalizedText.isBlank()) return null
        val compactText = normalizedText.replace(" ", "")

        val candidates = folders.mapNotNull { folder ->
            val keywords = parseKeywords(folder.keywords)
            if (keywords.isEmpty()) return@mapNotNull null
            val matched = keywords.filter { keyword ->
                matches(normalizedText, compactText, keyword)
            }
            if (matched.isEmpty()) return@mapNotNull null
            val score = matched.sumOf { keywordWeight(it) }
            FolderSuggestion(folder = folder, matchedKeywords = matched, score = score)
        }
        if (candidates.isEmpty()) return null

        return candidates.sortedWith(
            compareByDescending<FolderSuggestion> { it.score }
                .thenByDescending { it.matchedKeywords.size }
                .thenByDescending { suggestion ->
                    suggestion.matchedKeywords.maxOf { it.replace(" ", "").length }
                }
        ).first()
    }

    /** 여러 장의 OCR 텍스트를 합쳐 분류한다(연속 촬영 묶음 추천용). */
    fun classify(texts: List<String>, folders: List<FilingFolderEntity>): FolderSuggestion? =
        classify(texts.filter { it.isNotBlank() }.joinToString("\n"), folders)

    private fun normalizeText(raw: String): String =
        raw.uppercase().replace(whitespace, " ").trim()

    private fun keywordWeight(keyword: String): Int =
        keyword.replace(" ", "").length + 1

    private fun matches(normalizedText: String, compactText: String, keyword: String): Boolean {
        val normalizedKeyword = normalizeText(keyword)
        if (normalizedKeyword.isEmpty()) return false
        val compactKeyword = normalizedKeyword.replace(" ", "")
        if (compactKeyword.isEmpty()) return false

        // 한글이 섞인 키워드는 조사·띄어쓰기 변형을 모두 잡도록 공백을 뺀 부분 문자열로 찾는다.
        if (hangulRegex.containsMatchIn(normalizedKeyword)) {
            return compactText.contains(compactKeyword)
        }

        // 영문·숫자 키워드는 구두점·공백 변형을 흡수한 알파벳/숫자 본문으로 비교한다.
        // (RAY-BAN → RAYBAN 으로 RAY-BAN·RAY BAN·RAYBAN 모두 일치, B&L → BL)
        val alnum = normalizedKeyword.filter { it in 'A'..'Z' || it in '0'..'9' }
        if (alnum.isEmpty()) return false
        val body = alnum.map { Regex.escape(it.toString()) }.joinToString(ASCII_SEPARATOR_PATTERN)
        val startsWithLetter = alnum.first().isLetter()
        val endsWithLetter = alnum.last().isLetter()
        // 영문 약어는 다른 영단어 안에 우연히 들어간 경우를 막기 위해 글자 경계를 본다.
        // 숫자와 붙은 품번은 허용: RB → RB5154, GG → GG0061O, AX → AX180
        val left = if (startsWithLetter) "(?<![A-Z])" else "(?<![A-Z0-9])"
        val right = if (endsWithLetter) "(?![A-Z])" else "(?![A-Z0-9])"

        // 1) 단어 일치
        if (Regex(left + body + right).containsMatchIn(normalizedText)) return true

        // 2) 접두사 일치 — 4자 이상 키워드가 더 긴 영단어의 앞부분이면 일치(FRAME → FRAMES, TRANSITION → TRANSITIONS)
        if (alnum.length >= PREFIX_MIN_LENGTH && startsWithLetter &&
            Regex(left + body + "[A-Z]+").containsMatchIn(normalizedText)
        ) {
            return true
        }

        // 3) 부분 일치 — 5자 이상 키워드가 다른 글자에 붙어 있어도 토큰 안에 나타나면 일치(NULUX ⊂ HOYANULUX)
        if (alnum.length >= PARTIAL_MIN_LENGTH &&
            Regex(body).containsMatchIn(normalizedText)
        ) {
            return true
        }
        return false
    }
}
