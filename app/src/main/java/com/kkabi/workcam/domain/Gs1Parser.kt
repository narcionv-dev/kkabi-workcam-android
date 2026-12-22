package com.kkabi.workcam.domain

import java.text.Normalizer
import java.time.YearMonth
import java.util.Locale

/** GS1 바코드/OCR 에서 읽은 값. expiry 는 `yyyy-MM-dd`, lot 은 정리된 대문자 값이다. */
data class Gs1Fields(
    val gtin: String? = null,
    val expiry: String? = null,
    val lot: String? = null,
    val raw: String = ""
) {
    val isEmpty: Boolean get() = gtin == null && expiry == null && lot == null
}

/**
 * GS1 AI(Application Identifier) 파서 — 순수 Kotlin(Android 의존 없음).
 *
 * 지원 AI:
 * - `(01)` GTIN (14자리 고정)
 * - `(17)` EXP — YYMMDD 6자리 고정 → `yyyy-MM-dd` 로 변환(일 00 은 그 달 마지막 날)
 * - `(10)` LOT — 가변 길이, 정리해 최대 32자
 *
 * 괄호 HRI 표기(`(01) 00190090435414 (17) 330131 (10) 255055017000120929`)와
 * 괄호 없는 DataMatrix/GS1-128 원문(`01001900904354141733013110255055017000120929`,
 * GS 구분자 `\u001D` 포함) 모두 처리한다.
 */
object Gs1Parser {

    private val aiMarkerRegex = Regex("\\(\\s*(\\d{2,4})\\s*\\)")
    private val groupSeparator = '\u001D'

    fun parse(raw: String?): Gs1Fields {
        val original = raw?.trim().orEmpty()
        if (original.isEmpty()) return Gs1Fields(raw = "")

        var text = Normalizer.normalize(original, Normalizer.Form.NFKC)
        // ML Kit/스캐너가 붙이는 심볼로지 식별자(]d2, ]C1, ]Q3 등) 제거
        text = text.replace(Regex("^\\][A-Za-z0-9]\\d"), "")
        text = text.replace(groupSeparator, '\n')
        // 괄호 HRI 가 아니라면 FNC1/GS 구분자를 유지한 채 공백만 정리한다.
        val hasParenthesizedAi = aiMarkerRegex.containsMatchIn(text)

        val gtin: String?
        val expiry: String?
        val lot: String?
        if (hasParenthesizedAi) {
            val found = parseParenthesized(text)
            gtin = found.first
            expiry = found.second
            lot = found.third
        } else {
            // EAN-13/UPC-A/GTIN-14 바코드 원문(숫자 12~14자리)은 그대로 GTIN 이다.
            val compactDigits = text.replace(Regex("[ \\t\\r\\n-]"), "")
            val plainGtin = if (compactDigits.length in 12..14 && compactDigits.all { it in '0'..'9' }) {
                GtinParser.normalize(compactDigits)
            } else {
                null
            }
            if (plainGtin != null) {
                gtin = plainGtin
                expiry = null
                lot = null
            } else {
                val found = parseRaw(text)
                gtin = found.first
                expiry = found.second
                lot = found.third
            }
        }
        return Gs1Fields(gtin = gtin, expiry = expiry, lot = lot, raw = original)
    }

    private fun parseParenthesized(text: String): Triple<String?, String?, String?> {
        val markers = aiMarkerRegex.findAll(text).toList()
        var gtin: String? = null
        var expiry: String? = null
        var lot: String? = null
        markers.forEachIndexed { index, marker ->
            val ai = marker.groupValues[1]
            val valueStart = marker.range.last + 1
            val valueEnd = if (index + 1 < markers.size) markers[index + 1].range.first else text.length
            val valueRaw = text.substring(valueStart, valueEnd)
            when (ai) {
                "01" -> {
                    val digits = valueRaw.replace(Regex("[ \\t\\r\\n-]"), "")
                        .filter { it in '0'..'9' }
                    if (gtin == null) gtin = GtinParser.normalize(digits)
                }
                "17" -> {
                    val digits = valueRaw.filter { it in '0'..'9' }
                    if (expiry == null) expiry = expiryFromAi17Digits(digits)
                }
                "10" -> {
                    if (lot == null) lot = extractLotValue(valueRaw)
                }
            }
        }
        return Triple(gtin, expiry, lot)
    }

