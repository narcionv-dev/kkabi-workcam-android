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

    const val EXPORT_LOT_PREFIX = "LOT_"
    const val MAX_EXPORT_LOT_LENGTH = 32

    /**
     * 내보내기(갤러리 저장·공유)에 쓰는 표시 이름.
     * LOT 가 있으면 `LOT_<정제한 LOT>.jpg` (예: `LOT_499938200010220175.jpg`),
     * 없으면 기존 파일명 규칙(`IMG_<촬영시각>.jpg`)을 그대로 쓴다.
     */
    fun exportDisplayName(
        epochMs: Long,
        lot: String?,
        zone: ZoneId = ZoneId.systemDefault()
    ): String {
        val lotPart = sanitizeLotForFileName(lot) ?: return photoFileName(epochMs, zone)
        return "$EXPORT_LOT_PREFIX$lotPart.jpg"
    }

    /**
     * 파일명에 넣을 수 있게 LOT 를 정제한다 — 공백·줄바꿈·금지 문자(`/ \ : * ? " < > |`) 등
     * 영문·숫자가 아닌 문자를 모두 제거하고 영문은 대문자로 통일하며 최대 32자로 자른다.
     * 남는 영문·숫자가 없으면 null.
     */
    fun sanitizeLotForFileName(lot: String?): String? {
        if (lot.isNullOrEmpty()) return null
        val cleaned = lot.uppercase()
            .filter { it in 'A'..'Z' || it in '0'..'9' }
            .take(MAX_EXPORT_LOT_LENGTH)
        return cleaned.takeIf { it.isNotEmpty() }
    }

    /**
     * 같은 이름이 이미 있으면 `이름_2.jpg`, `이름_3.jpg` … 처럼 번호를 붙인다.
     * 999개까지 겹치면 타임스탬프를 덧붙인 이름으로 피한다.
     */
    fun uniqueFileName(name: String, exists: (String) -> Boolean): String {
        if (!exists(name)) return name
        val dot = name.lastIndexOf('.')
        val stem = if (dot > 0) name.substring(0, dot) else name
        val extension = if (dot > 0) name.substring(dot) else ""
        for (index in 2 until 1000) {
            val candidate = "${stem}_$index$extension"
            if (!exists(candidate)) return candidate
        }
        return "${stem}_${System.currentTimeMillis()}$extension"
    }

    fun formatDateTime(epochMs: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        displayDateTimeFormatter.format(Instant.ofEpochMilli(epochMs).atZone(zone))

    fun formatDate(epochMs: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        displayDateFormatter.format(Instant.ofEpochMilli(epochMs).atZone(zone))

    fun formatTime(epochMs: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        displayTimeFormatter.format(Instant.ofEpochMilli(epochMs).atZone(zone))

    fun formatFull(epochMs: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        displayFullFormatter.format(Instant.ofEpochMilli(epochMs).atZone(zone))
}
