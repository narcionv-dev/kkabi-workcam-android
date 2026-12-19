package com.kkabi.workcam

import com.kkabi.workcam.share.PhotoSharing
import com.kkabi.workcam.share.ShareIntentFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * 공유 파일 선별(PhotoSharing)과 권한 범위 정책 테스트.
 * - 존재하는 파일만 순서대로 공유 대상에 포함(디렉터리·사라진 파일 제외)
 * - 읽기 권한은 chooser + ClipData + FLAG_GRANT_READ_URI_PERMISSION 으로만 부여
 */
class PhotoSharingTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun shareableFiles_keepsOnlyExistingFilesInOrder() {
        val root = tempFolder.newFolder("share")
        val first = File(root, "IMG_1.jpg").apply { writeText("1") }
        val second = File(root, "IMG_2.jpg").apply { writeText("2") }
        val missing = File(root, "IMG_missing.jpg")
        val directory = File(root, "subdir").apply { mkdirs() }

        val result = PhotoSharing.shareableFiles(listOf(first, missing, directory, second))

        assertEquals(listOf(first, second), result)
    }

    @Test
    fun shareableFiles_emptyWhenNothingExists() {
        val root = tempFolder.newFolder("share-empty")
        val missing = File(root, "nope.jpg")

        assertTrue(PhotoSharing.shareableFiles(emptyList()).isEmpty())
        assertTrue(PhotoSharing.shareableFiles(listOf(missing)).isEmpty())
    }

    @Test
    fun shareScope_isGrantedOnlyThroughChooserAndClipData() {
        // 사전에 queryIntentActivities + grantUriPermission 으로 모든 앱에 뿌리지 않고
        // chooser + ClipData + 읽기 권한 플래그 조합만 사용한다.
        val request = ShareIntentFactory.createRequest(
            listOf("content://com.kkabi.workcam.fileprovider/workcam_photos/IMG_1.jpg")
        )
        assertEquals(ShareIntentFactory.GRANT_MODE_CHOOSER_CLIP_DATA, request.grantMode)
        assertTrue(request.grantReadUriPermission)
        assertEquals(ShareIntentFactory.CHOOSER_TITLE, "사진 공유")
        assertEquals(ShareIntentFactory.DEFAULT_CLIP_LABEL, request.clipLabel)
    }
}
