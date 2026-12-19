package com.kkabi.workcam

import com.kkabi.workcam.data.PhotoEntity
import com.kkabi.workcam.data.PhotoStatus
import com.kkabi.workcam.domain.DeleteAllPolicy
import com.kkabi.workcam.domain.ExpiryPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 보관함 '전체 삭제' 정책 테스트.
 * - 만료 시각·상태(PENDING/TEMP/EXPIRED)와 무관하게 모든 보관함 사진이 대상
 * - 0장이면 비활성, 확인 문구·버튼에 건수 명시
 */
class DeleteAllPolicyTest {

    private val now = 1_800_000_000_000L
    private val day = ExpiryPolicy.DAY_MS

    private fun photo(
        id: Long,
        status: PhotoStatus,
        expiresAt: Long,
        expiredAt: Long? = null
    ) = PhotoEntity(
        id = id,
        fileName = "IMG_$id.jpg",
        thumbName = "IMG_$id.thumb.jpg",
        capturedAt = expiresAt - 7 * day,
        expiresAt = expiresAt,
        status = status.name,
        expiredAt = expiredAt,
        width = 1600,
        height = 1200,
        sizeBytes = 100_000L
    )

    @Test
    fun canDeleteAll_isEnabledOnlyWhenVaultHasPhotos() {
        assertFalse(DeleteAllPolicy.canDeleteAll(0))
        assertTrue(DeleteAllPolicy.canDeleteAll(1))
        assertTrue(DeleteAllPolicy.canDeleteAll(42))
    }

    @Test
    fun targetStatuses_coverEveryPhotoStatus() {
        assertEquals(PhotoStatus.entries.toSet(), DeleteAllPolicy.targetStatuses)
        assertEquals(
            setOf(PhotoStatus.PENDING, PhotoStatus.TEMP, PhotoStatus.EXPIRED),
            DeleteAllPolicy.targetStatuses
        )
    }

    @Test
    fun targetIds_includeEveryStatusRegardlessOfExpiry() {
        val photos = listOf(
            photo(1, PhotoStatus.PENDING, expiresAt = now + 6 * day),
            photo(2, PhotoStatus.TEMP, expiresAt = now + 7 * day),
            photo(3, PhotoStatus.TEMP, expiresAt = now + 12 * 3_600_000L),
            photo(4, PhotoStatus.EXPIRED, expiresAt = now - 3_600_000L, expiredAt = now - 3_600_000L),
            photo(5, PhotoStatus.EXPIRED, expiresAt = now - 3 * day, expiredAt = now - 3 * day)
        )
        assertEquals(listOf(1L, 2L, 3L, 4L, 5L), DeleteAllPolicy.targetIds(photos))
    }

    @Test
    fun targetIds_isEmptyForEmptyVault() {
        assertTrue(DeleteAllPolicy.targetIds(emptyList()).isEmpty())
    }

    @Test
    fun confirmLabel_showsTargetCount() {
        assertEquals("전체 삭제(1장)", DeleteAllPolicy.confirmLabel(1))
        assertEquals("전체 삭제(12장)", DeleteAllPolicy.confirmLabel(12))
    }

    @Test
    fun confirmMessage_mentionsCountIrreversibilityAndGalleryScope() {
        val message = DeleteAllPolicy.confirmMessage(7)
        assertTrue(message.contains("7장"))
        assertTrue(message.contains("만료·상태와 관계없이"))
        assertTrue(message.contains("되돌릴 수 없습니다"))
        assertTrue(message.contains("갤러리에 저장해 보관함에서 빠진 사진은 그대로 남습니다"))
    }

    @Test
    fun resultMessage_distinguishesDeletedFromNothingToDelete() {
        assertEquals("보관함 사진 5장을 모두 삭제했습니다.", DeleteAllPolicy.resultMessage(5))
        assertEquals("삭제할 임시보관 사진이 없습니다.", DeleteAllPolicy.resultMessage(0))
    }

    @Test
    fun dialogTitle_isForWholeVaultDelete() {
        assertEquals("임시보관 전체 삭제", DeleteAllPolicy.dialogTitle())
    }
}
