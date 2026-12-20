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
    EXPIRED,

    /** 파일링(폴더)에 영구 저장된 상태 — 만기 없음, 만료 스캔·자동 삭제 대상에서 항상 제외. */
    FILED;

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
    /**
     * 만료 시각. 7일 임시 보관 사진만 값을 가지며, 파일링(폴더) 사진은 null = 만기 없음(영구 보관).
     * 기존 DB(v1)의 NOT NULL 컬럼은 Migration 1→2 에서 nullable 로 재생성한다.
     */
    val expiresAt: Long?,
    val status: String = PhotoStatus.PENDING.name,
    /** 만료를 확인('만료됨' 전환)한 시각. 유예 24시간의 기준. */
    val expiredAt: Long? = null,
    val width: Int = 0,
    val height: Int = 0,
    val sizeBytes: Long = 0L,
    /**
     * null 이면 7일 임시 보관함, non-null 이면 해당 [FilingFolderEntity.id] 폴더의 영구 파일링.
     * 파일링 전환 시 expiresAt=null, status=FILED 로 바꿔 만료·자동 삭제에서 즉시 제외한다.
     */
    val folderId: Long? = null,
    /**
     * 제품 코드(품번·모델코드) — 예: RB5154, TF5401-F, GG0061O, 49□21-145.
     * 직접 입력·수정하거나 사진 OCR 제안에서 채운다. 없으면 null. 파일링 공간에서 검색·배지로 따로 보인다.
     */
    val productCode: String? = null
) {
    val state: PhotoStatus get() = PhotoStatus.from(status)

    /** 영구 파일링(폴더 저장) 사진인가. 만료·자동 삭제·임시보관 전체 삭제 대상에서 항상 제외된다. */
    val isFiled: Boolean get() = folderId != null

    /** 만기 없는 영구 보관 사진인가. */
    val isPermanent: Boolean get() = expiresAt == null
}
