package com.kkabi.workcam.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * 파일링(폴더별) 공간의 폴더. `photos.folderId` 가 이 id 를 가리키는 사진은 만기 없는 영구 보관이다.
 *
 * - 기본 폴더(`isDefault=true`, 이름 "기본 폴더")가 항상 1개 존재하며 삭제할 수 없다(이름 변경은 가능).
 * - 사용자는 새 폴더를 추가·이름 변경·삭제할 수 있고, 삭제 시 소속 사진(원본·썸네일·DB 행)도 함께 정리한다.
 * - [keywords] 는 쉼표로 구분된 자동 분류 키워드 원문(예: "테, 프레임, 브릿지, RB").
 *   사진에서 읽은 온디바이스 OCR 텍스트와 비교해 이 폴더를 추천하는 데 쓴다(비어 있으면 추천 대상에서 빠진다).
 */
@Entity(tableName = "folders")
data class FilingFolderEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val name: String,
    val createdAt: Long,
    val isDefault: Boolean = false,
    /** 자동 분류 키워드 원문(쉼표 구분). v2→v3 마이그레이션에서 빈 문자열로 추가된다. */
    val keywords: String = ""
)
