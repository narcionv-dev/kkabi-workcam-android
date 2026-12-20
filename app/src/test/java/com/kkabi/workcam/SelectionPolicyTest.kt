package com.kkabi.workcam

import com.kkabi.workcam.domain.SelectionPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 다중 선택 목록 규칙 — 필터·검색 변경 시 화면에 보이지 않는 선택 ID 를 남기지 않는다. */
class SelectionPolicyTest {

    @Test
    fun retainVisible_dropsIdsOutsideCurrentVisibleList() {
        assertEquals(setOf(2L, 3L), SelectionPolicy.retainVisible(setOf(1L, 2L, 3L), listOf(2L, 3L, 4L)))
        assertEquals(emptySet<Long>(), SelectionPolicy.retainVisible(setOf(1L), listOf(2L)))
        assertEquals(emptySet<Long>(), SelectionPolicy.retainVisible(emptySet(), listOf(1L, 2L)))
        assertTrue(SelectionPolicy.retainVisible(setOf(1L), emptyList()).isEmpty())
    }

    @Test
    fun toggleAll_selectsVisibleOrClearsWhenAllSelected() {
        assertEquals(setOf(1L, 2L), SelectionPolicy.toggleAll(emptySet(), listOf(1L, 2L)))
        assertEquals(emptySet<Long>(), SelectionPolicy.toggleAll(setOf(1L, 2L), listOf(1L, 2L)))
        assertEquals(setOf(1L, 2L), SelectionPolicy.toggleAll(setOf(1L), listOf(1L, 2L)))
        assertEquals(emptySet<Long>(), SelectionPolicy.toggleAll(setOf(9L), emptyList()))
    }

    @Test
    fun selectedVisible_onlyReturnsVisibleSelectedIdsInOrder() {
        assertEquals(
            listOf(3L, 2L),
            SelectionPolicy.selectedVisible(setOf(1L, 2L, 3L), listOf(3L, 4L, 2L))
        )
        assertEquals(emptyList<Long>(), SelectionPolicy.selectedVisible(setOf(1L), listOf(2L)))
    }
}
