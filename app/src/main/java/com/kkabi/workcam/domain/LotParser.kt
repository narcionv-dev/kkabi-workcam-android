package com.kkabi.workcam.domain

import java.text.Normalizer

/**
 * LOT(로트 번호) 파서 — 순수 Kotlin(Android 의존 없음).
 *
 * 콘택트렌즈 박스에 인쇄된 LOT 는 제품 코드([ProductCodeParser])와 완전히 별개의 데이터다.
 * 사진 OCR 원문에서 다음 형태를 모두 후보로 뽑는다.
 * - `(10) 499938200010220175` (GS1 AI 10)
 * - `LOT 499938200010220175`, `로트 499938200010220175`
 * - `LOT(10): L007MGZ2HM`, `LOT: L007MGZ2HM`
 * - 표기 없는 숫자 LOT 후보: `255055017000120929`, `305540700720080657`
 * - 표기 없는 영문+숫자 LOT 후보: `L007MGZ2HM`
 *
 * 규칙:
 * - 숫자만으로 된 LOT 는 14~20자리를 허용한다(기존 OCR 의 "순수 숫자 제외" 규칙을 적용하지 않는다).
 * - 영문+숫자 혼합 LOT 를 허용한다.
 * - 공백·줄바꿈을 제거하고 영문은 대문자로 통일하며 저장 길이는 최대 32자다.
 * - LT 표기(라벨) 뒤의 값에 줄바꿈·공백이 끼어 있어도 이어 붙인다.
 * - 흔한 OCR 오인식(`(1O)`/`[10]` 같은 표기, 숫자 LOT 안의 O/I/L 등)을 보정한다.
 */
object LotParser {

    const val MAX_LOT_LENGTH = 32
    const val MIN_NUMERIC_LENGTH = 14
    const val MAX_NUMERIC_LENGTH = 20
    const val MAX_CANDIDATES = 5

    private const val MIN_LABELED_LENGTH = 4
    private const val MIN_UNLABELED_ALNUM_LENGTH = 10
    private const val MIN_UNLABELED_ALNUM_DIGITS = 4

    private const val CONFUSABLE_MIN_LENGTH = 12

    /** 라벨 뒤 LOT 값을 읽을 때 다른 항목 이름이 나오면 거기서 멈춘다. */
    private val stopWords = listOf(
        "EXP", "EXPIRY", "EXPIRES", "MFD", "MFG", "MADE", "GTIN", "DATE",
        "LOT", "로트", "제조", "유효", "사용기한", "소비기한", "수량", "QTY",
        "REF", "PWR", "SPH", "CYL", "AXIS", "DIA", "BC", "GTIN"
    )

    private val labelRegex = Regex(
        "(?:LOT\\s*\\(\\s*10\\s*\\)|LOT\\s*NO\\.?|LOT|로트\\s*번호|로트|L/N|\\(\\s*10\\s*\\))\\s*[:：\\-]?",
        RegexOption.IGNORE_CASE
    )

    private val gtin01SpanRegex = Regex(
        "\\(\\s*01\\s*\\)\\s*[:：]?\\s*[0-9|OoIl][0-9|OoIl \\t\\r\\n-]{9,24}"
    )

    /** GS1 날짜 AI `(11)` MFD · `(17)` EXP — 6자리 날짜는 LOT 가 아니므로 가려 낸다. */
    private val aiDateSpanRegex = Regex(
        "\\(\\s*(?:11|17)\\s*\\)\\s*[:：]?\\s*[0-9]{6}(?![0-9])"
    )

    /** GS1 `(8014)` 사내 코드(예: `733905C1DZ` · `733905Z1G6`) — LOT 가 아니므로 가려 낸다. */
    private val ai8014SpanRegex = Regex(
        "\\(\\s*8014\\s*\\)\\s*[:：]?\\s*[A-Z0-9|]{1,40}"
    )

    private val tokenRegex = Regex("[A-Z0-9|]+")

    /**
     * Alcon `WATER CLUB By Alcon` 홀로그램 스티커 문맥과 그 안의 8자리 영숫자 코드(예: `A3Y2B5X5`).
     * 스티커 코드는 멤버십 코드이지 LOT 가 아니므로, 문맥이 보이면 LOT 후보에서 가려 낸다.
     */
    private val waterClubContextRegex = Regex("WATER\\s*CLUB|BY\\s*ALCON", RegexOption.IGNORE_CASE)
    private val waterClubStickerCodeRegex = Regex("(?<![A-Z0-9])A[0-9A-Z]{7}(?![A-Z0-9])")

