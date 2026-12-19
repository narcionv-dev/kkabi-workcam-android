package com.kkabi.workcam

import com.kkabi.workcam.share.ShareIntentFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 다른 앱 공유 Intent 생성 로직(순수 명세) 테스트.
 * - 1장 → ACTION_SEND, 여러 장 → ACTION_SEND_MULTIPLE
 * - 이미지 MIME 타입, 읽기 권한 플래그, URI 목록 정리
 */
class ShareIntentFactoryTest {

    private val uri1 = "content://com.kkabi.workcam.fileprovider/workcam_photos/IMG_1.jpg"
    private val uri2 = "content://com.kkabi.workcam.fileprovider/workcam_photos/IMG_2.jpg"

    @Test
    fun singlePhoto_usesSendWithReadPermission() {
        val request = ShareIntentFactory.createRequest(listOf(uri1))
        assertEquals("android.intent.action.SEND", request.action)
        assertEquals(ShareIntentFactory.ACTION_SEND, request.action)
        assertEquals("image/jpeg", request.mimeType)
        assertEquals(listOf(uri1), request.uriStrings)
        assertTrue(request.grantReadUriPermission)
        assertFalse(request.isMultiple)
        assertEquals("업무용 사진", request.clipLabel)
        assertEquals(ShareIntentFactory.GRANT_MODE_CHOOSER_CLIP_DATA, request.grantMode)
    }

    @Test
    fun multiplePhotos_usesSendMultipleWithChooserClipDataGrantOnly() {
        val request = ShareIntentFactory.createRequest(listOf(uri1, uri2))
        assertTrue(request.isMultiple)
        assertTrue(request.grantReadUriPermission)
        // 사전 grantUriPermission 없이 chooser + ClipData 로만 권한을 준다
        assertEquals("chooser_clip_data", request.grantMode)
        assertEquals(ShareIntentFactory.GRANT_MODE_CHOOSER_CLIP_DATA, request.grantMode)
    }

    @Test
    fun multiplePhotos_usesSendMultipleAndKeepsOrder() {
        val request = ShareIntentFactory.createRequest(listOf(uri1, uri2))
        assertEquals("android.intent.action.SEND_MULTIPLE", request.action)
        assertTrue(request.isMultiple)
        assertEquals(listOf(uri1, uri2), request.uriStrings)
        assertTrue(request.grantReadUriPermission)
    }

    @Test
    fun duplicateUris_areCollapsedSoSingleTargetUsesSend() {
        val request = ShareIntentFactory.createRequest(listOf(uri1, " $uri1 "))
        assertEquals(1, request.uriStrings.size)
        assertEquals(ShareIntentFactory.ACTION_SEND, request.action)
    }

    @Test
    fun blankUris_areIgnored() {
        val request = ShareIntentFactory.createRequest(listOf("", "  ", uri1, uri2))
        assertEquals(listOf(uri1, uri2), request.uriStrings)
        assertEquals(ShareIntentFactory.ACTION_SEND_MULTIPLE, request.action)
    }

    @Test
    fun emptyList_throws() {
        assertThrows(IllegalArgumentException::class.java) {
            ShareIntentFactory.createRequest(emptyList())
        }
        assertThrows(IllegalArgumentException::class.java) {
            ShareIntentFactory.createRequest(listOf(" ", ""))
        }
    }

    @Test
    fun customMimeTypeAndLabel_arePreserved() {
        val request = ShareIntentFactory.createRequest(
            uriStrings = listOf(uri1),
            mimeType = "image/*",
            clipLabel = "사진"
        )
        assertEquals("image/*", request.mimeType)
        assertEquals("사진", request.clipLabel)
    }

    @Test
    fun fileProviderAuthorityConvention_matchesManifestPlaceholder() {
        // AndroidManifest 의 android:authorities="${applicationId}.fileprovider" 와 같은 규칙
        val applicationId = "com.kkabi.workcam"
        assertEquals("com.kkabi.workcam.fileprovider", "$applicationId.fileprovider")
        assertTrue(uri1.startsWith("content://$applicationId.fileprovider/"))
    }
}
