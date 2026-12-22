package com.kkabi.workcam

import com.kkabi.workcam.domain.LabelRecognizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * OCR + 바코드 통합 인식 테스트(실제 테스트 데이터 3건 포함).
 * - 바코드 LOT 가 OCR LOT 보다 우선한다
 * - GTIN·EXP·회사 추천이 한 흐름으로 만들어진다
 */
class LabelRecognizerTest {

    @Test
    fun sample1_cooperVisionMyDay_barcodeAndOcr() {
        val ocr = """
            COOPERVISION
            MyDay
            (01) 00190090435414
            (17) 330131
            (10) 255055017000120929
        """.trimIndent()
        val label = LabelRecognizer.recognize(
            ocrText = ocr,
            barcodeRaw = "01001900904354141733013110255055017000120929"
        )
        assertEquals("00190090435414", label.gtin)
        assertEquals("255055017000120929", label.lot)
        assertEquals("2033-01-31", label.productExpiry)
        assertEquals("CooperVision", label.company)
        assertEquals("MyDay", label.productName)
        assertEquals(LabelRecognizer.SOURCE_BARCODE, label.lotSource)
        assertEquals("gtin:00190090435414", label.companyReason)
    }

    @Test
    fun sample2_acuvue_alphaNumericLot() {
        val ocr = """
            ACUVUE OASYS
            (01) 00733905677649
            LOT(10): L007MGZ2HM
        """.trimIndent()
        val label = LabelRecognizer.recognize(ocrText = ocr)
        assertEquals("00733905677649", label.gtin)
        assertEquals("L007MGZ2HM", label.lot)
        assertEquals("Acuvue(J&J)", label.company)
        assertEquals(LabelRecognizer.SOURCE_OCR, label.lotSource)
        // L007MGZ2HM 은 제품 코드 후보에서 빠진다
        assertEquals(emptyList<String>(), LabelRecognizer.productCodeCandidates(ocr))
    }

    @Test
    fun sample3_unknownCompany() {
        val ocr = """
            (01) 00198651414298
            (10) 499938200010220175
        """.trimIndent()
        val label = LabelRecognizer.recognize(ocrText = ocr)
        assertEquals("00198651414298", label.gtin)
        assertEquals("499938200010220175", label.lot)
        assertEquals("미확인", label.company)
        assertEquals("none", label.companyReason)
    }

    @Test
    fun barcodeLotOverridesOcrLot() {
        val ocr = """
            MyDay
            LOT 25505501700012092B
            (01) 00190090435414
        """.trimIndent()
        val label = LabelRecognizer.recognize(
            ocrText = ocr,
            barcodeRaw = "(01) 00190090435414 (17) 330131 (10) 255055017000120929"
        )
        assertEquals("255055017000120929", label.lot)
        assertEquals(LabelRecognizer.SOURCE_BARCODE, label.lotSource)
        assertEquals("2033-01-31", label.productExpiry)
        assertEquals("CooperVision", label.company)
    }

    @Test
    fun ocrOnly_recordsOcrSource_andNoGtinStillClassifiesByBrand() {
        val label = LabelRecognizer.recognize(ocrText = "BIOFINITY\nLOT 255055017000120929")
        assertNull(label.gtin)
        assertEquals("255055017000120929", label.lot)
        assertEquals(LabelRecognizer.SOURCE_OCR, label.lotSource)
        assertEquals("CooperVision", label.company)
        assertEquals("brand:BIOFINITY", label.companyReason)
    }

    @Test
    fun ean13BarcodeWithoutGs1_recognizesGtinFromBarcode() {
        val label = LabelRecognizer.recognize(ocrText = "ACUVUE", barcodeRaw = "0190090435414")
        assertEquals("00190090435414", label.gtin)
        assertEquals("CooperVision", label.company)
        assertNull(label.lot)
    }

    @Test
    fun productCodeIsSeparateFromLot() {
        // 제품 코드(RB5154)는 그대로 제품 코드 후보로 남고 LOT 와 섞이지 않는다
        val ocr = "RAY-BAN RB5154 49□21-145\nLOT 255055017000120929"
        val codes = LabelRecognizer.productCodeCandidates(ocr)
        assertEquals(listOf("RB5154", "49□21-145"), codes)
        assertEquals("255055017000120929", LabelRecognizer.recognize(ocr).lot)
    }

    @Test
    fun realCooperVisionBiofinityToric_backLabel() {
        val ocr = """
            Biofinity (6) toric
            GTIN (01): 00195071443709
            EXP (17): 2030-04-30
            LOT (10): 310965200590090017
        """.trimIndent()
        val label = LabelRecognizer.recognize(ocrText = ocr)
        assertEquals("00195071443709", label.gtin)
        assertEquals("310965200590090017", label.lot)
        assertEquals("2030-04-30", label.productExpiry)
        assertEquals("CooperVision", label.company)
        assertEquals("Biofinity toric", label.productName)
        assertEquals("gtin:00195071443709", label.companyReason)
        assertEquals(LabelRecognizer.SOURCE_OCR, label.lotSource)
        assertFalse(label.hasMultipleCandidates)
    }

