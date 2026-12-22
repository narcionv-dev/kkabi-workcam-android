package com.kkabi.workcam

import com.kkabi.workcam.domain.LotParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * LOT 파서 테스트.
 * - 숫자 LOT(14~20자리, 표기 없어도 인식), 영문+숫자 LOT(L007MGZ2HM), (10)·LOT·로트·LOT(10) 표기
 * - 줄바꿈·공백 제거, 대문자 통일, OCR 오인식 보정, 최대 32자, 부분 일치 검색
 * - LOT 는 기존 "순수 숫자 제외" 규칙을 적용하지 않는다
 */
class LotParserTest {

    @Test
    fun extractsUnlabeledNumericLots_14to20Digits() {
        assertEquals(
            listOf("499938200010220175"),
            LotParser.extractCandidates("499938200010220175")
        )
        assertEquals(
            listOf("255055017000120929"),
            LotParser.extractCandidates("255055017000120929")
        )
        assertEquals(
            listOf("305540700720080657"),
            LotParser.extractCandidates("305540700720080657")
        )
        // 20자리까지 허용
        val twenty = "12345678901234567890"
        assertEquals(listOf(twenty), LotParser.extractCandidates(twenty))
        // 14자리 숫자도 LOT 후보(순수 숫자 제외 규칙 미적용)
        assertEquals(
            listOf("00190090435414"),
            LotParser.extractCandidates("00190090435414")
        )
        // 13자리·21자리는 숫자 LOT 로 인정하지 않는다
        assertTrue(LotParser.extractCandidates("1234567890123").isEmpty())
        assertTrue(LotParser.extractCandidates("123456789012345678901").isEmpty())
    }

    @Test
    fun extractsAlphanumericLot_L007MGZ2HM() {
        assertEquals(listOf("L007MGZ2HM"), LotParser.extractCandidates("L007MGZ2HM"))
        assertEquals(listOf("L007MGZ2HM"), LotParser.extractCandidates("l007mgz2hm"))
        // L007MGZ2HM 은 제품 코드 제안이 아니라 LOT 로 분리된다
        assertEquals(
            emptyList<String>(),
            com.kkabi.workcam.domain.LabelRecognizer.productCodeCandidates("LOT(10): L007MGZ2HM")
        )
    }

    @Test
    fun extractsLabeledLots_ai10_lot_lot10_korean() {
        assertEquals(
            listOf("499938200010220175"),
            LotParser.extractCandidates("(10) 499938200010220175")
        )
        assertEquals(
            listOf("499938200010220175"),
            LotParser.extractCandidates("LOT 499938200010220175")
        )
        assertEquals(
            listOf("L007MGZ2HM"),
            LotParser.extractCandidates("LOT(10): L007MGZ2HM")
        )
        assertEquals(
            listOf("L007MGZ2HM"),
            LotParser.extractCandidates("lot(10): l007mgz2hm")
        )
        assertEquals(
            listOf("499938200010220175"),
            LotParser.extractCandidates("로트 499938200010220175")
        )
        assertEquals(
            listOf("L007MGZ2HM"),
            LotParser.extractCandidates("로트번호: L007MGZ2HM")
        )
        // 라벨이 붙은 값이 없는 숫자 후보보다 우선한다
        assertEquals(
            "L007MGZ2HM",
            LotParser.extractBest("주변에 255055017000120929 숫자가 있어도\nLOT(10): L007MGZ2HM")
        )
    }

    @Test
    fun removesSpacesAndLineBreaksInsideLot() {
        assertEquals(
            listOf("499938200010220175"),
            LotParser.extractCandidates("LOT\n4999 3820 0010 2201 75")
        )
        assertEquals(
            listOf("255055017000120929"),
            LotParser.extractCandidates("(10)\n2550550170\n00120929")
        )
        assertEquals(
            listOf("255055017000120929"),
            LotParser.extractCandidates("2550550170\n00120929")
        )
        assertEquals(
            listOf("499938200010220175"),
            LotParser.extractCandidates("4999 3820 0010 2201 75")
        )
        assertEquals(
            listOf("255055017000120929"),
            LotParser.extractCandidates("LOT 2550-5501-7000-1209-29")
        )
    }

