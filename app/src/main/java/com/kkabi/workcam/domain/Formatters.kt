package com.kkabi.workcam.domain

import java.util.Locale
import kotlin.math.roundToInt

/** 파일 크기 표시(순수). */
fun formatBytes(bytes: Long): String {
    if (bytes < 0) return "0 B"
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024) return String.format(Locale.KOREA, "%.0f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024) return String.format(Locale.KOREA, "%.1f MB", mb)
    return String.format(Locale.KOREA, "%.2f GB", mb / 1024.0)
}

/** 남은 시간을 짧게: "3시간", "25분", "방금". 만료됐으면 "만료됨". */
fun formatRemainingShort(remainingMs: Long): String {
    if (remainingMs <= 0L) return "만료됨"
    val minutes = (remainingMs / 60_000L).toInt()
    if (minutes < 1) return "1분 미만"
    if (minutes < 60) return "${minutes}분"
    val hours = minutes / 60
    if (hours < 24) return "${hours}시간"
    val days = remainingMs.toDouble() / ExpiryPolicy.DAY_MS.toDouble()
    val rounded = (days * 10).roundToInt() / 10.0
    return if (rounded % 1.0 == 0.0) "${rounded.toInt()}일" else String.format(Locale.KOREA, "%.1f일", rounded)
}
