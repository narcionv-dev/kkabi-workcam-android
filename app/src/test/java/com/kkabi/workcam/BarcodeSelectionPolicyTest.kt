package com.kkabi.workcam

import com.kkabi.workcam.domain.BarcodeSelectionPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 오프라인 다중 패스 바코드 후보 정리·대표 선택 테스트.
 * - 여러 패스/여러 박스 원문 중복 제거, 유용 신호(GTIN·LOT) 판단
 * - LOT → GTIN → 첫 값 우선순위
 * - Alcon WATER CLUB 스티커 코드는 유용 신호가 아니다
 */
class BarcodeSelectionPolicyTest {

    @Test
    fun parse_recognizesGs1Ean13AndUpcA() {
        val gs1 = BarcodeSelectionPolicy.parse("01001900904354141733013110255055017000120929")
        assertEquals("00190090435414", gs1.gtin)
        assertEquals("255055017000120929", gs1.lot)
        assertEquals("2033-01-31", gs1.expiry)
        assertTrue(gs1.isUseful)

        // 12자리 UPC-A 바코드 → 14자리 GTIN
        val upc = BarcodeSelectionPolicy.parse("733905562730", "UPC-A")
        assertEquals("00733905562730", upc.gtin)
        assertNull(upc.lot)
        assertTrue(upc.isUseful)

        val ean = BarcodeSelectionPolicy.parse("888290550951", "UPC-A")
        assertEquals("00888290550951", ean.gtin)
    }

    @Test
    fun parse_waterClubStickerCode_isNotUsefulSignal() {
        listOf("A3Y2B5X5", "A1I9H9R8", "A2O7O4S4", "A2V2E8Z6").forEach { code ->
            val parsed = BarcodeSelectionPolicy.parse(code, "Code128")
            assertNull(code, parsed.gtin)
            assertNull(code, parsed.lot)
            assertFalse("$code 는 GTIN/LOT 신호가 아니다", parsed.isUseful)
        }
        assertFalse(BarcodeSelectionPolicy.hasUsefulSignal(listOf("A3Y2B5X5", "A2O7O4S4")))
        assertTrue(
            BarcodeSelectionPolicy.hasUsefulSignal(
                listOf("A3Y2B5X5", "733905562730")
            )
        )
    }

    @Test
    fun distinct_removesBlanksAndDuplicatesPreservingOrder() {
        assertEquals(
            listOf("A", "B"),
            BarcodeSelectionPolicy.distinct(listOf(" A ", "", "B", "A", "  "))
        )
        assertTrue(BarcodeSelectionPolicy.distinct(listOf("", "  ")).isEmpty())
    }

    @Test
    fun choosePrimary_prefersLotThenGtinThenFirst() {
        val gs1WithLot = "01001900904354141733013110255055017000120929"
        val gtinOnly = "00195071443709"
        val sticker = "A3Y2B5X5"

        assertEquals(
            gs1WithLot,
            BarcodeSelectionPolicy.choosePrimary(listOf(gtinOnly, sticker, gs1WithLot))
        )
        assertEquals(
            gtinOnly,
            BarcodeSelectionPolicy.choosePrimary(listOf(sticker, gtinOnly))
        )
        assertEquals(
            sticker,
            BarcodeSelectionPolicy.choosePrimary(listOf(sticker))
        )
        assertNull(BarcodeSelectionPolicy.choosePrimary(emptyList()))
        assertNull(BarcodeSelectionPolicy.choosePrimary(listOf("", "  ")))
    }

    @Test
    fun usefulCandidates_filtersOutStickerCodes() {
        assertEquals(
            listOf("00195071443709", "00195071436930"),
            BarcodeSelectionPolicy.usefulCandidates(
                listOf("A3Y2B5X5", "00195071443709", "00195071436930", "00195071443709")
            )
        )
    }
}
