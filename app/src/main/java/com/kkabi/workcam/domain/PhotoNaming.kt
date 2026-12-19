package com.kkabi.workcam.domain

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** 사진 파일 이름·표시용 날짜 형식(순수 함수). */
object PhotoNaming {
    private val baseFormatter = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss_SSS", Locale.US)
    private val displayDateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd (E) HH:mm", Locale.KOREAN)
    private val displayDateFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd (E)", Locale.KOREAN)
    private val displayTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.KOREAN)
    private val displayFullFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd (E) HH:mm:ss", Locale.KOREAN)

    fun baseName(epochMs: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        val formatted = baseFormatter.format(Instant.ofEpochMilli(epochMs).atZone(zone))
        return "IMG_$formatted"
    }

    fun photoFileName(epochMs: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        baseName(epochMs, zone) + ".jpg"

    fun thumbFileName(epochMs: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        baseName(epochMs, zone) + ".thumb.jpg"

    /** 갤러리(MediaStore)에 저장할 때 쓰는 표시 이름. */
    fun galleryDisplayName(epochMs: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        photoFileName(epochMs, zone)

    fun formatDateTime(epochMs: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        displayDateTimeFormatter.format(Instant.ofEpochMilli(epochMs).atZone(zone))

    fun formatDate(epochMs: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        displayDateFormatter.format(Instant.ofEpochMilli(epochMs).atZone(zone))

    fun formatTime(epochMs: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        displayTimeFormatter.format(Instant.ofEpochMilli(epochMs).atZone(zone))

    fun formatFull(epochMs: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        displayFullFormatter.format(Instant.ofEpochMilli(epochMs).atZone(zone))
}
