package com.kkabi.workcam

import com.kkabi.workcam.data.FolderResult
import com.kkabi.workcam.data.FilingFolderEntity
import com.kkabi.workcam.data.PhotoEntity
import com.kkabi.workcam.data.PhotoRepository
import com.kkabi.workcam.data.PhotoStatus
import com.kkabi.workcam.domain.ExpiryPolicy
import com.kkabi.workcam.domain.PhotoNaming
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * 파일링(폴더) 공간 · 제품 코드 저장 로직 테스트.
 *
 * - 임시 보관 사진(만료됨 포함)을 폴더로 옮기면 영구 파일링(expiresAt=null, FILED)으로 바뀌고
 *   만료 스캔·자동 삭제·임시보관 전체 삭제에서 절대 지워지지 않는다
 * - 폴더 추가·이름 변경·삭제(소속 사진 파일/DB 동시 정리), 기본 폴더 삭제 금지
 * - 제품 코드 저장·수정·정리(대문자/공백/빈 값 → null)
 * - 갤러리 내보내기: 임시보관 사진은 내부본 삭제, 파일링 사진은 폴더에 유지
 */
class PhotoRepositoryFilingTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val now = 1_800_000_000_000L
    private val day = ExpiryPolicy.DAY_MS

    private fun photo(
        id: Long,
        status: PhotoStatus = PhotoStatus.TEMP,
        expiresAt: Long? = now + 3 * day,
        expiredAt: Long? = null,
        folderId: Long? = null,
        productCode: String? = null,
        capturedAt: Long = (expiresAt ?: now) - 7 * day
    ) = PhotoEntity(
        id = id,
        fileName = "IMG_$id.jpg",
        thumbName = "IMG_$id.thumb.jpg",
        capturedAt = capturedAt,
        expiresAt = expiresAt,
        status = status.name,
        expiredAt = expiredAt,
        width = 1600,
        height = 1200,
        sizeBytes = 100_000L,
        folderId = folderId,
        productCode = productCode
    )

    private fun seedFiles(root: File, photos: List<PhotoEntity>) {
        photos.forEach { photo ->
            File(root, photo.fileName).writeText("original-${photo.id}")
            File(root, photo.thumbName).writeText("thumb-${photo.id}")
        }
    }

    private fun defaultFolder(id: Long = 1L) =
        FilingFolderEntity(id = id, name = "기본 폴더", createdAt = 1L, isDefault = true)

    @Test
    fun filePhotos_convertsTempToPermanentExcludesFromExpiry_andSavesProductCode() = runBlocking {
        val root = tempFolder.newFolder("filing-convert")
        // 3번은 이미 만료(유예 종료 직전) 상태였지만 폴더로 옮기면 즉시 만료 대상에서 빠져야 한다.
        val photos = listOf(
            photo(1, PhotoStatus.PENDING, expiresAt = now + 6 * day),
            photo(2, PhotoStatus.TEMP, expiresAt = now + day),
            photo(3, PhotoStatus.EXPIRED, expiresAt = now - 3 * day, expiredAt = now - 3 * day)
        )
        seedFiles(root, photos)
        val dao = FakePhotoDao(photos)
        val folders = FakeFilingFolderDao(listOf(defaultFolder()))
        val files = FakePhotoFiles(root)
        val repository = PhotoRepository(dao, folders, files, FakeGalleryExport(), clock = { now })

        val changed = repository.filePhotos(listOf(1L, 2L, 3L), folderId = 1L, productCode = "  rb5154 ")

        assertEquals(3, changed)
        listOf(1L, 2L, 3L).forEach { id ->
            val row = dao.rows.getValue(id)
            assertEquals("폴더로 옮긴 사진은 folderId 가 저장된다", 1L, row.folderId)
            assertEquals(PhotoStatus.FILED.name, row.status)
            assertNull("파일링 사진은 만료 시각이 없다(만기 없음)", row.expiresAt)
            assertNull("만료 기록도 지운다", row.expiredAt)
            assertEquals("제품 코드는 대문자로 정리해 저장", "RB5154", row.productCode)
            assertTrue(row.isFiled)
            assertTrue(row.isPermanent)
        }
        assertTrue("임시 보관함 목록이 비어야 한다", dao.getAllTemp().isEmpty())
        assertTrue("만료됨 임시보관 조회에도 없어야 한다", dao.getExpiredTemp().isEmpty())

        // 이제 만료 스캔을 돌려도 파일링 사진은 절대 만료·삭제되지 않는다.
        val scan = repository.scanAndPurgeExpired()
        assertEquals(0, scan.markedExpired)
        assertEquals(0, scan.purged)
        assertEquals(3, dao.rows.size)
        assertTrue(files.deletedPhotos.isEmpty())
        photos.forEach { assertTrue(File(root, it.fileName).isFile) }
    }

    @Test
    fun scanAndPurgeExpired_purgesDueTempPhoto_butNeverFiledPhoto() = runBlocking {
        val root = tempFolder.newFolder("filing-stale")
        // 1번: 데이터가 잘못 남아있더라도 folderId 가 있으면 절대 삭제하면 안 된다.
        // 2번: 진짜 임시보관 만료(유예 종료) 사진 → 자동 삭제되어야 한다.
        val staleFiled = photo(
            id = 1, status = PhotoStatus.EXPIRED,
            expiresAt = now - 3 * day, expiredAt = now - 3 * day, folderId = 1L
        )
        val dueTemp = photo(
            id = 2, status = PhotoStatus.EXPIRED,
            expiresAt = now - 3 * day, expiredAt = now - 3 * day
        )
        val dueForMarking = photo(id = 3, status = PhotoStatus.TEMP, expiresAt = now - 1_000L)
        val photos = listOf(staleFiled, dueTemp, dueForMarking)
        seedFiles(root, photos)
        val dao = FakePhotoDao(photos)
        val folders = FakeFilingFolderDao(listOf(defaultFolder()))
        val files = FakePhotoFiles(root)
        val repository = PhotoRepository(dao, folders, files, FakeGalleryExport(), clock = { now })

        val scan = repository.scanAndPurgeExpired()

        assertEquals("만료 시각이 지난 임시보관 1장만 만료됨으로 전환", 1, scan.markedExpired)
        assertEquals("유예가 끝난 임시보관 1장만 자동 삭제", 1, scan.purged)
        assertTrue("파일링 사진(1번)은 남아 있어야 한다", dao.rows.containsKey(1L))
        assertFalse("유예 종료 임시보관(2번)은 삭제", dao.rows.containsKey(2L))
        assertEquals("방금 만료된 3번은 유예 대기", PhotoStatus.EXPIRED.name, dao.rows.getValue(3L).status)
        assertEquals(listOf(2L), dao.deletedIds)
        assertTrue(File(root, "IMG_1.jpg").isFile)
        assertTrue(File(root, "IMG_2.jpg").let { !it.exists() })
        assertEquals(listOf(2L), files.deletedPhotos.map { it.id })
    }

    @Test
    fun deleteAllPhotos_clearsOnlyTempVault_andLeavesFiledPhotos() = runBlocking {
        val root = tempFolder.newFolder("filing-delete-all")
        val photos = listOf(
            photo(1, PhotoStatus.PENDING, expiresAt = now + 6 * day),
            photo(2, PhotoStatus.EXPIRED, expiresAt = now - day, expiredAt = now - day),
            photo(3, PhotoStatus.FILED, expiresAt = null, folderId = 1L, productCode = "GG0061O")
        )
        seedFiles(root, photos)
        val dao = FakePhotoDao(photos)
        val folders = FakeFilingFolderDao(listOf(defaultFolder()))
        val files = FakePhotoFiles(root)
        val repository = PhotoRepository(dao, folders, files, FakeGalleryExport(), clock = { now })

        val deleted = repository.deleteAllPhotos()

        assertEquals("임시보관 사진 2장만 삭제", 2, deleted)
        assertEquals(setOf(3L), dao.remainingIds().toSet())
        assertTrue("파일링 원본은 남는다", File(root, "IMG_3.jpg").isFile)
        assertTrue("파일링 썸네일도 남는다", File(root, "IMG_3.thumb.jpg").isFile)
        assertFalse(File(root, "IMG_1.jpg").exists())
        assertFalse(File(root, "IMG_2.jpg").exists())
        assertEquals(setOf(1L, 2L), dao.deletedIds.toSet())
    }

    @Test
    fun addRenameAndDeleteFolder_validatesNames_andDeletesFolderPhotosWithFiles() = runBlocking {
        val root = tempFolder.newFolder("filing-crud")
        val filed = listOf(
            photo(1, PhotoStatus.FILED, expiresAt = null, folderId = 2L, productCode = "RB5154"),
            photo(2, PhotoStatus.FILED, expiresAt = null, folderId = 2L, productCode = "TF5401-F"),
            photo(3, PhotoStatus.FILED, expiresAt = null, folderId = 1L)
        )
        seedFiles(root, filed)
        val dao = FakePhotoDao(filed)
        val folders = FakeFilingFolderDao(listOf(defaultFolder()))
        val files = FakePhotoFiles(root)
        val repository = PhotoRepository(dao, folders, files, FakeGalleryExport(), clock = { now })

        val added = repository.addFolder("  선글라스  2026 ")
        assertTrue(added is FolderResult.Success)
        val newFolder = (added as FolderResult.Success).folder
        assertEquals("선글라스 2026", newFolder.name)
        assertFalse(newFolder.isDefault)

        assertTrue(repository.addFolder("   ") is FolderResult.Invalid)
        assertTrue(repository.addFolder("선글라스  2026") is FolderResult.Invalid)
        assertTrue(repository.addFolder("가".repeat(21)) is FolderResult.Invalid)

        // 자기 자신의 기존 이름은 중복이 아니다.
        assertTrue(repository.renameFolder(newFolder.id, "선글라스 2026") is FolderResult.Success)
        val renamed = repository.renameFolder(newFolder.id, "뿔테")
        assertTrue(renamed is FolderResult.Success)
        assertEquals("뿔테", (renamed as FolderResult.Success).folder.name)
        // 다른 폴더 이름과 겹치면 거부.
        assertTrue(repository.renameFolder(newFolder.id, "기본 폴더") is FolderResult.Invalid)

        // 새 폴더(2번)에 사진 2장을 실제로 옮겨 두고 삭제해 본다.
        // (테스트 초기 데이터는 folderId=2 로 이미 넣어 두었으므로 id 가 같은 새 폴더 대신 기존 폴더 사용)
        val folderToDelete = folders.rows.values.firstOrNull { !it.isDefault } ?: newFolder
        val folderPhotos = dao.getByFolder(folderToDelete.id)
        // 위 filed 사진들은 folderId=2 로 시드했으나 새 폴더 id 가 2 라는 보장이 없으므로 직접 연결한다.
        if (folderPhotos.isEmpty()) {
            listOf(1L, 2L).forEach { id ->
                dao.rows[id] = dao.rows.getValue(id).copy(folderId = folderToDelete.id)
            }
        }

        // 기본 폴더는 삭제 불가.
        val blocked = repository.deleteFolder(1L)
        assertFalse(blocked.deleted)
        assertEquals(0, blocked.deletedPhotos)
        assertTrue(blocked.message.contains("기본 폴더"))
        assertTrue(folders.rows.containsKey(1L))

        val deleted = repository.deleteFolder(folderToDelete.id)
        assertTrue(deleted.deleted)
        assertEquals(2, deleted.deletedPhotos)
        assertFalse("삭제한 폴더가 남으면 안 된다", folders.rows.containsKey(folderToDelete.id))
        assertTrue("다른 폴더(기본) 사진은 남는다", dao.rows.containsKey(3L))
        assertTrue(File(root, "IMG_3.jpg").isFile)
        assertFalse(File(root, "IMG_1.jpg").exists())
        assertFalse(File(root, "IMG_2.jpg").exists())
        assertTrue(files.deletedPhotos.map { it.id }.containsAll(listOf(1L, 2L)))
    }

    @Test
    fun ensureDefaultFolder_createsExactlyOnce() = runBlocking {
        val root = tempFolder.newFolder("filing-default")
        val dao = FakePhotoDao()
        val folders = FakeFilingFolderDao()
        val repository = PhotoRepository(dao, folders, FakePhotoFiles(root), FakeGalleryExport(), clock = { now })

        val first = repository.ensureDefaultFolder()
        val second = repository.ensureDefaultFolder()

        assertEquals(first.id, second.id)
        assertEquals(1, folders.rows.size)
        assertEquals("기본 폴더", first.name)
        assertTrue(first.isDefault)
    }

    @Test
    fun updateProductCode_normalizesClearsAndReturnsNullWhenMissing() = runBlocking {
        val root = tempFolder.newFolder("filing-code")
        val photos = listOf(photo(1, PhotoStatus.TEMP, productCode = null))
        seedFiles(root, photos)
        val dao = FakePhotoDao(photos)
        val repository = PhotoRepository(dao, FakeFilingFolderDao(listOf(defaultFolder())), FakePhotoFiles(root), FakeGalleryExport(), clock = { now })

        val saved = repository.updateProductCode(1L, "  tf5401-f ")
        assertEquals("TF5401-F", saved?.productCode)
        assertEquals("TF5401-F", dao.rows.getValue(1L).productCode)
        // 임시 보관 사진의 만료 규칙은 그대로 유지된다.
        assertEquals(PhotoStatus.TEMP.name, dao.rows.getValue(1L).status)
        assertEquals(now + 3 * day, dao.rows.getValue(1L).expiresAt)

        val cleared = repository.updateProductCode(1L, "   ")
        assertNull(cleared?.productCode)
        assertNull(dao.rows.getValue(1L).productCode)

        assertNull(repository.updateProductCode(999L, "RB5154"))
    }

    @Test
    fun filePhotos_withoutCode_keepsExistingProductCode_andMovingFoldersKeepsPermanent() = runBlocking {
        val root = tempFolder.newFolder("filing-keep-code")
        val photo = photo(1, PhotoStatus.TEMP, expiresAt = now + 2 * day, productCode = "RB5154")
        seedFiles(root, listOf(photo))
        val dao = FakePhotoDao(listOf(photo))
        val folders = FakeFilingFolderDao(
            listOf(
                defaultFolder(1L),
                FilingFolderEntity(id = 2L, name = "선글라스", createdAt = 2L, isDefault = false)
            )
        )
        val files = FakePhotoFiles(root)
        val repository = PhotoRepository(dao, folders, files, FakeGalleryExport(), clock = { now })

        assertEquals(1, repository.filePhotos(listOf(1L), folderId = 1L, productCode = null))
        val filed = dao.rows.getValue(1L)
        assertEquals(1L, filed.folderId)
        assertEquals("RB5154", filed.productCode)
        assertNull(filed.expiresAt)

        // 다른 폴더로 이동해도 영구 파일링 상태와 제품 코드가 유지된다.
        assertEquals(1, repository.filePhotos(listOf(1L), folderId = 2L, productCode = null))
        val moved = dao.rows.getValue(1L)
        assertEquals(2L, moved.folderId)
        assertEquals(PhotoStatus.FILED.name, moved.status)
        assertNull(moved.expiresAt)
        assertEquals("RB5154", moved.productCode)

        // 이미 같은 폴더에 코드까지 같으면 변경 없음.
        assertEquals(0, repository.filePhotos(listOf(1L), folderId = 2L, productCode = "rb5154"))
    }

    @Test
    fun exportToGallery_keepsFiledPhotoInFolder_butRemovesTempPhotoCopy() = runBlocking {
        val root = tempFolder.newFolder("filing-export")
        val photos = listOf(
            photo(1, PhotoStatus.TEMP, expiresAt = now + 3 * day),
            photo(2, PhotoStatus.FILED, expiresAt = null, folderId = 1L, productCode = "GG0061O")
        )
        seedFiles(root, photos)
        val dao = FakePhotoDao(photos)
        val folders = FakeFilingFolderDao(listOf(defaultFolder()))
        val files = FakePhotoFiles(root)
        val gallery = FakeGalleryExport(success = true)
        val repository = PhotoRepository(dao, folders, files, gallery, clock = { now })

        val result = repository.exportToGallery(listOf(1L, 2L))

        assertEquals(2, result.exported)
        assertEquals(0, result.failed)
        assertEquals(1, result.keptInFiling)
        assertEquals(2, gallery.calls)
        assertFalse("임시보관 사진은 갤러리 저장 후 내부본 삭제", dao.rows.containsKey(1L))
        assertTrue("파일링 사진은 갤러리에 복사만 하고 폴더에 유지", dao.rows.containsKey(2L))
        assertEquals(1L, dao.rows.getValue(2L).folderId)
        assertEquals("GG0061O", dao.rows.getValue(2L).productCode)
        assertTrue(File(root, "IMG_2.jpg").isFile)
        assertFalse(File(root, "IMG_1.jpg").exists())
        assertEquals(listOf(1L), files.deletedPhotos.map { it.id })
    }

    @Test
    fun exportToGallery_andSharePhotos_useLotFileNameWhenLotPresent() = runBlocking {
        val root = tempFolder.newFolder("filing-export-lot")
        fun lotPhoto(id: Long, lot: String?) = PhotoEntity(
            id = id,
            fileName = "IMG_$id.jpg",
            thumbName = "IMG_$id.thumb.jpg",
            capturedAt = now,
            expiresAt = null,
            status = PhotoStatus.FILED.name,
            folderId = 1L,
            lot = lot
        )
        val photos = listOf(
            lotPhoto(1, "499938200010220175"),
            lotPhoto(2, "L007MGZ2HM"),
            lotPhoto(3, null)
        )
        seedFiles(root, photos)
        val dao = FakePhotoDao(photos)
        val folders = FakeFilingFolderDao(listOf(defaultFolder()))
        val files = FakePhotoFiles(root)
        val gallery = FakeGalleryExport(success = true)
        val repository = PhotoRepository(dao, folders, files, gallery, clock = { now })

        val result = repository.exportToGallery(listOf(1L, 2L, 3L))

        assertEquals(3, result.exported)
        assertEquals(
            listOf(
                "LOT_499938200010220175.jpg",
                "LOT_L007MGZ2HM.jpg",
                PhotoNaming.photoFileName(now)
            ),
            gallery.exportedNames
        )

        val sharePhotos = repository.getSharePhotos(listOf(1L, 2L, 3L))
        assertEquals(
            listOf(
                "LOT_499938200010220175.jpg",
                "LOT_L007MGZ2HM.jpg",
                PhotoNaming.photoFileName(now)
            ),
            sharePhotos.map { it.displayName }
        )
        assertEquals(
            listOf(File(root, "IMG_1.jpg"), File(root, "IMG_2.jpg"), File(root, "IMG_3.jpg")),
            sharePhotos.map { it.file }
        )
    }
}
