package com.kkabi.workcam

import com.kkabi.workcam.domain.GtinParser
import com.kkabi.workcam.domain.Gs1Parser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * GTIN 파서 · GS1 AI 파서 테스트.
 * - 실제 사진 GTIN 3건(CooperVision MyDay / Acuvue / 미확인 회사)
 * - GS1 `(01)` 추출, EAN-13/UPC-A → GTIN-14 정규화, 체크디짓 검증
 * - GS1 `(17)` YYMMDD → `yyyy-MM-dd`, `(10)` LOT
 */
class GtinParserTest {

    @Test
    fun normalizesValidTestGtins() {
        assertEquals("00190090435414", GtinParser.normalize("00190090435414"))
        assertEquals("00733905677649", GtinParser.normalize("00733905677649"))
        assertEquals("00198651414298", GtinParser.normalize("00198651414298"))
        assertTrue(GtinParser.isValidCheckDigit("00190090435414"))
        assertTrue(GtinParser.isValidCheckDigit("00733905677649"))
        assertTrue(GtinParser.isValidCheckDigit("00198651414298"))
    }

    @Test
    fun normalizesEan13AndUpcAToGtin14() {
        // EAN-13 (13자리) 앞에 0
        assertEquals("00190090435414", GtinParser.normalize("0190090435414"))
        // UPC-A (12자리) 앞에 00
        assertEquals("00190090435414", GtinParser.normalize("190090435414"))
        // UPC-A 다른 예 — 00733905677649 의 앞 00 을 떼어 낸 12자리
        assertEquals("00733905677649", GtinParser.normalize("733905677649"))
    }

    @Test
    fun rejectsInvalidCheckDigitAndWrongLength() {
        assertNull(GtinParser.normalize("00190090435415"))
        assertNull(GtinParser.normalize("00733905677640"))
        assertNull(GtinParser.normalize("12345678901"))
        assertNull(GtinParser.normalize("123456789012345"))
        assertNull(GtinParser.normalize(""))
        assertNull(GtinParser.normalize(null))
        assertFalse(GtinParser.isValidCheckDigit("0019009043541"))
        assertFalse(GtinParser.isValidCheckDigit("0019009043541A"))
    }

    @Test
    fun extractsGtinFromAi01WithSpacesAndLineBreaks() {
        assertEquals(
            listOf("00190090435414"),
            GtinParser.extract("(01) 00190090435414")
        )
        assertEquals(
            listOf("00190090435414"),
            GtinParser.extract("(01) 0019 0090\n4354 14")
        )
        assertEquals(
            listOf("00733905677649"),
            GtinParser.extract("GTIN (01) 00733905677649 (10) L007MGZ2HM")
        )
        // 체크디짓이 틀리면 버린다
        assertTrue(GtinParser.extract("(01) 00190090435415").isEmpty())
    }

    @Test
    fun extractsPlainGtinsAndGs1RawPrefix_butNotAi10Lot() {
        assertEquals(
            listOf("00198651414298"),
            GtinParser.extract("박스 바코드 00198651414298 LOT 499938200010220175")
        )
        assertEquals(
            listOf("00190090435414"),
            GtinParser.extract("01001900904354141733013110255055017000120929")
        )
        // (10) LOT 값은 GTIN 후보에서 제외한다
        assertTrue(GtinParser.extract("(10) 00190090435414").isEmpty())
    }

    @Test
    fun gs1Parser_parenHri_extractsGtinExpiryLot() {
        val parsed = Gs1Parser.parse("(01) 00190090435414 (17) 330131 (10) 255055017000120929")
        assertEquals("00190090435414", parsed.gtin)
        assertEquals("2033-01-31", parsed.expiry)
        assertEquals("255055017000120929", parsed.lot)
    }

    @Test
    fun gs1Parser_rawDataMatrix_extractsGtinExpiryLot() {
        val parsed = Gs1Parser.parse("]d201001900904354141733013110255055017000120929")
        assertEquals("00190090435414", parsed.gtin)
        assertEquals("2033-01-31", parsed.expiry)
        assertEquals("255055017000120929", parsed.lot)

        // GS(FNC1) 구분자가 있는 경우
        val withGs = Gs1Parser.parse("010019009043541417330131\u001D10255055017000120929")
        assertEquals("00190090435414", withGs.gtin)
        assertEquals("2033-01-31", withGs.expiry)
        assertEquals("255055017000120929", withGs.lot)
    }

    @Test
    fun gs1Parser_handlesEan13BarcodeAndExpiryEdgeCases() {
        val parsed = Gs1Parser.parse("0190090435414")
        assertEquals("00190090435414", parsed.gtin)
        assertNull(parsed.lot)
        assertNull(parsed.expiry)

        assertEquals("2033-01-31", Gs1Parser.expiryFromYyMmDd("330131"))
        // 일 00 은 그 달 마지막 날
        assertEquals("2033-02-28", Gs1Parser.expiryFromYyMmDd("330200"))
        assertNull(Gs1Parser.expiryFromYyMmDd("331331"))
        assertNull(Gs1Parser.expiryFromYyMmDd("330230"))
        assertNull(Gs1Parser.expiryFromYyMmDd("33013"))
    }

    @Test
    fun gs1Parser_extractsExpiryFromOcrText() {
        assertEquals("2033-01-31", Gs1Parser.extractExpiryFromText("(17) 330131 LOT 2550550"))
        assertEquals("2033-01-31", Gs1Parser.extractExpiryFromText("EXP 2033-01-31"))
        assertEquals("2033-01-31", Gs1Parser.extractExpiryFromText("사용기한 2033.01.31"))
        assertNull(Gs1Parser.extractExpiryFromText("LOT 255055017000120929"))
    }
}