    /**
     * OCR 원문 정규화: 유니코드 호환 정규화(전각 숫자·영문 → 반각), 대문자 통일,
     * 보이지 않는 문자 제거, `(1O)`·`[10]` 같은 라벨 오인식 보정.
     */
    fun normalizeText(raw: String): String {
        if (raw.isEmpty()) return ""
        var text = Normalizer.normalize(raw, Normalizer.Form.NFKC)
        text = text.uppercase()
        text = text.replace("\u200B", "")
            .replace("\u200C", "")
            .replace("\u200D", "")
            .replace("\uFEFF", "")
        // OCR 이 (10) 을 (1O)/(I0)/(L0)/[10]/{10} 등으로 잘못 읽은 경우 보정
        text = text.replace(
            Regex("[(\\[{【]\\s*(?:10|1O|IO|I0|LO|L0)\\s*[)\\]}】]"),
            "(10)"
        )
        return text
    }

    /** 사용자가 직접 입력한 LOT 정리 — 공백·기호 제거, 영문 대문자, 최대 32자. 빈 값이면 null. */
    fun sanitizeInput(raw: String?): String? {
        val trimmed = raw?.let { Normalizer.normalize(it, Normalizer.Form.NFKC) }?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        val cleaned = trimmed.uppercase()
            .filter { it in 'A'..'Z' || it in '0'..'9' }
            .take(MAX_LOT_LENGTH)
        return cleaned.takeIf { it.length >= MIN_LABELED_LENGTH && it.any { ch -> ch in '0'..'9' } }
    }

    /** 검색어와 LOT 일치(대소문자·공백·`LOT=` 접두사 무시, 부분 일치). 검색어가 비면 항상 true. */
    fun matches(lot: String?, query: String): Boolean {
        val q = query.uppercase()
            .replace(Regex("^(?:LOT|로트)\\s*[:=]?\\s*"), "")
            .filter { it in 'A'..'Z' || it in '0'..'9' }
        if (q.isEmpty()) return true
        val value = lot?.uppercase()?.filter { it in 'A'..'Z' || it in '0'..'9' } ?: return false
        return value.contains(q)
    }

    /**
     * OCR 텍스트에서 LOT 후보를 추출한다. 라벨(`(10)`, `LOT`, `로트`)이 붙은 후보가 우선이며,
     * 그다음 표기 없는 숫자/영문+숫자 후보를 등장 순서대로 중복 없이 돌려준다.
     */
    fun extractCandidates(rawText: String, limit: Int = MAX_CANDIDATES): List<String> {
        if (rawText.isBlank() || limit <= 0) return emptyList()
        var text = normalizeText(rawText)
        // Alcon WATER CLUB 스티커(홀로그램)의 8자리 코드는 LOT 가 아니므로 먼저 가린다.
        if (waterClubContextRegex.containsMatchIn(text)) {
            val stickerMasked = StringBuilder(text)
            waterClubStickerCodeRegex.findAll(text).forEach { match ->
                for (i in match.range.first..match.range.last) stickerMasked.setCharAt(i, ' ')
            }
            text = stickerMasked.toString()
        }
        val masked = StringBuilder(text)

        val found = ArrayList<String>()
        fun add(value: String?) {
            if (value.isNullOrEmpty()) return
            if (found.none { it == value }) found += value
        }

        // 1) 라벨이 붙은 LOT — 라벨과 값을 먼저 찾고, 그 구간을 마스킹해 중복 추출을 막는다.
        labelRegex.findAll(text).forEach { match ->
            val searchFrom = match.range.last + 1
            if (searchFrom >= text.length) return@forEach
            // 이미 앞 라벨이 먹은 구간이면 건너뛴다.
            if (match.range.first > 0 && masked[match.range.first] == ' ') return@forEach
            val labeled = readLabeledValue(text, searchFrom)
            if (labeled != null) {
                add(labeled.first)
                val end = minOf(labeled.second, masked.length)
                for (i in match.range.first until end) masked.setCharAt(i, ' ')
            }
        }

        // 2) (01) GTIN · (11)/(17) 날짜 · (8014) 사내 코드 값은 LOT 후보에서 제외한다
        //    (GTIN·EXP 는 [GtinParser]/[Gs1Parser] 가 따로 읽는다).
        gtin01SpanRegex.findAll(text).forEach { match ->
            val end = minOf(match.range.last + 1, masked.length)
            for (i in match.range.first until end) masked.setCharAt(i, ' ')
        }
        aiDateSpanRegex.findAll(text).forEach { match ->
            val end = minOf(match.range.last + 1, masked.length)
            for (i in match.range.first until end) masked.setCharAt(i, ' ')
        }
        ai8014SpanRegex.findAll(text).forEach { match ->
            val end = minOf(match.range.last + 1, masked.length)
            for (i in match.range.first until end) masked.setCharAt(i, ' ')
        }

        // 3) 라벨 없는 후보 — 숫자 14~20자리(줄바꿈·공백으로 나뉜 숫자도 이어 붙임),
        //    또는 영문+숫자 혼합(10~32자, 숫자 4개 이상).
        extractUnlabeled(masked.toString()).forEach { add(it) }

        return found.take(limit)
    }

