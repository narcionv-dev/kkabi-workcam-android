package com.kkabi.workcam

import android.net.Uri
import com.kkabi.workcam.data.PhotoDao
import com.kkabi.workcam.data.PhotoEntity
import com.kkabi.workcam.data.PhotoRepository
import com.kkabi.workcam.data.PhotoStatus
import com.kkabi.workcam.domain.CompressionOption
import com.kkabi.workcam.domain.ExpiryPolicy
import com.kkabi.workcam.storage.GalleryExport
import com.kkabi.workcam.storage.PhotoFiles
import com.kkabi.workcam.storage.PhotoStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * PhotoRepository 전체 삭제 로직 테스트.
 * - 상태(미분류·임시보관·만료됨)·만료 시각과 무관하게 보관함의 모든 DB 행과 파일을 함께 지운다
 * - 보관함이 비었으면 0을 반환하고 아무것도 지우지 않는다
 * - DB 에 없는 파일(갤러리로만 내보낸 항목 등)은 건드리지 않는다
 */
class PhotoRepositoryDeleteAllTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val now = 1_800_000_000_000L
    private val day = ExpiryPolicy.DAY_MS

    private fun photo(
        id: Long,
        status: PhotoStatus,
        expiresAt: Long,
        expiredAt: Long? = null
    ) = PhotoEntity(
        id = id,
        fileName = "IMG_$id.jpg",
        thumbName = "IMG_$id.thumb.jpg",
        capturedAt = expiresAt - 7 * day,
        expiresAt = expiresAt,
        status = status.name,
        expiredAt = expiredAt,
        width = 1600,
        height = 1200,
        sizeBytes = 100_000L
    )

    private fun allStatusPhotos() = listOf(
        photo(1, PhotoStatus.PENDING, expiresAt = now + 6 * day),
        photo(2, PhotoStatus.TEMP, expiresAt = now + 7 * day),
        photo(3, PhotoStatus.TEMP, expiresAt = now + 12 * 3_600_000L),
        photo(4, PhotoStatus.EXPIRED, expiresAt = now - 3_600_000L, expiredAt = now - 3_600_000L),
        photo(5, PhotoStatus.EXPIRED, expiresAt = now - 3 * day, expiredAt = now - 3 * day)
    )

    private fun seedFiles(root: File, photos: List<PhotoEntity>) {
        photos.forEach { photo ->
            File(root, photo.fileName).writeText("original-${photo.id}")
            File(root, photo.thumbName).writeText("thumb-${photo.id}")
        }
    }

    @Test
    fun deleteAllPhotos_removesEveryStatusAndAllFiles() = runBlocking {
        val root = tempFolder.newFolder("workcam")
        val photos = allStatusPhotos()
        seedFiles(root, photos)
        val unrelated = File(root, "already-exported-not-in-db.jpg").apply { writeText("keep") }

        val dao = FakePhotoDao(photos)
        val files = FakePhotoFiles(root)
        val gallery = FakeGalleryExport()
        val repository = PhotoRepository(dao, files, gallery, clock = { now })

        val deleted = repository.deleteAllPhotos()

        assertEquals(5, deleted)
        assertTrue("전체 삭제 후 DB 행이 남으면 안 된다", dao.remainingIds().isEmpty())
        assertEquals(
            "모든 상태의 사진이 파일 정리 대상이어야 한다",
            photos.map { it.id }.toSet(),
            files.deletedPhotos.map { it.id }.toSet()
        )
        photos.forEach { photo ->
            assertFalse("원본 파일이 남았다: ${photo.fileName}", File(root, photo.fileName).exists())
            assertFalse("썸네일 파일이 남았다: ${photo.thumbName}", File(root, photo.thumbName).exists())
        }
        assertTrue("DB 에 없는 파일은 건드리지 않는다", unrelated.exists())
        assertEquals("전체 삭제는 갤러리 내보내기를 호출하지 않는다", 0, gallery.calls)
    }

    @Test
    fun deleteAllPhotos_onEmptyVault_returnsZeroAndDeletesNothing() = runBlocking {
        val root = tempFolder.newFolder("workcam-empty")
        val dao = FakePhotoDao(emptyList())
        val files = FakePhotoFiles(root)
        val repository = PhotoRepository(dao, files, FakeGalleryExport(), clock = { now })

        val deleted = repository.deleteAllPhotos()

        assertEquals(0, deleted)
        assertTrue(files.deletedPhotos.isEmpty())
        assertTrue(dao.deletedIds.isEmpty())
    }

    @Test
    fun deleteAllPhotos_clearsEverythingAfterPartialDelete() = runBlocking {
        val root = tempFolder.newFolder("workcam-partial")
        val photos = allStatusPhotos()
        seedFiles(root, photos)
        val dao = FakePhotoDao(photos)
        val files = FakePhotoFiles(root)
        val repository = PhotoRepository(dao, files, FakeGalleryExport(), clock = { now })

        assertEquals(2, repository.deletePhotos(listOf(2L, 4L)))
        assertEquals(3, dao.remainingIds().size)

        assertEquals(3, repository.deleteAllPhotos())
        assertTrue(dao.remainingIds().isEmpty())
        photos.forEach { assertFalse(File(root, it.fileName).exists()) }
        assertEquals(
            setOf(1L, 2L, 3L, 4L, 5L),
            files.deletedPhotos.map { it.id }.toSet()
        )
    }

    @Test
    fun deletePhotos_onlyDeletesSelectedIds() = runBlocking {
        val root = tempFolder.newFolder("workcam-selected")
        val photos = allStatusPhotos()
        seedFiles(root, photos)
        val dao = FakePhotoDao(photos)
        val files = FakePhotoFiles(root)
        val repository = PhotoRepository(dao, files, FakeGalleryExport(), clock = { now })

        assertEquals(1, repository.deletePhotos(listOf(3L)))

        assertEquals(setOf(1L, 2L, 4L, 5L), dao.remainingIds().toSet())
        assertEquals(listOf(3L), files.deletedPhotos.map { it.id })
        assertFalse(File(root, "IMG_3.jpg").exists())
        assertTrue(File(root, "IMG_1.jpg").exists())
    }

    @Test
    fun deletePhotos_withEmptyIds_returnsZero() = runBlocking {
        val root = tempFolder.newFolder("workcam-no-ids")
        val photos = allStatusPhotos()
        seedFiles(root, photos)
        val dao = FakePhotoDao(photos)
        val files = FakePhotoFiles(root)
        val repository = PhotoRepository(dao, files, FakeGalleryExport(), clock = { now })

        assertEquals(0, repository.deletePhotos(emptyList()))
        assertTrue(files.deletedPhotos.isEmpty())
        assertEquals(5, dao.remainingIds().size)
    }
}

