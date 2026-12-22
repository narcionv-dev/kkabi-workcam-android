package com.kkabi.workcam

import com.kkabi.workcam.data.FilingFolderDao
import com.kkabi.workcam.data.FilingFolderEntity
import com.kkabi.workcam.data.PhotoDao
import com.kkabi.workcam.data.PhotoEntity
import com.kkabi.workcam.data.PhotoStatus
import com.kkabi.workcam.domain.CompressionOption
import com.kkabi.workcam.storage.GalleryExport
import com.kkabi.workcam.storage.PhotoFiles
import com.kkabi.workcam.storage.PhotoStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File

/** JVM 단위 테스트용 PhotoDao 가짜 구현 — 폴더(folderId)·만료(folderId IS NULL) 필터까지 흉내낸다. */
internal class FakePhotoDao(initial: List<PhotoEntity> = emptyList()) : PhotoDao {
    val rows = linkedMapOf<Long, PhotoEntity>().apply { initial.forEach { put(it.id, it) } }
    private val flow = MutableStateFlow(initial)
    val deletedIds = mutableListOf<Long>()

    fun remainingIds(): List<Long> = rows.keys.toList()

    private fun publish() {
        flow.value = rows.values.toList()
    }

    override fun observeTemp(): Flow<List<PhotoEntity>> = flow

    override fun observeFiled(): Flow<List<PhotoEntity>> = flow

    override suspend fun findById(id: Long): PhotoEntity? = rows[id]

    override suspend fun getAllTemp(): List<PhotoEntity> =
        rows.values.filter { it.folderId == null }
            .sortedBy { it.expiresAt ?: Long.MAX_VALUE }

    override suspend fun findByIds(ids: List<Long>): List<PhotoEntity> = ids.mapNotNull { rows[it] }

    override suspend fun findDueForExpiry(now: Long): List<PhotoEntity> =
        rows.values.filter {
            it.folderId == null && it.expiresAt != null &&
                it.status != PhotoStatus.EXPIRED.name && it.expiresAt <= now
        }.sortedBy { it.expiresAt }

    override suspend fun getExpiredTemp(): List<PhotoEntity> =
        rows.values.filter { it.folderId == null && it.status == PhotoStatus.EXPIRED.name }
            .sortedBy { it.expiresAt }

    override suspend fun getByFolder(folderId: Long): List<PhotoEntity> =
        rows.values.filter { it.folderId == folderId }
            .sortedWith(compareByDescending<PhotoEntity> { it.capturedAt }.thenByDescending { it.id })

    override suspend fun insert(photo: PhotoEntity): Long {
        val id = if (photo.id != 0L) photo.id else (rows.keys.maxOrNull() ?: 0L) + 1
        rows[id] = photo.copy(id = id)
        publish()
        return id
    }

    override suspend fun update(photo: PhotoEntity) {
        rows[photo.id] = photo
        publish()
    }

    override suspend fun updateStatus(ids: List<Long>, status: String, expiredAt: Long?) {
        ids.forEach { id -> rows[id]?.let { rows[id] = it.copy(status = status, expiredAt = expiredAt) } }
        publish()
    }

    override suspend fun updateProductCode(id: Long, productCode: String?) {
        rows[id]?.let { rows[id] = it.copy(productCode = productCode) }
        publish()
    }

    override suspend fun findByGtinAndLot(gtin: String, lot: String): PhotoEntity? =
        rows.values.filter { it.gtin == gtin && it.lot == lot }
            .sortedWith(
                compareBy<PhotoEntity> { if (it.folderId != null) 0 else 1 }
                    .thenBy { it.id }
            )
            .firstOrNull()

    override suspend fun findFiledByGtinAndLot(gtin: String, lot: String): PhotoEntity? =
        rows.values.filter { it.folderId != null && it.gtin == gtin && it.lot == lot }
            .minByOrNull { it.id }

    override suspend fun incrementQuantity(id: Long) {
        rows[id]?.let { rows[id] = it.copy(quantity = it.quantity + 1) }
        publish()
    }

    override suspend fun updateQuantity(id: Long, quantity: Int) {
        rows[id]?.let { rows[id] = it.copy(quantity = quantity) }
        publish()
    }

    override suspend fun updateLotFields(
        id: Long,
        lot: String?,
        productExpiry: String?,
        gtin: String?,
        company: String?,
        lotSource: String?,
        companyReason: String?,
        productName: String?
    ) {
        rows[id]?.let {
            rows[id] = it.copy(
                lot = lot,
                productExpiry = productExpiry,
                gtin = gtin,
                company = company,
                lotSource = lotSource,
                companyReason = companyReason,
                productName = productName
            )
        }
        publish()
    }

    override suspend fun updateCompany(id: Long, company: String?, companyReason: String?) {
        rows[id]?.let { rows[id] = it.copy(company = company, companyReason = companyReason) }
        publish()
    }

    override suspend fun deleteById(id: Long) {
        rows.remove(id)
        deletedIds += id
        publish()
    }

    override suspend fun deleteByIds(ids: List<Long>) {
        ids.forEach { deleteById(it) }
    }
}

/** JVM 단위 테스트용 FilingFolderDao 가짜 구현. */
internal class FakeFilingFolderDao(initial: List<FilingFolderEntity> = emptyList()) : FilingFolderDao {
    val rows = linkedMapOf<Long, FilingFolderEntity>().apply { initial.forEach { put(it.id, it) } }
    private val flow = MutableStateFlow(initial)
    private var nextId = (initial.maxOfOrNull { it.id } ?: 0L) + 1

    override fun observeAll(): Flow<List<FilingFolderEntity>> = flow

    override suspend fun getAll(): List<FilingFolderEntity> =
        rows.values.sortedWith(
            compareByDescending<FilingFolderEntity> { it.isDefault }
                .thenBy { it.createdAt }
                .thenBy { it.id }
        )

    override suspend fun findById(id: Long): FilingFolderEntity? = rows[id]

    override suspend fun findDefault(): FilingFolderEntity? = rows.values.firstOrNull { it.isDefault }

    override suspend fun insert(folder: FilingFolderEntity): Long {
        val id = if (folder.id != 0L) folder.id else nextId++
        rows[id] = folder.copy(id = id)
        flow.value = getAll()
        return id
    }

    override suspend fun update(folder: FilingFolderEntity) {
        rows[folder.id] = folder
        flow.value = getAll()
    }

    override suspend fun deleteById(id: Long) {
        rows.remove(id)
        flow.value = getAll()
    }
}

internal class FakePhotoFiles(private val root: File) : PhotoFiles {
    val deletedPhotos = mutableListOf<PhotoEntity>()

    override fun processCaptured(
        rawFile: File,
        option: CompressionOption,
        capturedAt: Long
    ): PhotoStore.ProcessedPhoto = error("단위 테스트에서는 processCaptured 를 쓰지 않는다")

    override fun photoFile(photo: PhotoEntity): File = File(root, photo.fileName)

    override fun deleteFiles(photo: PhotoEntity) {
        deletedPhotos += photo
        File(root, photo.fileName).delete()
        File(root, photo.thumbName).delete()
    }
}

internal class FakeGalleryExport(var success: Boolean = false) : GalleryExport {
    var calls = 0
    val exportedNames = mutableListOf<String>()

    override fun export(source: File, displayName: String): Boolean {
        calls++
        if (success) exportedNames += displayName
        return success
    }
}
