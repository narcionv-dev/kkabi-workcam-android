package com.kkabi.workcam

import com.kkabi.workcam.domain.ProductCodeParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 제품 코드 파서 테스트.
 * - 안경테 품번/모델코드(RB5154, TF5401-F, GG0061O)와 크기 표기(49□21-145) 후보 추출
 * - 날짜·순수 숫자·영문 단어·짧은 토큰은 후보에서 제외
 * - 입력 정리(대문자·공백)와 검색 일치(대소문자·공백 무시 부분 일치)
 */
class ProductCodeParserTest {

    @Test
    fun extractsModelCodesAndSizeSpec_inAppearanceOrder() {
        val ocr = """
            RAY-BAN
            RB5154 49□21-145
            MADE IN ITALY
        """.trimIndent()
        assertEquals(listOf("RB5154", "49□21-145"), ProductCodeParser.extractCandidates(ocr))
    }

    @Test
    fun extractsHyphenatedAndLetterTrailingCodes() {
        assertEquals(listOf("TF5401-F"), ProductCodeParser.extractCandidates("TF5401-F"))
        assertEquals(listOf("GG0061O"), ProductCodeParser.extractCandidates("GG0061O"))
        assertEquals(
            listOf("GG0061O", "54□18-140"),
            ProductCodeParser.extractCandidates("GG0061O 54□18-140")
        )
    }

    @Test
    fun normalizesBoxAndDashVariantsInSizeSpec() {
        assertEquals(listOf("49□21-145"), ProductCodeParser.extractCandidates("49ㅁ21–145"))
        assertEquals(listOf("52□19-145"), ProductCodeParser.extractCandidates("52口19—145"))
        assertEquals(listOf("50□20-140"), ProductCodeParser.extractCandidates("50 □ 20 − 140"))
    }

    @Test
    fun ignoresDatesPureNumbersBrandWordsAndShortTokens() {
        val ocr = "2026-12-20 BURBERRY 5154 ACETATE 49□21-145 A4 AB-12"
        assertEquals(listOf("49□21-145"), ProductCodeParser.extractCandidates(ocr))
    }

    @Test
    fun lowerCaseTextIsUppercased() {
        assertEquals(listOf("RB5154"), ProductCodeParser.extractCandidates("rb5154"))
        assertEquals(listOf("TF5401-F"), ProductCodeParser.extractCandidates("tf5401-f"))
    }

    @Test
    fun deduplicatesAndRespectsLimit() {
        val ocr = "RB5154 RB5154 TF5401-F GG0061O BE1234 RB2140"
        val all = ProductCodeParser.extractCandidates(ocr, limit = 10)
        assertEquals(listOf("RB5154", "TF5401-F", "GG0061O", "BE1234", "RB2140"), all)
        assertEquals(listOf("RB5154", "TF5401-F"), ProductCodeParser.extractCandidates(ocr, limit = 2))
        assertTrue(ProductCodeParser.extractCandidates("no codes here").isEmpty())
        assertTrue(ProductCodeParser.extractCandidates("", limit = 3).isEmpty())
    }

    @Test
    fun sanitizeInput_trimsUppercasesAndReturnsNullForBlank() {
        assertEquals("RB5154", ProductCodeParser.sanitizeInput("  rb5154 "))
        assertEquals("TF5401-F", ProductCodeParser.sanitizeInput("tf5401-f"))
        assertEquals("49□21-145", ProductCodeParser.sanitizeInput("49□21-145"))
        assertNull(ProductCodeParser.sanitizeInput(null))
        assertNull(ProductCodeParser.sanitizeInput("   "))
        val tooLong = "A".repeat(40)
        assertEquals(ProductCodeParser.MAX_INPUT_LENGTH, ProductCodeParser.sanitizeInput(tooLong)!!.length)
    }

    @Test
    fun matches_isCaseSpaceInsensitivePartialMatch() {
        assertTrue(ProductCodeParser.matches("RB5154", "rb51"))
        assertTrue(ProductCodeParser.matches("rb5154", "RB5154"))
        assertTrue(ProductCodeParser.matches("TF5401-F", "tf 5401"))
        assertTrue(ProductCodeParser.matches("RB5154", "   "))
        assertFalse(ProductCodeParser.matches("RB5154", "GG0061"))
        assertFalse(ProductCodeParser.matches(null, "RB5154"))
        assertTrue(ProductCodeParser.matches(null, ""))
    }
}
