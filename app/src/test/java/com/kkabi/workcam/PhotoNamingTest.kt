package com.kkabi.workcam

import com.kkabi.workcam.domain.PhotoNaming
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class PhotoNamingTest {

    private val seoul = ZoneId.of("Asia/Seoul")
    private val epoch = ZonedDateTime.of(2026, 12, 20, 14, 32, 52, 123_000_000, seoul)
        .toInstant().toEpochMilli()

    @Test
    fun baseName_formatsTimestampWithMillis() {
        assertEquals("IMG_20261220_143252_123", PhotoNaming.baseName(epoch, seoul))
    }

    @Test
    fun fileNamesAndGalleryName() {
        assertEquals("IMG_20261220_143252_123.jpg", PhotoNaming.photoFileName(epoch, seoul))
        assertEquals("IMG_20261220_143252_123.thumb.jpg", PhotoNaming.thumbFileName(epoch, seoul))
        assertEquals(PhotoNaming.photoFileName(epoch, seoul), PhotoNaming.galleryDisplayName(epoch, seoul))
    }

    @Test
    fun displayFormats() {
        assertEquals("2026-12-20 (일) 14:32:52", PhotoNaming.formatFull(epoch, seoul))
        assertEquals("2026-12-20 (일) 14:32", PhotoNaming.formatDateTime(epoch, seoul))
        assertEquals("14:32:52", PhotoNaming.formatTime(epoch, seoul))
    }

    @Test
    fun exportDisplayName_usesLotWhenPresent() {
        assertEquals(
            "LOT_499938200010220175.jpg",
            PhotoNaming.exportDisplayName(epoch, "499938200010220175", seoul)
        )
        assertEquals(
            "LOT_L007MGZ2HM.jpg",
            PhotoNaming.exportDisplayName(epoch, "L007MGZ2HM", seoul)
        )
    }

    @Test
    fun exportDisplayName_sanitizesSpecialCharactersWhitespaceAndNewlines() {
        assertEquals(
            "LOT_499938200010220175.jpg",
            PhotoNaming.exportDisplayName(epoch, " 49/99:38*20?00\n10 22|0175 ", seoul)
        )
        assertEquals(
            "ABCDEFGHIJK",
            PhotoNaming.sanitizeLotForFileName("A/B\\C:D*E?F\"G<H>I|J\nK\t")
        )
        // 32자로 제한한다
        assertEquals(32, PhotoNaming.sanitizeLotForFileName("9".repeat(40))?.length)
        // 남는 영·숫자가 없으면 null
        assertEquals(null, PhotoNaming.sanitizeLotForFileName("  /*-? \n"))
    }

    @Test
    fun exportDisplayName_fallsBackToTimestampWhenNoLot() {
        assertEquals(
            "IMG_20261220_143252_123.jpg",
            PhotoNaming.exportDisplayName(epoch, null, seoul)
        )
        assertEquals(
            "IMG_20261220_143252_123.jpg",
            PhotoNaming.exportDisplayName(epoch, "   ", seoul)
        )
    }

    @Test
    fun uniqueFileName_appendsNumberOnCollision() {
        assertEquals("LOT_X.jpg", PhotoNaming.uniqueFileName("LOT_X.jpg") { false })
        val oneExisting = setOf("LOT_X.jpg")
        assertEquals("LOT_X_2.jpg", PhotoNaming.uniqueFileName("LOT_X.jpg") { it in oneExisting })
        val twoExisting = setOf("LOT_X.jpg", "LOT_X_2.jpg")
        assertEquals("LOT_X_3.jpg", PhotoNaming.uniqueFileName("LOT_X.jpg") { it in twoExisting })
        // 확장자가 없으면 이름 끝에 번호를 붙인다
        assertEquals("LOT_X_2", PhotoNaming.uniqueFileName("LOT_X") { it == "LOT_X" })
    }
}