    private fun parseRaw(text: String): Triple<String?, String?, String?> {
        // 원문(DataMatrix/GS1-128)은 공백·줄바꿈이 값 안에 없으므로 제거하고,
        // FNC1/GS 는 '\n' 로 남겨 가변 길이 AI(10)의 끝을 구분한다.
        val compact = text.replace("\n", "\n")
            .replace(Regex("[ \\t\\r]"), "")
        var i = 0
        var gtin: String? = null
        var expiry: String? = null
        var lot: String? = null
        while (i + 2 <= compact.length) {
            val c = compact[i]
            if (c == '\n' || c.isWhitespace()) {
                i++
                continue
            }
            // 4자리 AI 8014 (사내 코드) — GS/FNC1(줄바꿈)까지 가변 길이라 건너뛴다.
            if (compact.startsWith("8014", i)) {
                val skipEnd = compact.indexOf('\n', i + 4)
                i = if (skipEnd < 0) compact.length else skipEnd
                continue
            }
            val ai = compact.substring(i, i + 2)
            when (ai) {
                "01" -> {
                    if (i + 16 > compact.length) return Triple(gtin, expiry, lot)
                    val digits = compact.substring(i + 2, i + 16)
                    if (digits.any { it !in '0'..'9' }) return Triple(gtin, expiry, lot)
                    if (gtin == null) gtin = GtinParser.normalize(digits)
                    i += 16
                }
                "11" -> {
                    // (11) 제조일 YYMMDD — 6자리 고정, 해석하지 않고 건너뛴다.
                    if (i + 8 > compact.length) return Triple(gtin, expiry, lot)
                    val digits = compact.substring(i + 2, i + 8)
                    if (digits.any { it !in '0'..'9' }) return Triple(gtin, expiry, lot)
                    i += 8
                }
                "17" -> {
                    if (i + 8 > compact.length) return Triple(gtin, expiry, lot)
                    val digits = compact.substring(i + 2, i + 8)
                    if (digits.any { it !in '0'..'9' }) return Triple(gtin, expiry, lot)
                    if (expiry == null) expiry = expiryFromYyMmDd(digits)
                    i += 8
                }
                "10" -> {
                    val valueStart = i + 2
                    var valueEnd = compact.indexOf('\n', valueStart)
                    if (valueEnd < 0) valueEnd = compact.length
                    if (lot == null) lot = extractLotValue(compact.substring(valueStart, valueEnd))
                    i = valueEnd
                }
                else -> {
                    // 모르는 AI 를 만나면 더 이상 해석하지 않는다.
                    return Triple(gtin, expiry, lot)
                }
            }
        }
        return Triple(gtin, expiry, lot)
    }

    private fun extractLotValue(valueRaw: String): String? {
        val text = valueRaw.uppercase().trim()
        if (text.isEmpty()) return null
        // 다음 항목 이름(EXP 등)이 오면 그 앞까지만 취한다.
        val pieces = text.split(Regex("\\s+"))
        val sb = StringBuilder()
        for (piece in pieces) {
            val cleanedPiece = piece.filter { it in 'A'..'Z' || it in '0'..'9' }
            if (cleanedPiece.isEmpty()) continue
            if (sb.isNotEmpty() && isStopWord(cleanedPiece)) break
            sb.append(cleanedPiece)
            if (sb.length >= LotParser.MAX_LOT_LENGTH) break
        }
        val cleaned = sb.toString().take(LotParser.MAX_LOT_LENGTH)
        if (cleaned.length < 4 || cleaned.none { it in '0'..'9' }) return null
        return cleaned
    }

    private fun isStopWord(token: String): Boolean = token in setOf(
        "EXP", "EXPIRY", "EXPIRES", "MFD", "MFG", "GTIN", "LOT", "QTY", "DATE"
    )