private class FakePhotoDao(initial: List<PhotoEntity>) : PhotoDao {
    private val rows = linkedMapOf<Long, PhotoEntity>().apply { initial.forEach { put(it.id, it) } }
    private val flow = MutableStateFlow(initial)
    val deletedIds = mutableListOf<Long>()

    fun remainingIds(): List<Long> = rows.keys.toList()

    override fun observeAll(): Flow<List<PhotoEntity>> = flow

    override suspend fun findById(id: Long): PhotoEntity? = rows[id]

    override suspend fun getAll(): List<PhotoEntity> = rows.values.sortedWith(compareBy { it.expiresAt })

    override suspend fun findByIds(ids: List<Long>): List<PhotoEntity> = ids.mapNotNull { rows[it] }

    override suspend fun getByStatus(status: String): List<PhotoEntity> =
        rows.values.filter { it.status == status }

    override suspend fun findDueForExpiry(now: Long): List<PhotoEntity> =
        rows.values.filter { it.status != PhotoStatus.EXPIRED.name && it.expiresAt <= now }

    override suspend fun insert(photo: PhotoEntity): Long {
        val id = if (photo.id != 0L) photo.id else (rows.keys.maxOrNull() ?: 0L) + 1
        rows[id] = photo.copy(id = id)
        return id
    }

    override suspend fun update(photo: PhotoEntity) {
        rows[photo.id] = photo
    }

    override suspend fun updateStatus(ids: List<Long>, status: String, expiredAt: Long?) {
        ids.forEach { id -> rows[id]?.let { rows[id] = it.copy(status = status, expiredAt = expiredAt) } }
    }

    override suspend fun deleteById(id: Long) {
        rows.remove(id)
        deletedIds += id
    }

    override suspend fun deleteByIds(ids: List<Long>) {
        ids.forEach { deleteById(it) }
    }
}

private class FakePhotoFiles(private val root: File) : PhotoFiles {
    val deletedPhotos = mutableListOf<PhotoEntity>()

    override fun processCaptured(
        rawFile: File,
        option: CompressionOption,
        capturedAt: Long
    ): PhotoStore.ProcessedPhoto = error("삭제 테스트에서는 processCaptured 를 쓰지 않는다")

    override fun photoFile(photo: PhotoEntity): File = File(root, photo.fileName)

    override fun deleteFiles(photo: PhotoEntity) {
        deletedPhotos += photo
        File(root, photo.fileName).delete()
        File(root, photo.thumbName).delete()
    }
}

private class FakeGalleryExport : GalleryExport {
    var calls = 0
    override fun export(source: File, displayName: String): Uri? {
        calls++
        return null
    }
}
