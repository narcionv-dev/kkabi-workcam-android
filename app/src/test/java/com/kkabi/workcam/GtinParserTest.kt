package com.kkabi.workcam

import com.kkabi.workcam.domain.GtinParser
import com.kkabi.workcam.domain.Gs1Parser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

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
    fun gs1Parser_rawDataMatrixWithAi11And8014_skipsThemAndExtractsLot() {
        // Acuvue 실물 박스의 UDI DataMatrix 인코딩 순서 예: (01)(11)(17)(10) … FNC1 (8014)
        val raw = "0100733905562730" + "11" + "260705" + "17" + "310701" +
            "10" + "B01BCF4J6R" + "\u001D" + "8014" + "733905C1DZ"
        val parsed = Gs1Parser.parse(raw)
        assertEquals("00733905562730", parsed.gtin)
        assertEquals("2031-07-01", parsed.expiry)
        assertEquals("B01BCF4J6R", parsed.lot)
        // (8014) 코드는 LOT 에 섞이지 않는다
        assertEquals("B01BCF4J6R", parsed.lot?.takeIf { !it.contains("733905") })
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
        // 실물 박스처럼 콜론과 yyyy-MM-dd 가 (17) 뒤에 인쇄된 경우
        assertEquals("2030-04-30", Gs1Parser.extractExpiryFromText("EXP (17): 2030-04-30"))
        assertEquals("2028-11-30", Gs1Parser.extractExpiryFromText("EXP (17): 2028-11-30\nLOT (10): 310795200490060094"))
        assertEquals("2031-05-01", Gs1Parser.extractExpiryFromText("(17) 2031-05-01"))
        assertNull(Gs1Parser.extractExpiryFromText("LOT 255055017000120929"))
    }

    @Test
    fun normalizesAndValidatesNewRealPhotoGtins() {
        val cooper = listOf(
            "00195071443709", "00195071436930", "00195071436466",
            "00195071457256", "00195071469532", "00195071462977", "00195071352964"
        )
        val acuvue = listOf(
            "00733905562730", "00733905562723", "00733905819810",
            "00888290550951", "00888290550937"
        )
        (cooper + acuvue).forEach { gtin ->
            assertEquals(gtin, GtinParser.normalize(gtin))
            assertTrue("체크디짓 $gtin", GtinParser.isValidCheckDigit(gtin))
        }
        // 12자리 UPC-A 바코드에서도 정규화된다 (실물 Acuvue/EAN 바코드)
        assertEquals("00733905562730", GtinParser.normalize("733905562730"))
        assertEquals("00888290550951", GtinParser.normalize("888290550951"))
        assertEquals("00733905819810", GtinParser.normalize("733905819810"))
        assertEquals("00888290550937", GtinParser.normalize("888290550937"))
        // 잘못된 체크디짓은 거절
        assertNull(GtinParser.normalize("00195071443700"))
        assertNull(GtinParser.normalize("00733905562731"))
        assertNull(GtinParser.normalize("00888290550950"))
    }

    @Test
    fun extractsNewPhotoGtinsFromColonPrintedOcrText() {
        assertEquals(
            listOf("00195071443709"),
            GtinParser.extract("GTIN (01): 00195071443709\nEXP (17): 2030-04-30")
        )
        // 한 컷에 두 박스 — 두 GTIN 모두 추출하고 순서를 유지한다
        assertEquals(
            listOf("00195071436466", "00195071457256"),
            GtinParser.extract(
                "GTIN (01): 00195071436466\n(10) 310795200540080066\n" +
                    "GTIN (01): 00195071457256\n(10) 310795200490060094"
            )
        )
        // Acuvue 실물 인쇄 형식 `(01)00733905562730(11)260705`
        assertEquals(
            listOf("00733905562730"),
            GtinParser.extract("(01)00733905562730(11)260705\n(17)310701(10)B01BCF4J6R")
        )
        assertEquals(
            listOf("00888290550951"),
            GtinParser.extract("(01)00888290550951\n(11)230203(17)280201\n(10)334983510100000999")
        )
    }

    @Test
    fun gs1ExpiryFormatting_isLocaleIndependent() {
        val previous = Locale.getDefault()
        try {
            // 아라비아 숫자(٠١٢…)를 쓰는 로케일에서도 하이픈·ASCII 숫자로 고정되어야 한다.
            Locale.setDefault(Locale.forLanguageTag("ar-EG-u-nu-arab"))
            assertEquals("2033-01-31", Gs1Parser.expiryFromYyMmDd("330131"))
            assertEquals("2033-02-28", Gs1Parser.expiryFromYyMmDd("330200"))
            assertEquals("2030-04-30", Gs1Parser.extractExpiryFromText("EXP (17): 2030-04-30"))
            assertEquals("2031-05-01", Gs1Parser.extractExpiryFromText("사용기한 2031.05.01"))
        } finally {
            Locale.setDefault(previous)
        }
    }
}