    @Test
    fun realCooperVisionTwoBoxesInOneShot_keepsAllCandidates() {
        val ocr = """
            Biofinity (6) toric
            GTIN (01): 00195071443709
            EXP (17): 2030-04-30
            LOT (10): 310965200590090017
            Biofinity (6) toric
            GTIN (01): 00195071436930
            EXP (17): 2030-04-30
            LOT (10): 310965200590090026
        """.trimIndent()
        val label = LabelRecognizer.recognize(ocrText = ocr)
        // 대표 1건은 첫 박스
        assertEquals("00195071443709", label.gtin)
        assertEquals("310965200590090017", label.lot)
        // 두 박스의 GTIN·LOT 후보를 조용히 버리지 않고 모두 남긴다
        assertEquals(listOf("00195071443709", "00195071436930"), label.candidateGtins)
        assertEquals(listOf("310965200590090017", "310965200590090026"), label.candidateLots)
        assertTrue(label.hasMultipleCandidates)
        assertEquals(2, label.candidateCount)
    }

    @Test
    fun realAlconTotal30_withWaterClubSticker() {
        val ocr = """
            TOTAL 30
            ONE-MONTH REPLACEMENT CONTACT LENSES
            WATER CLUB
            By Alcon
            A3Y2B5X5
            WATER CLUB By Alcon
            A1I9H9R8
        """.trimIndent()
        val label = LabelRecognizer.recognize(ocrText = ocr)
        assertNull("워터클럽 8자리 코드는 LOT 가 아니다", label.lot)
        assertNull(label.gtin)
        assertNull(label.productExpiry)
        assertEquals("Alcon", label.company)
        assertEquals("TOTAL 30", label.productName)
        assertEquals("brand:TOTAL 30", label.companyReason)
    }

    @Test
    fun realAlconDailiesTotal1_withWaterClubSticker() {
        val ocr = """
            DAILIES TOTAL 1
            ONE-DAY CONTACT LENSES
            WATER CLUB By Alcon
            A2O7O4S4
            WATER CLUB By Alcon
            A2V2E8Z6
        """.trimIndent()
        val label = LabelRecognizer.recognize(ocrText = ocr)
        assertNull(label.lot)
        assertEquals("Alcon", label.company)
        assertEquals("DAILIES TOTAL 1", label.productName)
        assertTrue(label.isEmpty.not())
    }

    @Test
    fun realAcuvueOasys_backLabel_twoBoxes() {
        val ocr = """
            (01)00733905562730(11)260705
            (17)310701(10)B01BCF4J6R
            (8014)733905C1DZ
            LOT B01BCF4J6R
            (01)00733905562723(11)260731
            (17)310701(10)B01BGQG6WC
            (8014)733905C1DZ
            LOT B01BGQG6WC
        """.trimIndent()
        val label = LabelRecognizer.recognize(
            ocrText = ocr,
            barcodeRaw = "733905562730"
        )
        assertEquals("00733905562730", label.gtin)
        assertEquals("B01BCF4J6R", label.lot)
        assertEquals("2031-07-01", label.productExpiry)
        assertEquals("Acuvue(J&J)", label.company)
        assertEquals("OASYS", label.productName)
        assertEquals("gtin:00733905562730", label.companyReason)
        assertEquals(
            listOf("00733905562730", "00733905562723"),
            label.candidateGtins
        )
        assertEquals(listOf("B01BCF4J6R", "B01BGQG6WC"), label.candidateLots)
        assertTrue(label.hasMultipleCandidates)
    }

    @Test
    fun realAcuvueFourBoxStack_with8014AndMultipleAi10() {
        val ocr = """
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
        val label = LabelRecognizer.recognize(ocrText = ocr, barcodeRaw = "888290550951")
        assertEquals("00888290550951", label.gtin)
        assertEquals("334983510100000999", label.lot)
        assertEquals("2028-02-01", label.productExpiry)
        assertEquals("Acuvue(J&J)", label.company)
        assertEquals("Acuvue", label.productName)
        assertEquals(listOf("00888290550951", "00888290550937"), label.candidateGtins)
        assertEquals(
            listOf("334983510100000999", "V00ZWSB0F1", "V00ZWSC02G", "V00ZWSC030"),
            label.candidateLots
        )
        assertTrue(label.hasMultipleCandidates)
    }

    @Test
    fun realAcuvueOasysSidePanel_ocrClassifiesWithoutGtin() {
        val label = LabelRecognizer.recognize(
            ocrText = "ACUVUE OASYS\nBRAND CONTACT LENSES\nWITH HYDRACLEAR PLUS\nD -2.50 BC 8.4 DIA 14.0\n2031-07-01"
        )
        assertNull(label.gtin)
        assertEquals("Acuvue(J&J)", label.company)
        assertEquals("OASYS", label.productName)
        assertEquals("brand:OASYS", label.companyReason)
    }

    @Test
    fun barcodeCandidates_pickPrimaryAndIgnoreWaterClubStickerCode() {
        val label = LabelRecognizer.recognize(
            ocrText = "ACUVUE OASYS",
            barcodeRaw = null,
            barcodeRawValues = listOf("A3Y2B5X5", "733905562730", "733905562723")
        )
        // 워터클럽 스티커 코드는 무시되고 EAN-13 바코드에서 GTIN 을 고른다
        assertEquals("00733905562730", label.gtin)
        assertEquals("Acuvue(J&J)", label.company)
        assertEquals(
            listOf("00733905562730", "00733905562723"),
            label.candidateGtins
        )
    }
}
