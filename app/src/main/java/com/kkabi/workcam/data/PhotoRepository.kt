package com.kkabi.workcam.data

import com.kkabi.workcam.domain.CompressionOption
import com.kkabi.workcam.domain.ExpiryPolicy
import com.kkabi.workcam.domain.FilingPolicy
import com.kkabi.workcam.domain.FolderAutoClassifier
import com.kkabi.workcam.domain.PhotoNaming
import com.kkabi.workcam.domain.ProductCodeParser
import com.kkabi.workcam.storage.GalleryExport
import com.kkabi.workcam.storage.PhotoFiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

data class ExpiryScanResult(
    val markedExpired: Int,
    val purged: Int
)

data class ExportResult(
    val exported: Int,
    val failed: Int,
    /** 갤러리에 내보낸 뒤에도 파일링 폴더에 남겨 둔 사진 수(영구 보관은 삭제하지 않는다). */
    val keptInFiling: Int = 0
)

sealed interface FolderResult {
    data class Success(val folder: FilingFolderEntity) : FolderResult
    data class Invalid(val message: String) : FolderResult
}

data class FolderDeleteResult(
    val deleted: Boolean,
    val deletedPhotos: Int,
    val message: String
)

class PhotoRepository(
    private val dao: PhotoDao,
    private val folderDao: FilingFolderDao,
    private val photoStore: PhotoFiles,
    private val galleryExporter: GalleryExport,
    private val clock: () -> Long = System::currentTimeMillis
) {

    private val folderInitMutex = Mutex()

    /** 7일 임시 보관함 사진(folderId == null)만. */
    fun observeTempPhotos(): Flow<List<PhotoEntity>> = dao.observeTemp()

    /** 파일링(폴더) 공간 사진(folderId != null, 만기 없음)만. */
    fun observeFiledPhotos(): Flow<List<PhotoEntity>> = dao.observeFiled()

    fun observeFolders(): Flow<List<FilingFolderEntity>> = folderDao.observeAll()

    /**
     * 기본 폴더("기본 폴더")가 없으면 만든다. v1→v2 Migration 으로 올라온 설치본에는 이미 시드되어 있고,
     * 새 설치본에서는 앱 시작 시 이 함수가 기본 폴더를 준비한다. 여러 번 불러도 중복 생성하지 않는다.
     */
    suspend fun ensureDefaultFolder(): FilingFolderEntity = withContext(Dispatchers.IO) {
        folderInitMutex.withLock {
            folderDao.findDefault() ?: run {
                val folder = FilingFolderEntity(
                    name = FilingPolicy.DEFAULT_FOLDER_NAME,
                    createdAt = clock(),
                    isDefault = true
                )
                val id = folderDao.insert(folder)
                folder.copy(id = id)
            }
        }
    }

    /**
     * 카메라 raw 파일을 압축·앱 내부 저장하고 Room 메타데이터를 만든다.
     * 기본 상태는 PENDING(미분류)이며 만료 시각은 촬영 시각 + 7일, folderId=null(임시 보관함).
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
                sizeBytes = processed.sizeBytes,
                folderId = null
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
     * 파일링(폴더) 사진은 `folderId != null` / `expiresAt == null` 이라 SQL 조회 단계에서부터 제외되고,
     * 정책([ExpiryPolicy.isExpirySubject])으로 한 번 더 걸러 절대 만료·삭제되지 않는다.
     *
     * 1) 만료 시각이 지난 PENDING/TEMP → EXPIRED 로 전환하고 expiredAt 기록(사용자 결정 대기).
     * 2) EXPIRED 이면서 유예(24시간)가 끝난 항목 → 원본·썸네일·Room 행을 함께 삭제.
     */
    suspend fun scanAndPurgeExpired(): ExpiryScanResult = withContext(Dispatchers.IO) {
        val now = clock()
        val due = dao.findDueForExpiry(now)
            .filter { ExpiryPolicy.isExpirySubject(it.folderId, it.expiresAt) }
        if (due.isNotEmpty()) {
            dao.updateStatus(due.map { it.id }, PhotoStatus.EXPIRED.name, now)
        }
        var purged = 0
        val expired = dao.getExpiredTemp()
        for (photo in expired) {
            // 이중 안전장치: 파일링 사진(folderId != null)이나 만기 없는 사진은 절대 지우지 않는다.
            if (!ExpiryPolicy.isExpirySubject(photo.folderId, photo.expiresAt)) continue
            val expiresAt = photo.expiresAt ?: continue
            val expiredAt = photo.expiredAt ?: now
            if (ExpiryPolicy.isPurgeDue(expiresAt, expiredAt, now)) {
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
            if (photo.isFiled) continue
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
     * - 파일링(폴더) 사진은 만기 대상이 아니므로 건드리지 않는다.
     */
    suspend fun extendOrKeep(ids: List<Long>): Int = withContext(Dispatchers.IO) {
        val now = clock()
        var changed = 0
        for (photo in dao.findByIds(ids)) {
            if (!ExpiryPolicy.isExpirySubject(photo.folderId, photo.expiresAt)) continue
            val expiresAt = photo.expiresAt ?: continue
            val updated = when (photo.state) {
                PhotoStatus.PENDING -> photo.copy(
                    status = PhotoStatus.TEMP.name,
                    expiredAt = null
                )
                PhotoStatus.TEMP -> photo.copy(
                    expiresAt = ExpiryPolicy.extend(expiresAt, now),
                    status = PhotoStatus.TEMP.name,
                    expiredAt = null
                )
                PhotoStatus.EXPIRED -> photo.copy(
                    expiresAt = ExpiryPolicy.extend(expiresAt, now),
                    status = PhotoStatus.TEMP.name,
                    expiredAt = null
                )
                PhotoStatus.FILED -> photo
            }
            dao.update(updated)
            changed++
        }
        changed
    }

    /** 즉시 삭제 — 원본·썸네일·메모리 캐시·DB 행을 함께 지운다. 임시보관·파일링 사진 모두 대상. */
    suspend fun deletePhotos(ids: List<Long>): Int = withContext(Dispatchers.IO) {
        if (ids.isEmpty()) return@withContext 0
        deleteEntries(dao.findByIds(ids))
    }

    /**
     * 임시보관 전체 삭제 — 상태(PENDING/TEMP/EXPIRED)와 무관하게 임시 보관함(folderId == null)의
     * 모든 사진을 원본·썸네일·메모리 캐시·DB 행까지 함께 지운다.
     * 파일링(폴더)에 저장한 사진은 만기 없는 영구 보관이므로 절대 대상이 아니다.
     */
    suspend fun deleteAllPhotos(): Int = withContext(Dispatchers.IO) {
        deleteEntries(dao.getAllTemp())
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
     * 갤러리 저장 — 공용 갤러리(Pictures/WorkCam)로 복사한다.
     * - 임시 보관 사진(folderId == null): 복사 성공 시 앱 내부 임시본(원본·썸네일·DB)을 삭제(기존 동작).
     * - 파일링(폴더) 사진(folderId != null): 만기 없는 영구 보관이므로 갤러리에 복사만 하고 폴더에 그대로 둔다.
     */
    suspend fun exportToGallery(ids: List<Long>): ExportResult = withContext(Dispatchers.IO) {
        var exported = 0
        var failed = 0
        var keptInFiling = 0
        for (photo in dao.findByIds(ids)) {
            val file = photoStore.photoFile(photo)
            if (!file.isFile) {
                photoStore.deleteFiles(photo)
                dao.deleteById(photo.id)
                failed++
                continue
            }
            val exportedOk = galleryExporter.export(file, PhotoNaming.galleryDisplayName(photo.capturedAt))
            if (exportedOk) {
                if (photo.isFiled) {
                    keptInFiling++
                } else {
                    photoStore.deleteFiles(photo)
                    dao.deleteById(photo.id)
                }
                exported++
            } else {
                failed++
            }
        }
        ExportResult(exported = exported, failed = failed, keptInFiling = keptInFiling)
    }

    /**
     * 임시 보관함 사진을 파일링 폴더로 옮긴다(영구 파일링 전환).
     * - `folderId = folderId`, `status = FILED`, `expiresAt = null`, `expiredAt = null`.
     * - 만료됨(EXPIRED) 상태였던 사진도 즉시 만료 배너·자동 삭제 대상에서 빠진다.
     * - 이미 다른 폴더에 있던 사진이면 그 폴더에서 이 폴더로 옮긴다.
     * - [productCode] 가 있으면(정리 후 비어있지 않으면) 제품 코드도 함께 저장한다. null 이면 기존 값 유지.
     * @return 실제로 변경된 사진 수. 폴더가 없으면 0.
     */
    suspend fun filePhotos(
        ids: List<Long>,
        folderId: Long,
        productCode: String? = null
    ): Int = withContext(Dispatchers.IO) {
        if (ids.isEmpty()) return@withContext 0
        val folder = folderDao.findById(folderId) ?: return@withContext 0
        val normalizedCode = ProductCodeParser.sanitizeInput(productCode)
        var changed = 0
        for (photo in dao.findByIds(ids)) {
            if (photo.folderId == folder.id && (normalizedCode == null || normalizedCode == photo.productCode)) {
                continue
            }
            dao.update(
                photo.copy(
                    folderId = folder.id,
                    status = PhotoStatus.FILED.name,
                    expiresAt = ExpiryPolicy.expiresAtForFiling(),
                    expiredAt = null,
                    productCode = normalizedCode ?: photo.productCode
                )
            )
            changed++
        }
        changed
    }

    /**
     * 제품 코드(품번·모델코드) 직접 입력·수정. 빈 문자열이면 지운다(null).
     * 임시 보관함·파일링 사진 모두 수정할 수 있다.
     * @return 수정된 사진, 사진이 없으면 null.
     */
    suspend fun updateProductCode(photoId: Long, rawCode: String?): PhotoEntity? =
        withContext(Dispatchers.IO) {
            val photo = dao.findById(photoId) ?: return@withContext null
            val sanitized = ProductCodeParser.sanitizeInput(rawCode)
            dao.updateProductCode(photoId, sanitized)
            photo.copy(productCode = sanitized)
        }

    /** 새 파일링 폴더 추가. 이름·자동 분류 키워드는 정리·검증(공백·길이·중복) 후 저장한다. */
    suspend fun addFolder(rawName: String, rawKeywords: String = ""): FolderResult = withContext(Dispatchers.IO) {
        ensureDefaultFolder()
        val existing = folderDao.getAll().map { it.name }
        FilingPolicy.validateName(rawName, existing)?.let { return@withContext FolderResult.Invalid(it) }
        FolderAutoClassifier.validateKeywords(rawKeywords)?.let { return@withContext FolderResult.Invalid(it) }
        val folder = FilingFolderEntity(
            name = FilingPolicy.normalizeName(rawName),
            createdAt = clock(),
            isDefault = false,
            keywords = FolderAutoClassifier.normalizeKeywords(rawKeywords)
        )
        val id = folderDao.insert(folder)
        FolderResult.Success(folder.copy(id = id))
    }

    /**
     * 폴더 이름·자동 분류 키워드 변경(기본 폴더 포함).
     * 자기 자신의 기존 이름은 중복 검사에서 제외한다. [rawKeywords] 가 null 이면 기존 키워드를 유지한다.
     */
    suspend fun renameFolder(
        folderId: Long,
        rawName: String,
        rawKeywords: String? = null
    ): FolderResult = withContext(Dispatchers.IO) {
        val folder = folderDao.findById(folderId)
            ?: return@withContext FolderResult.Invalid("폴더를 찾을 수 없습니다.")
        val existing = folderDao.getAll().filter { it.id != folderId }.map { it.name }
        FilingPolicy.validateName(rawName, existing)?.let { return@withContext FolderResult.Invalid(it) }
        if (rawKeywords != null) {
            FolderAutoClassifier.validateKeywords(rawKeywords)?.let { return@withContext FolderResult.Invalid(it) }
        }
        val renamed = folder.copy(
            name = FilingPolicy.normalizeName(rawName),
            keywords = if (rawKeywords != null) FolderAutoClassifier.normalizeKeywords(rawKeywords) else folder.keywords
        )
        folderDao.update(renamed)
        FolderResult.Success(renamed)
    }

    /**
     * 폴더 삭제 — 기본 폴더는 삭제할 수 없다.
     * 사용자 폴더 삭제 시 소속 사진의 원본·썸네일·메모리 캐시·DB 행도 함께 정리한 뒤 폴더를 지운다.
     */
    suspend fun deleteFolder(folderId: Long): FolderDeleteResult = withContext(Dispatchers.IO) {
        val folder = folderDao.findById(folderId)
            ?: return@withContext FolderDeleteResult(false, 0, "폴더를 찾을 수 없습니다.")
        if (!FilingPolicy.canDeleteFolder(folder)) {
            return@withContext FolderDeleteResult(
                deleted = false,
                deletedPhotos = 0,
                message = FilingPolicy.defaultFolderDeleteBlockedMessage()
            )
        }
        val photos = dao.getByFolder(folder.id)
        val deletedPhotos = deleteEntries(photos)
        folderDao.deleteById(folder.id)
        FolderDeleteResult(
            deleted = true,
            deletedPhotos = deletedPhotos,
            message = FilingPolicy.folderDeletedMessage(folder.name, deletedPhotos)
        )
    }

    suspend fun getFiles(ids: List<Long>): List<File> = withContext(Dispatchers.IO) {
        val byId = dao.findByIds(ids).associateBy { it.id }
        ids.mapNotNull { id -> byId[id]?.let { photoStore.photoFile(it) } }
    }
}