    /**
     * GS1 `(17)` YYMMDD → `yyyy-MM-dd`.
     * GS1 세기 규칙(00~49 → 2000년대, 50~99 → 1900년대)을 따르며, 일 00 은 그 달 마지막 날로 본다.
     */
    fun expiryFromYyMmDd(yyMmDd: String?): String? {
        val digits = yyMmDd?.filter { it in '0'..'9' } ?: return null
        if (digits.length != 6) return null
        val yy = digits.substring(0, 2).toIntOrNull() ?: return null
        val mm = digits.substring(2, 4).toIntOrNull() ?: return null
        val dd = digits.substring(4, 6).toIntOrNull() ?: return null
        if (mm !in 1..12) return null
        val year = if (yy <= 49) 2000 + yy else 1900 + yy
        val yearMonth = YearMonth.of(year, mm)
        val maxDay = yearMonth.lengthOfMonth()
        val day = when {
            dd == 0 -> maxDay
            dd in 1..maxDay -> dd
            else -> return null
        }
        return String.format(Locale.ROOT, "%04d-%02d-%02d", year, mm, day)
    }

    /**
     * GS1 `(17)` 라벨 뒤 숫자를 해석한다. 바코드 원문은 YYMMDD(6자리)이고,
     * 인쇄된 HRI(`EXP (17): 2030-04-30`)처럼 yyyyMMdd(8자리)가 오기도 한다.
     */
    private fun expiryFromAi17Digits(digits: String): String? {
        if (digits.length >= 8 && digits.startsWith("20")) {
            val year = digits.substring(0, 4).toIntOrNull() ?: return null
            val month = digits.substring(4, 6).toIntOrNull() ?: return null
            val day = digits.substring(6, 8).toIntOrNull() ?: return null
            if (month !in 1..12) return null
            val maxDay = YearMonth.of(year, month).lengthOfMonth()
            val resolvedDay = when {
                day == 0 -> maxDay
                day in 1..maxDay -> day
                else -> return null
            }
            return String.format(Locale.ROOT, "%04d-%02d-%02d", year, month, resolvedDay)
        }
        return expiryFromYyMmDd(digits.takeIf { it.length >= 6 }?.take(6))
    }

    /**
     * OCR 텍스트에서 `(17)` EXP 또는 `EXP 2033-01-31` 같은 유효기한 표기를 찾는다.
     * 우선순위: `(17)` 라벨 → EXP/사용기한 + yyyy-MM-dd(또는 yyyy.MM.dd / yyyy/MM/dd).
     */
    fun extractExpiryFromText(rawText: String): String? {
        if (rawText.isBlank()) return null
        val text = Normalizer.normalize(rawText, Normalizer.Form.NFKC).uppercase()

        val ai17 = Regex("\\(\\s*17\\s*\\)\\s*[:：]?\\s*([0-9 \\t\\r\\n./-]{6,14})").find(text)
        if (ai17 != null) {
            val digits = ai17.groupValues[1].filter { it in '0'..'9' }
            expiryFromAi17Digits(digits)?.let { return it }
        }

        val ymd = Regex(
            "(?:EXP(?:IRY|IRES)?|USE\\s*BY|유효기한|유효기간|사용기한|소비기한)\\s*[:.]?\\s*" +
                "(20\\d{2})\\s*[.\\-/]\\s*(\\d{1,2})\\s*[.\\-/]\\s*(\\d{1,2})"
        ).find(text)
        if (ymd != null) {
            val year = ymd.groupValues[1].toIntOrNull() ?: return null
            val month = ymd.groupValues[2].toIntOrNull() ?: return null
            val day = ymd.groupValues[3].toIntOrNull() ?: return null
            if (month !in 1..12) return null
            val maxDay = YearMonth.of(year, month).lengthOfMonth()
            if (day !in 1..maxDay) return null
            return String.format(Locale.ROOT, "%04d-%02d-%02d", year, month, day)
        }
        return null
    }
}
