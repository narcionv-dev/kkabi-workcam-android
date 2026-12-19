package com.kkabi.workcam

import com.kkabi.workcam.domain.CompressionOption
import com.kkabi.workcam.domain.formatBytes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CompressionOptionTest {

    @Test
    fun office1600_scalesLongestSideTo1600_landscape() {
        assertEquals(1600 to 1200, CompressionOption.OFFICE_1600.targetSize(4000, 3000))
    }

    @Test
    fun office1600_scalesLongestSideTo1600_portrait() {
        assertEquals(1200 to 1600, CompressionOption.OFFICE_1600.targetSize(3000, 4000))
    }

    @Test
    fun saver1080_scalesLongestSideTo1080() {
        assertEquals(1080 to 810, CompressionOption.SAVER_1080.targetSize(4000, 3000))
    }

    @Test
    fun original_keepsResolution() {
        assertEquals(4000 to 3000, CompressionOption.ORIGINAL.targetSize(4000, 3000))
    }

    @Test
    fun smallImage_isNotUpscaled() {
        assertEquals(800 to 600, CompressionOption.OFFICE_1600.targetSize(800, 600))
        assertEquals(800 to 600, CompressionOption.SAVER_1080.targetSize(800, 600))
    }

    @Test
    fun invalidSize_returnsZero() {
        assertEquals(0 to 0, CompressionOption.OFFICE_1600.targetSize(0, 100))
    }

    @Test
    fun inSampleSize_isPowerOfTwoAndKeepsEnoughPixels() {
        assertEquals(2, CompressionOption.OFFICE_1600.calculateInSampleSize(4000, 3000))
        assertEquals(2, CompressionOption.OFFICE_1600.calculateInSampleSize(3000, 4000))
        assertEquals(1, CompressionOption.OFFICE_1600.calculateInSampleSize(1600, 1200))
        assertEquals(1, CompressionOption.OFFICE_1600.calculateInSampleSize(800, 600))
        assertEquals(2, CompressionOption.SAVER_1080.calculateInSampleSize(4000, 3000))
        assertEquals(1, CompressionOption.ORIGINAL.calculateInSampleSize(4000, 3000))
    }

    @Test
    fun qualityAndDefaultsAreSane() {
        CompressionOption.entries.forEach { option ->
            assertTrue(option.quality in 1..100)
        }
        assertEquals(CompressionOption.OFFICE_1600, CompressionOption.DEFAULT)
        assertEquals(CompressionOption.OFFICE_1600, CompressionOption.fromName(null))
        assertEquals(CompressionOption.OFFICE_1600, CompressionOption.fromName("알 수 없음"))
        assertEquals(CompressionOption.SAVER_1080, CompressionOption.fromName("SAVER_1080"))
    }

    @Test
    fun formatBytes() {
        assertEquals("0 B", formatBytes(0))
        assertEquals("512 B", formatBytes(512))
        assertEquals("5 KB", formatBytes(5 * 1024L))
        assertEquals("1.5 MB", formatBytes((1.5 * 1024 * 1024).toLong()))
    }
}