    @Test
    fun correctsOcrMisreads() {
        // (1O) / [10] 같은 (10) 오인식
        assertEquals(
            listOf("499938200010220175"),
            LotParser.extractCandidates("(1O) 499938200010220175")
        )
        assertEquals(
            listOf("L007MGZ2HM"),
            LotParser.extractCandidates("[10] L007MGZ2HM")
        )
        // 전각 숫자·괄호
        assertEquals(
            listOf("499938200010220175"),
            LotParser.extractCandidates("（１０）４９９９３８２０ ００１０２２０ １７５")
        )
        // 숫자 LOT 안의 O/I/L 오인식 보정
        assertEquals(
            listOf("499938200010220175"),
            LotParser.extractCandidates("4999382OOO1O22O175")
        )
        // 하이픈·줄바꿈이 섞인 라벨 값
        assertEquals(
            listOf("305540700720080657"),
            LotParser.extractCandidates("로트\n3055 4070 0720 0806 57")
        )
        // 날짜·다른 항목이 뒤따라도 LOT 만 자른다
        assertEquals(
            listOf("499938200010220175"),
            LotParser.extractCandidates("LOT 499938200010220175 EXP 2033-01-31")
        )
    }

    @Test
    fun sanitizeInput_uppercasesRemovesSpacesAndCapsAt32() {
        assertEquals("L007MGZ2HM", LotParser.sanitizeInput("  l007mgz2hm "))
        assertEquals("255055017000120929", LotParser.sanitizeInput("2550 5501 7000\n120929"))
        val longLot = "A".repeat(20) + "1".repeat(20)
        val sanitized = LotParser.sanitizeInput(longLot)!!
        assertEquals(LotParser.MAX_LOT_LENGTH, sanitized.length)
        assertNull(LotParser.sanitizeInput(null))
        assertNull(LotParser.sanitizeInput("   "))
        assertNull(LotParser.sanitizeInput("ABC"))
    }

    @Test
    fun matches_supportsPartialAndLotEqualsPrefix() {
        assertTrue(LotParser.matches("255055017000120929", "2550550"))
        assertTrue(LotParser.matches("255055017000120929", "LOT=2550550"))
        assertTrue(LotParser.matches("L007MGZ2HM", "L007MG"))
        assertTrue(LotParser.matches("499938200010220175", "4999382"))
        assertTrue(LotParser.matches("255055017000120929", " 2550 550 "))
        assertTrue(LotParser.matches("255055017000120929", "   "))
        assertFalse(LotParser.matches("255055017000120929", "L007MG"))
        assertFalse(LotParser.matches(null, "2550550"))
        assertTrue(LotParser.matches(null, ""))
    }

    @Test
    fun doesNotUseGtin01ValueAsLot() {
        assertTrue(LotParser.extractCandidates("(01) 00190090435414").isEmpty())
        assertEquals(
            listOf("255055017000120929"),
            LotParser.extractCandidates("(01) 00190090435414\n(10) 255055017000120929")
        )
        // 콜론이 찍힌 GTIN (01): … 도 LOT 로 중복 추출하지 않는다
        assertEquals(
            listOf("310965200590090017"),
            LotParser.extractCandidates("GTIN (01): 00195071443709\nLOT (10): 310965200590090017")
        )
    }

