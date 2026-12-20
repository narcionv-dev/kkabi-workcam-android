package com.kkabi.workcam.domain

import com.kkabi.workcam.data.PhotoEntity
import com.kkabi.workcam.data.PhotoStatus

/**
 * 보관함 '전체 삭제' 규칙(순수 계산 — Android 의존 없음).
 *
 * - 만료 시각·상태(PENDING/TEMP/EXPIRED)와 상관없이 임시 보관함(7일)의 모든 사진이 대상이다.
 * - 파일링(폴더)에 영구 저장한 사진(folderId != null / FILED)은 절대 대상이 아니다.
 * - 갤러리로 내보내져 이미 보관함에서 빠진 사진(DB 행 없음)은 대상이 아니다 — 보관함만 깔끔히 비운다.
 * - 실수 방지를 위해 대상 건수를 버튼·확인 문구에 명시하고, 취소/삭제 두 선택지만 제공한다.
 */
object DeleteAllPolicy {

    /** 대상 상태 — 임시 보관함의 상태만. 파일링(FILED)은 제외. */
    val targetStatuses: Set<PhotoStatus> = setOf(
        PhotoStatus.PENDING,
        PhotoStatus.TEMP,
        PhotoStatus.EXPIRED
    )

    /** 보관함에 삭제할 사진이 1장 이상 있을 때만 전체 삭제 버튼을 활성화한다. */
    fun canDeleteAll(vaultCount: Int): Boolean = vaultCount > 0

    /** 전체 삭제 대상 ID — 파일링 공간(folderId != null) 사진은 제외하고 모든 임시보관 사진. */
    fun targetIds(photos: List<PhotoEntity>): List<Long> =
        photos.filter { it.folderId == null && it.state in targetStatuses }.map { it.id }

    fun dialogTitle(): String = "임시보관 전체 삭제"

    /** 확인 버튼 문구 — 대상 건수를 함께 보여 실수 삭제를 막는다. */
    fun confirmLabel(count: Int): String = "전체 삭제(${count}장)"

    fun confirmMessage(count: Int): String =
        "임시보관 사진 ${count}장을 만료·상태와 관계없이 모두 삭제할까요?\n" +
            "원본·썸네일·기록이 함께 삭제되며 되돌릴 수 없습니다.\n" +
            "파일링(폴더)에 저장한 사진과 갤러리에 저장해 보관함에서 빠진 사진은 그대로 남습니다."

    fun resultMessage(deleted: Int): String =
        if (deleted > 0) "보관함 사진 ${deleted}장을 모두 삭제했습니다."
        else "삭제할 임시보관 사진이 없습니다."
}
