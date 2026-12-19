package com.kkabi.workcam

import com.kkabi.workcam.domain.ExpiryPolicy
import com.kkabi.workcam.domain.formatRemainingShort
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExpiryPolicyTest {

    private val hour = 60L * 60L * 1000L
    private val day = ExpiryPolicy.DAY_MS
    private val capturedAt = 1_800_000_000_000L

    @Test
    fun defaultExpiresAt_isSevenDaysAfterCapture() {
        assertEquals(capturedAt + 7 * day, ExpiryPolicy.defaultExpiresAt(capturedAt))
    }

    @Test
    fun remainingDays_roundsUpAndShowsDayLabels() {
        val expiresAt = capturedAt + 7 * day
        // 촬영 직후 → D-7
        assertEquals(7, ExpiryPolicy.remainingDays(expiresAt, capturedAt))
        assertEquals("D-7", ExpiryPolicy.dayLabel(expiresAt, capturedAt))
        // 하루 지나면 → D-6
        assertEquals(6, ExpiryPolicy.remainingDays(expiresAt, capturedAt + day))
        assertEquals("D-6", ExpiryPolicy.dayLabel(expiresAt, capturedAt + day))
        // 6일 1분 지남 → 남은 23시간 59분 → D-1
        assertEquals(1, ExpiryPolicy.remainingDays(expiresAt, capturedAt + 6 * day + 60_000L))
        assertEquals("D-1", ExpiryPolicy.dayLabel(expiresAt, capturedAt + 6 * day + 60_000L))
        // 만료 후 → 0 / "만료됨"
        assertEquals(0, ExpiryPolicy.remainingDays(expiresAt, expiresAt))
        assertEquals("만료됨", ExpiryPolicy.dayLabel(expiresAt, expiresAt + hour))
    }

    @Test
    fun isExpired_atAndAfterExpiry() {
        val expiresAt = capturedAt + 7 * day
        assertFalse(ExpiryPolicy.isExpired(expiresAt, expiresAt - 1))
        assertTrue(ExpiryPolicy.isExpired(expiresAt, expiresAt))
        assertTrue(ExpiryPolicy.isExpired(expiresAt, expiresAt + 1))
    }

    @Test
    fun isExpiringSoon_onlyWithinLast24Hours() {
        val expiresAt = capturedAt + 7 * day
        assertFalse(ExpiryPolicy.isExpiringSoon(expiresAt, expiresAt - day - 1))
        assertTrue(ExpiryPolicy.isExpiringSoon(expiresAt, expiresAt - day))
        assertTrue(ExpiryPolicy.isExpiringSoon(expiresAt, expiresAt - hour))
        assertFalse(ExpiryPolicy.isExpiringSoon(expiresAt, expiresAt))
        assertFalse(ExpiryPolicy.isExpiringSoon(expiresAt, expiresAt + hour))
    }

    @Test
    fun extend_activePhotoAddsSevenDaysFromCurrentExpiry_expiredPhotoFromNow() {
        val expiresAt = capturedAt + 7 * day
        // 아직 남은 사진: 기존 만료일부터 +7일
        val now = capturedAt + 2 * day
        assertEquals(expiresAt + 7 * day, ExpiryPolicy.extend(expiresAt, now))
        // 이미 만료된 사진: 지금부터 +7일
        val expiredNow = expiresAt + 3 * day
        assertEquals(expiredNow + 7 * day, ExpiryPolicy.extend(expiresAt, expiredNow))
    }

    @Test
    fun purgeWaitsForGraceAfterExpiry() {
        val expiresAt = capturedAt + 7 * day
        val expiredAt = expiresAt
        val graceEnd = ExpiryPolicy.graceEndsAt(expiresAt, expiredAt)
        assertEquals(expiresAt + ExpiryPolicy.GRACE_MS, graceEnd)
        assertFalse(ExpiryPolicy.isPurgeDue(expiresAt, expiredAt, graceEnd - 1))
        assertTrue(ExpiryPolicy.isPurgeDue(expiresAt, expiredAt, graceEnd))
    }

    @Test
    fun graceUsesLaterOfExpiryAndNoticeTime() {
        val expiresAt = capturedAt + 7 * day
        // 만료를 2일 뒤에야 확인한 경우: 유예는 확인 시점부터 24시간
        val noticedAt = expiresAt + 2 * day
        assertEquals(noticedAt + ExpiryPolicy.GRACE_MS, ExpiryPolicy.graceEndsAt(expiresAt, noticedAt))
        assertFalse(ExpiryPolicy.isPurgeDue(expiresAt, noticedAt, noticedAt + hour))
        assertTrue(ExpiryPolicy.isPurgeDue(expiresAt, noticedAt, noticedAt + ExpiryPolicy.GRACE_MS))
    }

    @Test
    fun remainingShortFormat() {
        assertEquals("만료됨", formatRemainingShort(0))
        assertEquals("1분 미만", formatRemainingShort(30_000L))
        assertEquals("25분", formatRemainingShort(25 * 60_000L))
        assertEquals("3시간", formatRemainingShort(3 * hour))
        assertEquals("2일", formatRemainingShort(48 * hour))
        assertEquals("1.5일", formatRemainingShort(36 * hour))
    }
}
