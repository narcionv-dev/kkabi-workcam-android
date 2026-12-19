package com.kkabi.workcam.data

import com.kkabi.workcam.domain.CompressionOption
import com.kkabi.workcam.domain.ExpiryPolicy
import com.kkabi.workcam.domain.PhotoNaming
import com.kkabi.workcam.storage.GalleryExport
import com.kkabi.workcam.storage.PhotoFiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File

data class ExpiryScanResult(
    val markedExpired: Int,
    val purged: Int
)

data class ExportResult(
    val exported: Int,
    val failed: Int
)

class PhotoRepository(
    private val dao: PhotoDao,
    private val photoStore: PhotoFiles,
    private val galleryExporter: GalleryExport,
    private val clock: () -> Long = System::currentTimeMillis
) {

    fun observePhotos(): Flow<List<PhotoEntity>> = dao.observeAll()

    /**
     * 카메라 raw 파일을 압축·앱 내부 저장하고 Room 메타데이터를 만든다.
     * 기본 상태는 PENDING(미분류)이며 만료 시각은 촬영 시각 + 7일.
     */
    suspend fun registerCaptured(rawFile: File, option: CompressionOption): PhotoEntity =
        withContext(Dispatchers.IO) {
            val now = clock()
            val processed = photoStore.processCaptured(rawFile, option, now)
            val entity = PhotoEntity(
                fileName = processed.fileName,
                thumbName = processed.thumbName,
                capturedAt = now,
                expiresAt = ExpiryPolicy.defaultExpiresAt(now),
                status = PhotoStatus.PENDING.name,
                expiredAt = null,
                width = processed.width,
                height = processed.height,
                sizeBytes = processed.sizeBytes
            )
            try {
                val id = dao.insert(entity)
                entity.copy(id = id)
            } catch (t: Throwable) {
                photoStore.deleteFiles(entity)
                throw t
            }
        }

    /**
     * 만료 스캔(앱 실행·보관함 진입·WorkManager 일일 정리 공통).
     *
     * 1) 만료 시각이 지난 PENDING/TEMP → EXPIRED 로 전환하고 expiredAt 기록(사용자 결정 대기).
     * 2) EXPIRED 이면서 유예(24시간)가 끝난 항목 → 원본·썸네일·Room 행을 함께 삭제.
     */
    suspend fun scanAndPurgeExpired(): ExpiryScanResult = withContext(Dispatchers.IO) {
        val now = clock()
        val due = dao.findDueForExpiry(now)
        if (due.isNotEmpty()) {
            dao.updateStatus(due.map { it.id }, PhotoStatus.EXPIRED.name, now)
        }
        var purged = 0
        val expired = dao.getByStatus(PhotoStatus.EXPIRED.name)
        for (photo in expired) {
            val expiredAt = photo.expiredAt ?: now
            if (ExpiryPolicy.isPurgeDue(photo.expiresAt, expiredAt, now)) {
                photoStore.deleteFiles(photo)
                dao.deleteById(photo.id)
                purged++
            }
        }
        ExpiryScanResult(markedExpired = due.size, purged = purged)
    }

    /** '7일 임시보관' 확정 — 촬영 직후 미분류(PENDING)를 TEMP 로 바꾼다. 만료 시각은 그대로. */
    suspend fun confirmKeep(ids: List<Long>): Int = withContext(Dispatchers.IO) {
        var changed = 0
        for (photo in dao.findByIds(ids)) {
            if (photo.state == PhotoStatus.PENDING) {
                dao.update(photo.copy(status = PhotoStatus.TEMP.name))
                changed++
            }
        }
        changed
    }

    /**
     * '7일 보관 / +7일 연장'.
     * - PENDING: 7일 임시보관 확정(남은 7일 유지)
     * - TEMP: 기존 만료일 + 7일
     * - EXPIRED: 지금부터 + 7일, TEMP 로 복귀
     */
    suspend fun extendOrKeep(ids: List<Long>): Int = withContext(Dispatchers.IO) {
        val now = clock()
        var changed = 0
        for (photo in dao.findByIds(ids)) {
            val updated = when (photo.state) {
                PhotoStatus.PENDING -> photo.copy(status = PhotoStatus.TEMP.name, expiredAt = null)
                PhotoStatus.TEMP -> photo.copy(
                    expiresAt = ExpiryPolicy.extend(photo.expiresAt, now),
                    status = PhotoStatus.TEMP.name,
                    expiredAt = null
                )
                PhotoStatus.EXPIRED -> photo.copy(
                    expiresAt = ExpiryPolicy.extend(photo.expiresAt, now),
                    status = PhotoStatus.TEMP.name,
                    expiredAt = null
                )
            }
            dao.update(updated)
            changed++
        }
        changed
    }

    /** 즉시 삭제 — 원본·썸네일·메모리 캐시·DB 행을 함께 지운다. */
    suspend fun deletePhotos(ids: List<Long>): Int = withContext(Dispatchers.IO) {
        if (ids.isEmpty()) return@withContext 0
        deleteEntries(dao.findByIds(ids))
    }

    /**
     * 임시보관 전체 삭제 — 만료 시각·상태(PENDING/TEMP/EXPIRED)와 무관하게
     * 보관함(DB)의 모든 사진을 원본·썸네일·메모리 캐시·DB 행까지 함께 지운다.
     * 갤러리로 내보내져 이미 DB 에서 빠진 사진은 대상이 아니며, 반환값은 삭제한 보관함 사진 수다.
     */
    suspend fun deleteAllPhotos(): Int = withContext(Dispatchers.IO) {
        deleteEntries(dao.getAll())
    }

    private suspend fun deleteEntries(photos: List<PhotoEntity>): Int {
        var deleted = 0
        for (photo in photos) {
            photoStore.deleteFiles(photo)
            dao.deleteById(photo.id)
            deleted++
        }
        return deleted
    }

    /**
     * 갤러리 저장 — 공용 갤러리(Pictures/WorkCam)로 복사한 뒤 앱 내부 임시본을 삭제한다.
     * (갤러리에 보관된 사진은 7일 만료 대상이 아니며, 앱 보관함 정리는 원본·썸네일·DB 를 함께 비운다.)
     */
    suspend fun exportToGallery(ids: List<Long>): ExportResult = withContext(Dispatchers.IO) {
        var exported = 0
        var failed = 0
        for (photo in dao.findByIds(ids)) {
            val file = photoStore.photoFile(photo)
            if (!file.isFile) {
                photoStore.deleteFiles(photo)
                dao.deleteById(photo.id)
                failed++
                continue
            }
            val uri = galleryExporter.export(file, PhotoNaming.galleryDisplayName(photo.capturedAt))
            if (uri != null) {
                photoStore.deleteFiles(photo)
                dao.deleteById(photo.id)
                exported++
            } else {
                failed++
            }
        }
        ExportResult(exported = exported, failed = failed)
    }

    suspend fun getFiles(ids: List<Long>): List<File> = withContext(Dispatchers.IO) {
        val byId = dao.findByIds(ids).associateBy { it.id }
        ids.mapNotNull { id -> byId[id]?.let { photoStore.photoFile(it) } }
    }
}
