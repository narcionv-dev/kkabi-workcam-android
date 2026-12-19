package com.kkabi.workcam.domain

/**
 * 연속 촬영 묶음(빠른 분류 카드 세션) 순수 규칙 — Android 의존 없음.
 *
 * - 셔터를 여러 번 눌러 찍은 사진 ID 를 촬영 순서대로 누적한다(같은 ID 중복 무시).
 * - 카드 닫기(×)·일괄 처리(삭제·7일 보관·갤러리 저장)로 빠진 ID 는 묶음에서 제거한다.
 * - 보관함 DB 에서 사라진 ID 는 [retainExisting] 으로 걸러낸다.
 * - 공유 버튼은 [shareIds] 로 이번 묶음의 ID 를 모두 넘겨 N장 한꺼번에 공유한다.
 */
object CaptureSessionPolicy {

    /** 새 촬영본을 촬영 순서대로 누적한다. 이미 묶음에 있으면 그대로 둔다. */
    fun add(ids: List<Long>, photoId: Long): List<Long> =
        if (photoId in ids) ids else ids + photoId

    /** 지정한 ID(삭제·보관·갤러리 저장으로 정리된 사진)를 묶음에서 제거하고 나머지 순서는 유지한다. */
    fun remove(ids: List<Long>, removedIds: Collection<Long>): List<Long> =
        if (removedIds.isEmpty()) ids else ids.filterNot { it in removedIds }

    /** 보관함(DB)에 아직 살아 있는 사진만 촬영 순서대로 남긴다. */
    fun retainExisting(ids: List<Long>, existingIds: Collection<Long>): List<Long> =
        if (ids.isEmpty()) ids else ids.filter { it in existingIds }

    /** 공유 시트에 넘길 사진 ID 목록 — 중복 제거, 보관함에 살아 있는 사진만, 촬영 순서 유지. */
    fun shareIds(ids: List<Long>, existingIds: Collection<Long>): List<Long> =
        retainExisting(ids.distinct(), existingIds)

    /** 2장 이상 연속 촬영했을 때 표시할 배지 문구. 1장 이하면 배지 없음(null). */
    fun batchLabel(count: Int): String? =
        if (count >= 2) "연속 촬영 ${count}장" else null

    /** 카드 닫기(×) — 묶음 전체를 비우고 새 묶음 촬영을 시작할 수 있게 한다. */
    fun <T> clear(@Suppress("UNUSED_PARAMETER") ids: List<T>): List<T> = emptyList()

    /** 묶음이 2장 이상이면 공유 버튼에 건수를 표시한다. */
    fun shareLabel(count: Int): String =
        if (count >= 2) "공유(${count}장)" else "공유"
}