    /** 가장 먼저 나온 LOT 후보 1순위. */
    fun extractBest(rawText: String): String? = extractCandidates(rawText, 1).firstOrNull()

    /**
     * 라벨 뒤의 LOT 값을 읽는다. 값은 한 토큰이거나 공백·줄바꿈으로 나뉜 토큰일 수 있다.
     * 예: `LOT\n4999 3820 0010 2201 75` → `499938200010220175`
     * @return (정리된 LOT, 값이 끝난 위치) 또는 null
     */
    private fun readLabeledValue(text: String, start: Int): Pair<String, Int>? {
        var i = start
        while (i < text.length && (text[i].isWhitespace() || text[i] in ":：-—–")) i++
        if (i >= text.length) return null

        val sb = StringBuilder()
        var end = i
        while (i < text.length && sb.length < MAX_LOT_LENGTH + 8) {
            val ch = text[i]
            if (ch.isLetterOrDigit() || ch == '|') {
                sb.append(ch)
                i++
                end = i
                continue
            }
            if (ch == '-') {
                // 숫자 LOT 사이의 하이픈은 구분 기호로 보고 이어 붙인다.
                if (sb.isNotEmpty() && i + 1 < text.length && text[i + 1].isDigit() && isMostlyDigits(sb)) {
                    i++
                    continue
                }
                break
            }
            if (ch.isWhitespace()) {
                var j = i
                while (j < text.length && text[j].isWhitespace()) j++
                if (j >= text.length) break
                val next = text[j]
                if (!(next.isLetterOrDigit() || next == '|')) break
                val rest = text.substring(j)
                if (startsWithStopWord(rest)) break
                if (looksLikeDateAt(text, j)) break
                val runEnd = findTokenEnd(text, j)
                val nextToken = text.substring(j, runEnd)
                // 다음 토큰은 숫자를 포함해야 이어 붙일 가치가 있다(예: EXP, BOX 같은 단어 배제).
                if (nextToken.none { it.isDigit() }) break
                val combinedLen = sb.length + nextToken.length
                if (combinedLen > MAX_LOT_LENGTH) break
                // 숫자 LOT 가 14~20자리 범위를 넘어가면 더 이어 붙이지 않는다.
                if (isDigitsOnly(sb) && nextToken.all { it.isDigit() } &&
                    combinedLen > MAX_NUMERIC_LENGTH
                ) break
                // 숫자 LOT 가 이미 20자리로 꽉 찼으면 멈춘다.
                if (isDigitsOnly(sb) && sb.length >= MAX_NUMERIC_LENGTH) break
                i = j
                continue
            }
            break
        }

        val rawCandidate = sb.toString()
        if (rawCandidate.isEmpty()) return null
        val corrected = correctOcrConfusions(rawCandidate)
        val cleaned = cleanAlnum(corrected) ?: return null
        if (!isValidLabeledLot(cleaned)) return null
        return cleaned to end
    }

