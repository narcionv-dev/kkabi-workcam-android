package com.kkabi.workcam.domain

/**
 * 다중 선택 목록 규칙 — 순수 Kotlin(Android 의존 없음).
 *
 * 필터·검색·폴더를 바꿔 화면에 보이는 목록이 달라지면, 화면에 보이지 않는 선택 ID 가 남지 않도록
 * 현재 보이는 목록과의 교집합만 유지한다.
 */
object SelectionPolicy {

    /** 선택 중인 ID 중 지금 화면에 보이는 ID 만 남긴다. */
    fun retainVisible(selected: Set<Long>, visibleIds: Collection<Long>): Set<Long> {
        if (selected.isEmpty()) return emptySet()
        val visible = visibleIds.toSet()
        return selected.filterTo(LinkedHashSet()) { it in visible }
    }

    /** 전체 선택/전체 해제 — 보이는 항목을 모두 선택했으면 비우고, 아니면 보이는 항목 전체를 선택한다. */
    fun toggleAll(selected: Set<Long>, visibleIds: Collection<Long>): Set<Long> {
        val visible = visibleIds.toSet()
        if (visible.isEmpty()) return emptySet()
        return if (selected.containsAll(visible)) emptySet() else visible
    }

    /** 화면에 보이는 목록에서 선택된 ID 만 동작 대상으로 고른다. */
    fun selectedVisible(selected: Set<Long>, visible: List<Long>): List<Long> =
        visible.filter { it in selected }
}
