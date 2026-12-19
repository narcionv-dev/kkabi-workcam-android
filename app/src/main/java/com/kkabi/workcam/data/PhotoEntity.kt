package com.kkabi.workcam.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/** 보관함 사진 상태. */
enum class PhotoStatus {
    /** 촬영 직후 — 아직 분류(삭제/보관/갤러리)하지 않은 상태. 7일 만료는 동일하게 적용된다. */
    PENDING,

    /** 7일 임시보관으로 확정된 상태. */
    TEMP,

    /** 만료 시각이 지나 '처리 대기' 중인 상태(유예 24시간). 내보내기·공유·+7일 연장·삭제 가능. */
    EXPIRED;

    companion object {
        fun from(name: String): PhotoStatus = entries.firstOrNull { it.name == name } ?: TEMP
    }
}

/**
 * Room 메타데이터. 원본 파일은 앱 내부 filesDir/workcam/, 썸네일은 filesDir/workcam_thumbs/ 에 있다.
 * 자동 삭제 시 원본·썸네일·이 행을 함께 지운다.
 */
@Entity(tableName = "photos")
data class PhotoEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    /** filesDir/workcam/ 기준 파일 이름. */
    val fileName: String,
    /** filesDir/workcam_thumbs/ 기준 파일 이름. */
    val thumbName: String,
    val capturedAt: Long,
    val expiresAt: Long,
    val status: String = PhotoStatus.PENDING.name,
    /** 만료를 확인('만료됨' 전환)한 시각. 유예 24시간의 기준. */
    val expiredAt: Long? = null,
    val width: Int = 0,
    val height: Int = 0,
    val sizeBytes: Long = 0L
) {
    val state: PhotoStatus get() = PhotoStatus.from(status)
}
