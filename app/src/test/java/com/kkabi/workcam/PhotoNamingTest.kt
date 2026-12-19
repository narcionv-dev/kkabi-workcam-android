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
}
