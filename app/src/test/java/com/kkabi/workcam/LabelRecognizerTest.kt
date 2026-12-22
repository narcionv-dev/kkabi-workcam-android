package com.kkabi.workcam

import com.kkabi.workcam.domain.LabelRecognizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
}
