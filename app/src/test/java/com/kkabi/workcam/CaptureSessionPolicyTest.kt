package com.kkabi.workcam

import com.kkabi.workcam.domain.CaptureSessionPolicy
import com.kkabi.workcam.share.ShareIntentFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 연속 촬영 묶음(빠른 분류 카드 세션) 정책 테스트.
 * - 촬영할 때마다 세션에 누적(중복 방지, 촬영 순서 유지)
 * - 삭제·보관·갤러리 저장으로 정리된 ID 제거, DB 에서 사라진 ID 자동 필터링
 * - 카드 닫기(×) 시 묶음 전체 초기화
 * - 공유 시 이번 묶음의 모든 ID 를 넘겨 ACTION_SEND_MULTIPLE 로 N장 한꺼번에 공유
 */
class CaptureSessionPolicyTest {

    @Test
    fun add_accumulatesInCaptureOrder_andIgnoresDuplicates() {
        var session = emptyList<Long>()
        session = CaptureSessionPolicy.add(session, 10L)
        session = CaptureSessionPolicy.add(session, 11L)
        session = CaptureSessionPolicy.add(session, 12L)
        assertEquals(listOf(10L, 11L, 12L), session)

        // 같은 촬영본이 다시 들어와도 중복 누적하지 않는다.
        assertEquals(listOf(10L, 11L, 12L), CaptureSessionPolicy.add(session, 11L))
    }

    @Test
    fun remove_clearsOnlyProcessedIds_andKeepsCaptureOrder() {
        val session = listOf(10L, 11L, 12L)

        // 즉시 삭제·7일 보관·갤러리 저장은 해당 ID 만 묶음에서 뺀다.
        assertEquals(listOf(10L, 12L), CaptureSessionPolicy.remove(session, listOf(11L)))
        // 묶음 전체가 한꺼번에 정리되면 빈 묶음이 된다.
        assertEquals(emptyList<Long>(), CaptureSessionPolicy.remove(session, listOf(10L, 11L, 12L)))
        // 묶음과 무관한 ID 는 아무 영향을 주지 않는다.
        assertEquals(session, CaptureSessionPolicy.remove(session, listOf(99L)))
    }

    @Test
    fun retainExisting_filtersOutPhotosGoneFromVaultDb() {
        val session = listOf(10L, 11L, 12L)

        // 보관함에서 11번만 삭제된 경우
        assertEquals(listOf(10L, 12L), CaptureSessionPolicy.retainExisting(session, setOf(10L, 12L)))
        // 전체 삭제·만료 정리로 모두 사라진 경우
        assertTrue(CaptureSessionPolicy.retainExisting(session, emptySet()).isEmpty())
        // 아무것도 사라지지 않았으면 순서 그대로
        assertEquals(session, CaptureSessionPolicy.retainExisting(session, setOf(10L, 11L, 12L, 13L)))
    }

    @Test
    fun shareIds_passesWholeSessionForMultiShare() {
        val session = listOf(10L, 11L, 12L)

        // 공유는 보관함에 살아 있는 이번 묶음 ID 모두를 촬영 순서대로 넘긴다.
        val shareIds = CaptureSessionPolicy.shareIds(session, setOf(10L, 11L, 12L, 99L))
        assertEquals(listOf(10L, 11L, 12L), shareIds)

        // 그 ID 들이 ShareIntentFactory 에서 N장 한꺼번에 공유되는 SEND_MULTIPLE 로 이어진다.
        val uris = shareIds.map { "content://com.kkabi.workcam.fileprovider/workcam/IMG_$it.jpg" }
        val request = ShareIntentFactory.createRequest(uris)
        assertTrue("2장 이상은 ACTION_SEND_MULTIPLE 이어야 한다", request.isMultiple)
        assertEquals(ShareIntentFactory.ACTION_SEND_MULTIPLE, request.action)
        assertEquals(uris, request.uriStrings)
        assertTrue(request.grantReadUriPermission)

        // 중복 ID 는 한 번만 공유한다.
        assertEquals(
            listOf(10L, 11L),
            CaptureSessionPolicy.shareIds(listOf(10L, 11L, 10L), setOf(10L, 11L))
        )
    }

    @Test
    fun shareIds_singlePhotoStaysSingleSend() {
        val shareIds = CaptureSessionPolicy.shareIds(listOf(10L), setOf(10L))
        assertEquals(listOf(10L), shareIds)

        val request = ShareIntentFactory.createRequest(
            listOf("content://com.kkabi.workcam.fileprovider/workcam/IMG_10.jpg")
        )
        assertFalse(request.isMultiple)
        assertEquals(ShareIntentFactory.ACTION_SEND, request.action)
    }

    @Test
    fun clear_resetsSessionForNextCaptureGroup() {
        val session = listOf(10L, 11L, 12L)

        // 빠른 분류 카드 × — 묶음을 비우고 다음 촬영은 새 묶음으로 시작한다.
        val cleared = CaptureSessionPolicy.clear(session)
        assertTrue(cleared.isEmpty())

        // 비운 뒤 새로 찍은 사진만 새 묶음에 들어간다.
        assertEquals(listOf(20L), CaptureSessionPolicy.add(cleared, 20L))
        assertEquals(listOf(20L, 21L), CaptureSessionPolicy.add(CaptureSessionPolicy.add(cleared, 20L), 21L))
    }

    @Test
    fun labels_describeBatchOnlyWhenTwoOrMorePhotos() {
        assertNull(CaptureSessionPolicy.batchLabel(0))
        assertNull(CaptureSessionPolicy.batchLabel(1))
        assertEquals("연속 촬영 2장", CaptureSessionPolicy.batchLabel(2))
        assertEquals("연속 촬영 5장", CaptureSessionPolicy.batchLabel(5))

        assertEquals("공유", CaptureSessionPolicy.shareLabel(0))
        assertEquals("공유", CaptureSessionPolicy.shareLabel(1))
        assertEquals("공유(2장)", CaptureSessionPolicy.shareLabel(2))
        assertEquals("공유(4장)", CaptureSessionPolicy.shareLabel(4))
    }

    @Test
    fun consecutiveCaptureFlow_accumulateThenDismissAndRestart() {
        // 1) 연속 3장 촬영
        var session = emptyList<Long>()
        listOf(1L, 2L, 3L).forEach { session = CaptureSessionPolicy.add(session, it) }
        assertEquals(listOf(1L, 2L, 3L), session)

        // 2) 스트립에서 2번 사진만 묶음에서 빼기
        session = CaptureSessionPolicy.remove(session, listOf(2L))
        assertEquals(listOf(1L, 3L), session)

        // 3) 공유 → 남은 2장을 한꺼번에 전달
        assertEquals(listOf(1L, 3L), CaptureSessionPolicy.shareIds(session, setOf(1L, 2L, 3L)))

        // 4) 7일 보관 → 묶음에서 모두 빠짐
        session = CaptureSessionPolicy.remove(session, session)
        assertTrue(session.isEmpty())

        // 5) 새 묶음 촬영 후 × 닫기
        session = CaptureSessionPolicy.add(session, 4L)
        session = CaptureSessionPolicy.add(session, 5L)
        session = CaptureSessionPolicy.clear(session)
        assertTrue(session.isEmpty())
    }
}
