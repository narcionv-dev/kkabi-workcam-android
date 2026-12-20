package com.kkabi.workcam.domain

/**
 * 7일 임시 보관 만료 규칙(순수 계산 — Android 의존 없음).
 *
 * - 촬영 시각 + 7일 = 만료 시각(expiresAt).
 * - 만료 시각이 지나면 바로 지우지 않고 '만료됨' 상태로 전환해 보관함 상단에 띄운다.
 * - 사용자가 그동안 갤러리 저장·공유·+7일 연장·즉시 삭제를 고를 수 있다.
 * - 만료를 확인한 시점(expiredAt)부터 [GRACE_HOURS]시간(24시간) 유예 후 자동 삭제한다.
 *   (앱 실행·보관함 진입·WorkManager 일일 정리 모두 같은 규칙으로 처리한다.)
 * - 파일링(폴더 저장) 사진(`folderId != null`, `expiresAt == null`)은 만기 없는 영구 보관으로
 *   만료 전환·유예·자동 삭제·만료 배너 대상에서 항상 제외한다([isExpirySubject]).
 */
object ExpiryPolicy {
    const val KEEP_DAYS = 7
    const val GRACE_HOURS = 24
    const val DAY_MS = 24L * 60L * 60L * 1000L
    const val GRACE_MS = GRACE_HOURS * 60L * 60L * 1000L

    /** 촬영 직후 기본 만료 시각. */
    fun defaultExpiresAt(capturedAt: Long): Long = capturedAt + KEEP_DAYS * DAY_MS

    /** 파일링(폴더 저장) 전환 시 만료 시각 — null = 만기 없음(영구 보관). */
    fun expiresAtForFiling(): Long? = null

    /** 폴더에 파일링된 사진인가. */
    fun isFiled(folderId: Long?): Boolean = folderId != null

    /** 만기 없는 영구 보관 사진인가. */
    fun isPermanent(expiresAt: Long?): Boolean = expiresAt == null

    /**
     * 만료 스캔·자동 삭제·만료 배너의 대상인가.
     * 임시 보관함(`folderId == null`)이면서 만료 시각이 있는 사진만 대상이다.
     * `folderId != null`(파일링) 또는 `expiresAt == null`(영구)은 절대 대상이 아니다.
     */
    fun isExpirySubject(folderId: Long?, expiresAt: Long?): Boolean =
        folderId == null && expiresAt != null

    /** 보관 기간 연장. 이미 지난 사진은 지금부터, 남은 사진은 기존 만료일부터 [extraDays]일 뒤. */
    fun extend(expiresAt: Long, now: Long, extraDays: Int = KEEP_DAYS): Long =
        maxOf(expiresAt, now) + extraDays * DAY_MS

    fun isExpired(expiresAt: Long?, now: Long): Boolean =
        expiresAt != null && now >= expiresAt

    /**
     * 남은 일수(올림). 만료됐거나 만기 없는 사진이면 0.
     * 예: 6일 2시간 남음 → 7? 아니오 — 6일 23시간 남음 → 7, 6일 0시간 남음 → 6.
     * 촬영 직후(7일 남음) → 7(D-7), 하루 지나면 → 6(D-6).
     */
    fun remainingDays(expiresAt: Long?, now: Long): Int {
        if (expiresAt == null) return 0
        val remaining = expiresAt - now
        if (remaining <= 0L) return 0
        return ((remaining + DAY_MS - 1L) / DAY_MS).toInt()
    }

    /** 카드에 표시하는 남은 일수 라벨. 만료됐으면 "만료됨", 만기 없음이면 "영구". */
    fun dayLabel(expiresAt: Long?, now: Long): String {
        if (expiresAt == null) return "영구"
        val days = remainingDays(expiresAt, now)
        return if (days <= 0) "만료됨" else "D-$days"
    }

    /** 만료 직전(D-1) — 남은 시간이 0보다 크고 24시간 이하. 상단 확인 배너 대상. */
    fun isExpiringSoon(expiresAt: Long?, now: Long): Boolean =
        expiresAt != null && expiresAt > now && expiresAt - now <= DAY_MS

    /** 자동 삭제(유예 종료) 시각. 만료 시각과 만료 확인 시각 중 늦은 쪽 + 24시간. */
    fun graceEndsAt(expiresAt: Long, expiredAt: Long): Long =
        maxOf(expiresAt, expiredAt) + GRACE_MS

    /** 지금 자동 삭제해야 하는가. 만기 없는(null) 사진은 절대 삭제 대상이 아니다. */
    fun isPurgeDue(expiresAt: Long?, expiredAt: Long, now: Long): Boolean {
        if (expiresAt == null) return false
        return now >= graceEndsAt(expiresAt, expiredAt)
    }
}