    @Test
    fun extractsRealAcuvueLots_excludes8014AndGtinAndDates() {
        // 181077 ACUVUE OASYS 뒷면 2박스 — (8014)733905C1DZ 는 LOT 가 아니다
        val oasysTwoBoxes = """
            (01)00733905562730(11)260705
            (17)310701(10)B01BCF4J6R
            (8014)733905C1DZ
            LOT B01BCF4J6R
            (01)00733905562723(11)260731
            (17)310701(10)B01BGQG6WC
            (8014)733905C1DZ
            LOT B01BGQG6WC
        """.trimIndent()
        val oasysLots = LotParser.extractCandidates(oasysTwoBoxes)
        assertEquals(listOf("B01BCF4J6R", "B01BGQG6WC"), oasysLots)
        assertTrue(oasysLots.none { it.contains("733905") })
        assertTrue(oasysLots.none { it == "00733905562730" || it == "00733905562723" })

        // 182072 ACUVUE 20자리 영숫자 LOT S878130102000002S9 + (8014)73390SF1EA
        val moist = """
            (01)00733905819810
            (11)260526(17)310501
            (10)S878130102000002S9
            (8014)73390SF1EA
            LOT S87813 0102 000002S9
        """.trimIndent()
        val moistLots = LotParser.extractCandidates(moist)
        assertEquals(listOf("S878130102000002S9"), moistLots)
        assertTrue(moistLots.none { it == "73390SF1EA" })

        // 182036 4박스 스택 — (10) 이 여러 개(18자리 순수 숫자 + 영숫자 3개)
        val fourBoxes = """
            (01)00888290550951
            (11)230203(17)280201
            (10)334983510100000999
            LOT 334983 5101 00000999
            (01)00888290550951
            (11)260808(17)310801
            (10)V00ZWSB0F1
            (8014)733905Z1G6
            LOT V00ZWSB0F1
            (01)00888290550937
            (11)260806(17)310801
            (10)V00ZWSC02G
            (8014)733905Z1G6
            LOT V00ZWSC02G
            (01)00888290550937
            (11)260806(17)310801
            (10)V00ZWSC030
            (8014)733905Z1G6
            LOT V00ZWSC030
        """.trimIndent()
        val stackLots = LotParser.extractCandidates(fourBoxes)
        assertEquals(
            listOf("334983510100000999", "V00ZWSB0F1", "V00ZWSC02G", "V00ZWSC030"),
            stackLots
        )
        assertTrue(stackLots.none { it.contains("733905") })
        assertTrue(stackLots.none { it.startsWith("0088829") })
        assertEquals("V00ZWSB0F1", LotParser.extractBest(fourBoxes.substringAfter("(10)V00ZWSB0F1")))
    }

    @Test
    fun alconWaterClubStickerCode_isNeverTreatedAsLot() {
        // 실물 Alcon DAILIES TOTAL 1 / TOTAL 30 사진의 WATER CLUB 스티커 8자리 코드
        val waterClubOcr = """
            DAILIES TOTAL 1
            Alcon
            WATER CLUB
            By Alcon
            A2O7O4S4
            WATER CLUB By Alcon
            A2V2E8Z6
        """.trimIndent()
        assertTrue(LotParser.extractCandidates(waterClubOcr).isEmpty())

        val total30Ocr = """
            TOTAL 30
            WATER CLUB By Alcon
            A3Y2B5X5
            WATER CLUB By Alcon
            A1I9H9R8
        """.trimIndent()
        assertTrue(LotParser.extractCandidates(total30Ocr).isEmpty())

        // 스티커 문맥에서 LOT 라벨이 잘못 붙어도 8자리 스티커 코드는 거절한다
        assertTrue(LotParser.extractCandidates("WATER CLUB By Alcon\nLOT A3Y2B5X5").isEmpty())
        // 8자리 영숫자는 애초에 표기 없는 LOT 최소 길이(10자)보다 짧다
        assertTrue(LotParser.extractCandidates("A3Y2B5X5").isEmpty())
        // 같은 모양이라도 WATER CLUB 스티커 문맥이 아니고 실제 LOT 라벨이면 일반 규칙을 따른다
        assertEquals(listOf("L007MGZ2HM"), LotParser.extractCandidates("LOT(10): L007MGZ2HM"))
    }
}