    /** 라벨 없는 후보를 토큰 단위로 훑는다. */
    private fun extractUnlabeled(text: String): List<String> {
        val result = ArrayList<String>()
        var pendingDigits = StringBuilder()
        var pendingEnd = -1

        fun flushPending() {
            val value = pendingDigits.toString()
            if (value.length in MIN_NUMERIC_LENGTH..MAX_NUMERIC_LENGTH) {
                if (result.none { it == value }) result += value
            }
            pendingDigits = StringBuilder()
            pendingEnd = -1
        }

        for (match in tokenRegex.findAll(text)) {
            val rawToken = match.value
            val tokenStart = match.range.first
            val tokenEnd = match.range.last + 1

            // 앞 토큰과의 사이가 공백뿐이면 이어 붙일 수 있는지 판단한다.
            val gap = if (pendingEnd >= 0) text.substring(pendingEnd, tokenStart) else ""
            val gapIsWhitespace = gap.all { it.isWhitespace() }

            val corrected = correctOcrConfusions(rawToken)
            val cleaned = cleanAlnum(corrected)
            if (cleaned == null) {
                flushPending()
                continue
            }
            if (isDigitsOnly(cleaned)) {
                if (pendingDigits.isNotEmpty() && !gapIsWhitespace) flushPending()
                if (pendingDigits.isNotEmpty()) {
                    val combinedLen = pendingDigits.length + cleaned.length
                    if (combinedLen > MAX_NUMERIC_LENGTH) {
                        flushPending()
                    }
                }
                pendingDigits.append(cleaned)
                pendingEnd = tokenEnd
                if (pendingDigits.length >= MAX_NUMERIC_LENGTH) {
                    flushPending()
                }
            } else {
                flushPending()
                if (isValidUnlabeledAlnum(cleaned)) {
                    if (result.none { it == cleaned }) result += cleaned
                }
            }
        }
        flushPending()
        return result
    }

    private fun findTokenEnd(text: String, start: Int): Int {
        var i = start
        while (i < text.length && (text[i].isLetterOrDigit() || text[i] == '|')) i++
        return i
    }

    private fun startsWithStopWord(rest: String): Boolean {
        val token = rest.takeWhile { it.isLetterOrDigit() }.uppercase()
        if (token.isEmpty()) {
            // `(01)`, `(17)` 같은 다음 AI 가 바로 오면 멈춘다.
            return rest.startsWith("(")
        }
        return stopWords.any { token == it } || rest.startsWith("(")
    }

    private fun looksLikeDateAt(text: String, start: Int): Boolean {
        // 4자리 연도 뒤에 - / . 이 오면 날짜로 본다.
        if (start + 5 <= text.length &&
            text.substring(start, start + 4).all { it.isDigit() } &&
            text[start + 4] in "-./"
        ) return true
        return false
    }

    private fun isMostlyDigits(sb: CharSequence): Boolean {
        val digits = sb.count { it.isDigit() }
        return digits >= sb.length - 2 && digits >= 2
    }

    private fun isDigitsOnly(sb: CharSequence): Boolean =
        sb.isNotEmpty() && sb.all { it.isDigit() }

    /**
     * OCR 오인식 보정.
     * - 숫자 위주의 긴 토큰(12자 이상, 숫자+O/I/L/| 만으로 구성)이면 O→0, I/L/|→1 로 바꾼다.
     *   예: `4999382OOO1O22O175` → `499938200010220175`
     * - 전각 문자는 [normalizeText] 에서 이미 반각으로 바뀌었다.
     */
    private fun correctOcrConfusions(token: String): String {
        if (token.length < CONFUSABLE_MIN_LENGTH) return token
        val hasNonDigit = token.any { it !in '0'..'9' }
        if (!hasNonDigit) return token
        val allConfusable = token.all { it in '0'..'9' || it == 'O' || it == 'I' || it == 'L' || it == '|' }
        if (!allConfusable) return token
        val digits = token.count { it in '0'..'9' }
        if (digits < CONFUSABLE_MIN_LENGTH - 2) return token
        return buildString(token.length) {
            token.forEach { ch ->
                append(
                    when (ch) {
                        'O' -> '0'
                        'I', 'L', '|' -> '1'
                        else -> ch
                    }
                )
            }
        }
    }

    private fun cleanAlnum(value: String): String? {
        val cleaned = value.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }
        if (cleaned.isEmpty()) return null
        return cleaned.take(MAX_LOT_LENGTH + 4)
    }

    private fun isValidLabeledLot(value: String): Boolean {
        if (value.length !in MIN_LABELED_LENGTH..MAX_LOT_LENGTH) return false
        val digits = value.count { it in '0'..'9' }
        if (digits < 2) return false
        if (isDigitsOnly(value)) {
            return value.length in MIN_NUMERIC_LENGTH..MAX_NUMERIC_LENGTH
        }
        return true
    }

    private fun isValidUnlabeledAlnum(value: String): Boolean {
        if (value.length !in MIN_UNLABELED_ALNUM_LENGTH..MAX_LOT_LENGTH) return false
        val digits = value.count { it in '0'..'9' }
        val letters = value.count { it in 'A'..'Z' }
        return digits >= MIN_UNLABELED_ALNUM_DIGITS && letters >= 1
    }
}
