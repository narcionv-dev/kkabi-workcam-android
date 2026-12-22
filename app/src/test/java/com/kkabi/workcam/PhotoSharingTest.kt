package com.kkabi.workcam

import com.kkabi.workcam.share.PhotoSharing
import com.kkabi.workcam.share.ShareIntentFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    @Test
    fun prepareShareFiles_copiesLotName_andKeepsPlainNameWithoutCopy() {
        val source = tempFolder.newFolder("source")
        val shareDir = File(tempFolder.root, "workcam_share")
        val lotPhoto = File(source, "IMG_1.jpg").apply { writeText("lot-photo") }
        val plainPhoto = File(source, "IMG_2.jpg").apply { writeText("plain-photo") }
        val missing = File(source, "IMG_missing.jpg")

        val prepared = PhotoSharing.prepareShareFiles(
            listOf(
                PhotoSharing.ShareItem(lotPhoto, "LOT_499938200010220175.jpg"),
                PhotoSharing.ShareItem(plainPhoto, "IMG_2.jpg"),
                PhotoSharing.ShareItem(missing, "LOT_MISSING.jpg")
            ),
            shareDir,
            now = 1_800_000_000_000L
        )

        assertEquals(2, prepared.size)
        val lotCopy = prepared[0]
        assertEquals(shareDir, lotCopy.parentFile)
        assertEquals("LOT_499938200010220175.jpg", lotCopy.name)
        assertEquals("lot-photo", lotCopy.readText())
        // 이름이 같은 일반 사진은 복사하지 않고 원본을 그대로 공유한다.
        assertEquals(plainPhoto, prepared[1])
        assertFalse(File(shareDir, "LOT_MISSING.jpg").exists())
    }

    @Test
    fun prepareShareFiles_duplicateLotGetsNumberedSuffix() {
        val source = tempFolder.newFolder("source-dup")
        val shareDir = File(tempFolder.root, "workcam_share_dup")
        val first = File(source, "IMG_1.jpg").apply { writeText("first") }
        val second = File(source, "IMG_2.jpg").apply { writeText("second") }
        val items = listOf(
            PhotoSharing.ShareItem(first, "LOT_L007MGZ2HM.jpg"),
            PhotoSharing.ShareItem(second, "LOT_L007MGZ2HM.jpg")
        )

        val once = PhotoSharing.prepareShareFiles(items, shareDir)
        assertEquals(listOf("LOT_L007MGZ2HM.jpg", "LOT_L007MGZ2HM_2.jpg"), once.map { it.name })

        // 같은 LOT 를 다시 공유하면 이미 있는 이름은 피하고 다음 번호를 쓴다.
        val twice = PhotoSharing.prepareShareFiles(items.take(1), shareDir)
        assertEquals("LOT_L007MGZ2HM_3.jpg", twice.single().name)
    }

    @Test
    fun purgeStaleShareFiles_deletesOnlyOldCacheFiles() {
        val shareDir = tempFolder.newFolder("workcam_share_stale")
        val now = 1_800_000_000_000L
        val old = File(shareDir, "LOT_OLD.jpg").apply { writeText("old") }
        val fresh = File(shareDir, "LOT_NEW.jpg").apply { writeText("new") }
        old.setLastModified(now - PhotoSharing.SHARE_CACHE_TTL_MS - 1_000L)
        fresh.setLastModified(now - 1_000L)

        val deleted = PhotoSharing.purgeStaleShareFiles(shareDir, now = now)

        assertEquals(1, deleted)
        assertFalse(old.exists())
        assertTrue(fresh.exists())
    }
}
