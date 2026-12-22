package com.kkabi.workcam

import com.kkabi.workcam.data.FilingFolderEntity
import com.kkabi.workcam.data.LotRecordResult
import com.kkabi.workcam.data.PhotoEntity
import com.kkabi.workcam.data.PhotoRepository
import com.kkabi.workcam.data.PhotoStatus
import com.kkabi.workcam.domain.CompanyClassifier
import com.kkabi.workcam.domain.ContactLensCompany
import com.kkabi.workcam.domain.ExpiryPolicy
import com.kkabi.workcam.domain.LabelRecognizer
import com.kkabi.workcam.domain.RecognizedLabel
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
 * 같은 GTIN + 같은 LOT 수량 관리 테스트.
 * - 같은 GTIN + 같은 LOT 를 다시 등록하면 새 기록을 만들지 않고 수량 +1
 * - LOT 가 다르거나(null 포함) GTIN 이 다르면 반드시 별도 기록 유지
 * - 같은 사진을 다시 인식해도 수량이 중복 증가하지 않는다
 * - 파일링 시 이미 파일링된 같은 GTIN+LOT 기록으로 수량이 합쳐진다
 */
class PlaceQuantityTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val now = 1_800_000_000_000L
    private val day = ExpiryPolicy.DAY_MS

    private fun tempPhoto(id: Long) = PhotoEntity(
        id = id,
        fileName = "IMG_$id.jpg",
        thumbName = "IMG_$id.thumb.jpg",
        capturedAt = now - day,
        expiresAt = now + 6 * day,
        status = PhotoStatus.TEMP.name,
        width = 1600,
        height = 1200,
        sizeBytes = 100_000L
    )

    private fun seedFiles(root: File, photos: List<PhotoEntity>) {
        photos.forEach { photo ->
            File(root, photo.fileName).writeText("original-${photo.id}")
            File(root, photo.thumbName).writeText("thumb-${photo.id}")
        }
    }

    private fun label(
        gtin: String? = "00190090435414",
        lot: String? = "255055017000120929",
        company: String = "CooperVision",
        reason: String = "gtin:00190090435414",
        productName: String? = "MyDay",
        source: String = LabelRecognizer.SOURCE_BARCODE,
        expiry: String? = "2033-01-31"
    ) = RecognizedLabel(
        lot = lot,
        productExpiry = expiry,
        gtin = gtin,
        company = company,
        companyReason = reason,
        productName = productName,
        lotSource = source
    )

    private fun newRepo(root: File, dao: FakePhotoDao, folders: FakeFilingFolderDao): Triple<PhotoRepository, FakePhotoFiles, FakeFilingFolderDao> {
        val files = FakePhotoFiles(root)
        val repository = PhotoRepository(dao, folders, files, FakeGalleryExport(), clock = { now })
        return Triple(repository, files, folders)
    }

    @Test
    fun applyRecognition_savesLotFieldsOnPhotoRecord() = runBlocking {
        val root = tempFolder.newFolder("lot-save")
        val photo = tempPhoto(1)
        seedFiles(root, listOf(photo))
        val dao = FakePhotoDao(listOf(photo))
        val folders = FakeFilingFolderDao(listOf(FilingFolderEntity(id = 1, name = "기본 폴더", createdAt = 1, isDefault = true)))
        val (repository, _, _) = newRepo(root, dao, folders)

        val result = repository.applyRecognition(1L, label(), mergeDuplicate = false)

        assertTrue(result is LotRecordResult.Saved)
        val saved = (result as LotRecordResult.Saved).photo
        assertEquals("255055017000120929", saved.lot)
        assertEquals("00190090435414", saved.gtin)
        assertEquals("2033-01-31", saved.productExpiry)
        assertEquals("CooperVision", saved.company)
        assertEquals(LabelRecognizer.SOURCE_BARCODE, saved.lotSource)
        assertEquals("MyDay", saved.productName)
        assertEquals(1, saved.quantity)
        assertEquals("255055017000120929", dao.rows.getValue(1L).lot)
    }

    @Test
    fun sameGtinAndLot_mergesIntoExistingRecord_quantityPlusOne() = runBlocking {
        val root = tempFolder.newFolder("lot-merge")
        val first = tempPhoto(1)
        val second = tempPhoto(2)
        seedFiles(root, listOf(first, second))
        val dao = FakePhotoDao(listOf(first, second))
        val folders = FakeFilingFolderDao(listOf(FilingFolderEntity(id = 1, name = "기본 폴더", createdAt = 1, isDefault = true)))
        val (repository, files, _) = newRepo(root, dao, folders)

        // 첫 번째 박스: 수량 1 기록
        assertTrue(repository.saveLotRecord(1L, label()) is LotRecordResult.Saved)
        assertEquals(1, dao.rows.getValue(1L).quantity)

        // 같은 GTIN + 같은 LOT 를 다시 등록: 새 행을 만들지 않고 수량 +1
        val merged = repository.saveLotRecord(2L, label())
        assertTrue(merged is LotRecordResult.Merged)
        val kept = (merged as LotRecordResult.Merged).keptPhoto
        assertEquals(1L, kept.id)
        assertEquals(2, kept.quantity)
        assertEquals(2, dao.rows.getValue(1L).quantity)
        assertFalse("중복으로 들어온 사진 행은 제거한다", dao.rows.containsKey(2L))
        assertFalse("중복 사진 파일도 정리한다", File(root, second.fileName).exists())
        assertTrue(files.deletedPhotos.any { it.id == 2L })
        assertEquals(1, dao.rows.size)

        // 같은 사진을 다시 인식(같은 GTIN+LOT)해도 수량이 또 오르지 않는다
        val reapply = repository.saveLotRecord(1L, label())
        assertTrue(reapply is LotRecordResult.Saved)
        assertEquals(2, dao.rows.getValue(1L).quantity)

        // 세 번째 박스(같은 GTIN+LOT) → 수량 3
        val third = tempPhoto(3)
        seedFiles(root, listOf(third))
        dao.rows[3L] = third
        val merged3 = repository.saveLotRecord(3L, label())
        assertTrue(merged3 is LotRecordResult.Merged)
        assertEquals(3, dao.rows.getValue(1L).quantity)
        assertFalse(dao.rows.containsKey(3L))
    }

    @Test
    fun differentLot_staysSeparateRecord() = runBlocking {
        val root = tempFolder.newFolder("lot-different")
        val first = tempPhoto(1)
        val second = tempPhoto(2)
        seedFiles(root, listOf(first, second))
        val dao = FakePhotoDao(listOf(first, second))
        val folders = FakeFilingFolderDao(listOf(FilingFolderEntity(id = 1, name = "기본 폴더", createdAt = 1, isDefault = true)))
        val (repository, _, _) = newRepo(root, dao, folders)

        repository.saveLotRecord(1L, label(lot = "255055017000120929"))
        val result = repository.saveLotRecord(2L, label(lot = "255055018960140094"))

        assertTrue(result is LotRecordResult.Saved)
        assertEquals(2, dao.rows.size)
        assertEquals(1, dao.rows.getValue(1L).quantity)
        assertEquals(1, dao.rows.getValue(2L).quantity)
        assertEquals("255055017000120929", dao.rows.getValue(1L).lot)
        assertEquals("255055018960140094", dao.rows.getValue(2L).lot)
        assertTrue(File(root, second.fileName).isFile)
    }

    @Test
    fun differentOrMissingGtin_neverMergesEvenWithSameLot() = runBlocking {
        val root = tempFolder.newFolder("lot-gtin-diff")
        val first = tempPhoto(1)
        val second = tempPhoto(2)
        val third = tempPhoto(3)
        seedFiles(root, listOf(first, second, third))
        val dao = FakePhotoDao(listOf(first, second, third))
        val folders = FakeFilingFolderDao(listOf(FilingFolderEntity(id = 1, name = "기본 폴더", createdAt = 1, isDefault = true)))
        val (repository, _, _) = newRepo(root, dao, folders)

        repository.saveLotRecord(1L, label(gtin = "00190090435414", lot = "255055017000120929"))
        // 다른 GTIN, 같은 LOT → 별도
        val diffGtin = repository.saveLotRecord(
            2L,
            label(gtin = "00733905677649", lot = "255055017000120929", company = "Acuvue(J&J)", reason = "gtin:00733905677649", productName = "Acuvue")
        )
        assertTrue(diffGtin is LotRecordResult.Saved)
        // GTIN 없음, 같은 LOT → 별도 (LOT만으로 임의 그룹화하지 않는다)
        val noGtin = repository.saveLotRecord(
            3L,
            label(gtin = null, lot = "255055017000120929", company = "미확인", reason = "none", productName = null, source = LabelRecognizer.SOURCE_OCR)
        )
        assertTrue(noGtin is LotRecordResult.Saved)
        assertEquals(3, dao.rows.size)
        assertEquals(1, dao.rows.getValue(1L).quantity)
        assertEquals(1, dao.rows.getValue(2L).quantity)
        assertEquals(1, dao.rows.getValue(3L).quantity)
        assertNull(dao.rows.getValue(3L).gtin)
    }

    @Test
    fun filingDuplicateTempPhoto_mergesIntoAlreadyFiledRecord() = runBlocking {
        val root = tempFolder.newFolder("lot-filing-merge")
        val filed = tempPhoto(1).copy(
            folderId = 1L,
            status = PhotoStatus.FILED.name,
            expiresAt = null,
            lot = "255055017000120929",
            gtin = "00190090435414",
            company = "CooperVision",
            companyReason = "gtin:00190090435414",
            quantity = 1
        )
        val incoming = tempPhoto(2).copy(
            lot = "255055017000120929",
            gtin = "00190090435414",
            company = "CooperVision",
            companyReason = "gtin:00190090435414"
        )
        val otherLot = tempPhoto(3).copy(
            lot = "255055018960140094",
            gtin = "00190090435414",
            company = "CooperVision",
            companyReason = "gtin:00190090435414"
        )
        seedFiles(root, listOf(filed, incoming, otherLot))
        val dao = FakePhotoDao(listOf(filed, incoming, otherLot))
        val folders = FakeFilingFolderDao(listOf(FilingFolderEntity(id = 1, name = "기본 폴더", createdAt = 1, isDefault = true)))
        val (repository, files, _) = newRepo(root, dao, folders)

        val outcome = repository.filePhotosDetailed(listOf(2L, 3L), folderId = 1L)

        // 2번: 같은 GTIN+LOT → 기존 파일링 기록 수량 +1, 새 행 없음
        // 3번: 다른 LOT → 별도 파일링 기록
        assertEquals(2, outcome.changed)
        assertEquals(1, outcome.merged)
        assertFalse(dao.rows.containsKey(2L))
        assertEquals(2, dao.rows.getValue(1L).quantity)
        assertTrue(dao.rows.containsKey(3L))
        assertEquals(1L, dao.rows.getValue(3L).folderId)
        assertEquals(1, dao.rows.getValue(3L).quantity)
        assertEquals(2, dao.rows.size)
        assertTrue(files.deletedPhotos.any { it.id == 2L })
        assertTrue(File(root, otherLot.fileName).isFile)
    }

    @Test
    fun manualCompanySelection_isSavedAsManualAndNotOverwrittenByRecognition() = runBlocking {
        val root = tempFolder.newFolder("lot-manual-company")
        val photo = tempPhoto(1)
        seedFiles(root, listOf(photo))
        val dao = FakePhotoDao(listOf(photo))
        val folders = FakeFilingFolderDao(listOf(FilingFolderEntity(id = 1, name = "기본 폴더", createdAt = 1, isDefault = true)))
        val (repository, _, _) = newRepo(root, dao, folders)

        val updated = repository.updateCompany(1L, ContactLensCompany.ETC.storageValue)
        assertEquals("기타", updated?.company)
        assertEquals(CompanyClassifier.REASON_MANUAL, updated?.companyReason)

        // 이후 자동 인식이 와도 manual 회사는 덮어쓰지 않는다
        val saved = repository.applyRecognition(1L, label(company = "CooperVision", reason = "gtin:00190090435414"))
        assertTrue(saved is LotRecordResult.Saved)
        assertEquals("기타", (saved as LotRecordResult.Saved).photo.company)
        assertEquals(CompanyClassifier.REASON_MANUAL, saved.photo.companyReason)

        // 아직 없던 LOT·GTIN 은 자동 인식 값이 채워진다
        assertEquals("255055017000120929", dao.rows.getValue(1L).lot)
        assertEquals("00190090435414", dao.rows.getValue(1L).gtin)
    }

    @Test
    fun updateLotRecord_savesManualFields() = runBlocking {
        val root = tempFolder.newFolder("lot-manual-edit")
        val photo = tempPhoto(1)
        seedFiles(root, listOf(photo))
        val dao = FakePhotoDao(listOf(photo))
        val folders = FakeFilingFolderDao(listOf(FilingFolderEntity(id = 1, name = "기본 폴더", createdAt = 1, isDefault = true)))
        val (repository, _, _) = newRepo(root, dao, folders)

        val updated = repository.updateLotRecord(
            photoId = 1L,
            rawLot = " l007mgz2hm ",
            rawGtin = "00733905677649",
            rawExpiry = "2030-05-31",
            rawCompany = "Acuvue(J&J)"
        )!!
        assertEquals("L007MGZ2HM", updated.lot)
        assertEquals("00733905677649", updated.gtin)
        assertEquals("2030-05-31", updated.productExpiry)
        assertEquals("Acuvue(J&J)", updated.company)
        assertEquals(LabelRecognizer.SOURCE_MANUAL, updated.lotSource)
        assertEquals(CompanyClassifier.REASON_MANUAL, updated.companyReason)
        assertEquals("L007MGZ2HM", dao.rows.getValue(1L).lot)
    }

    @Test
    fun updateLotRecord_keepsCompanyReasonWhenCompanyIsUnchanged() = runBlocking {
        val root = tempFolder.newFolder("lot-keep-reason")
        val photo = tempPhoto(1).copy(
            company = ContactLensCompany.COOPER_VISION.storageValue,
            companyReason = "gtin:00195071443709",
            productName = "Biofinity toric"
        )
        seedFiles(root, listOf(photo))
        val dao = FakePhotoDao(listOf(photo))
        val folders = FakeFilingFolderDao(listOf(FilingFolderEntity(id = 1, name = "기본 폴더", createdAt = 1, isDefault = true)))
        val (repository, _, _) = newRepo(root, dao, folders)

        // 회사는 그대로 두고 제품라인·LOT 만 수정 → 추천 근거(gtin:…) 유지, manual 로 덮어쓰지 않는다.
        val updated = repository.updateLotRecord(
            photoId = 1L,
            rawLot = "310965200590090017",
            rawGtin = "00195071443709",
            rawExpiry = "2030-04-30",
            rawCompany = ContactLensCompany.COOPER_VISION.storageValue,
            rawProductName = "biofinity sphere"
        )!!
        assertEquals(ContactLensCompany.COOPER_VISION.storageValue, updated.company)
        assertEquals("gtin:00195071443709", updated.companyReason)
        assertEquals("Biofinity sphere", updated.productName)
        assertEquals("Biofinity sphere", dao.rows.getValue(1L).productName)
        assertEquals("gtin:00195071443709", dao.rows.getValue(1L).companyReason)

        // 회사를 바꿀 때만 manual 로 기록된다.
        val changed = repository.updateLotRecord(
            photoId = 1L,
            rawLot = "310965200590090017",
            rawGtin = "00195071443709",
            rawExpiry = "2030-04-30",
            rawCompany = ContactLensCompany.ALCON.storageValue,
            rawProductName = "TOTAL 30"
        )!!
        assertEquals(ContactLensCompany.ALCON.storageValue, changed.company)
        assertEquals(CompanyClassifier.REASON_MANUAL, changed.companyReason)
        assertEquals("TOTAL 30", changed.productName)
    }

    @Test
    fun updateLotRecord_invalidGtinKeepsPrevious_andProductLineCanBeCleared() = runBlocking {
        val root = tempFolder.newFolder("lot-invalid-gtin")
        val photo = tempPhoto(1).copy(
            gtin = "00195071443709",
            company = ContactLensCompany.COOPER_VISION.storageValue,
            companyReason = "gtin:00195071443709",
            productName = "Biofinity toric"
        )
        seedFiles(root, listOf(photo))
        val dao = FakePhotoDao(listOf(photo))
        val folders = FakeFilingFolderDao(listOf(FilingFolderEntity(id = 1, name = "기본 폴더", createdAt = 1, isDefault = true)))
        val (repository, _, _) = newRepo(root, dao, folders)

        // 체크디짓이 틀린 GTIN 은 기존 값을 지우지 않고 보존한다.
        val invalidGtin = repository.updateLotRecord(
            photoId = 1L,
            rawLot = "310965200590090017",
            rawGtin = "00195071443700",
            rawExpiry = "2030-04-30",
            rawCompany = ContactLensCompany.COOPER_VISION.storageValue,
            rawProductName = ""
        )!!
        assertEquals("00195071443709", invalidGtin.gtin)
        assertEquals("00195071443709", dao.rows.getValue(1L).gtin)
        assertNull("빈 제품라인은 지운다", invalidGtin.productName)
        assertNull(dao.rows.getValue(1L).productName)

        // rawProductName = null(미지정) 이면 기존 제품명 유지, GTIN 빈 문자열은 지운다.
        dao.rows[1L] = dao.rows.getValue(1L).copy(productName = "MyDay")
        val kept = repository.updateLotRecord(
            photoId = 1L,
            rawLot = "310965200590090017",
            rawGtin = "   ",
            rawExpiry = "2030-04-30",
            rawCompany = ContactLensCompany.COOPER_VISION.storageValue
        )!!
        assertEquals("MyDay", kept.productName)
        assertNull(kept.gtin)
        assertEquals("gtin:00195071443709", kept.companyReason)
    }
}
