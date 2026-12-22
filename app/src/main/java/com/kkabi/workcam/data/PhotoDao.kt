package com.kkabi.workcam.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface PhotoDao {

    /** 7일 임시 보관함 — folderId 가 null 인 사진만. */
    @Query("SELECT * FROM photos WHERE folderId IS NULL ORDER BY expiresAt ASC, capturedAt DESC")
    fun observeTemp(): Flow<List<PhotoEntity>>

    /** 파일링 공간 — folderId 가 있는 사진만(만기 없음). */
    @Query("SELECT * FROM photos WHERE folderId IS NOT NULL ORDER BY capturedAt DESC, id DESC")
    fun observeFiled(): Flow<List<PhotoEntity>>

    @Query("SELECT * FROM photos WHERE id = :id")
    suspend fun findById(id: Long): PhotoEntity?

    /** 임시보관 전체 삭제 대상 — 파일링(folderId != null) 사진은 절대 포함하지 않는다. */
    @Query("SELECT * FROM photos WHERE folderId IS NULL ORDER BY expiresAt ASC, capturedAt DESC")
    suspend fun getAllTemp(): List<PhotoEntity>

    @Query("SELECT * FROM photos WHERE id IN (:ids)")
    suspend fun findByIds(ids: List<Long>): List<PhotoEntity>

    /** 만료 시각이 지났는데 아직 '만료됨'으로 바뀌지 않은 임시보관 항목. 파일링 사진은 제외. */
    @Query(
        "SELECT * FROM photos WHERE folderId IS NULL AND expiresAt IS NOT NULL " +
            "AND status != 'EXPIRED' AND expiresAt <= :now ORDER BY expiresAt ASC"
    )
    suspend fun findDueForExpiry(now: Long): List<PhotoEntity>

    /** 유예(24시간) 확인용 '만료됨' 임시보관 항목. 파일링 사진은 절대 조회되지 않는다. */
    @Query("SELECT * FROM photos WHERE folderId IS NULL AND status = 'EXPIRED' ORDER BY expiresAt ASC")
    suspend fun getExpiredTemp(): List<PhotoEntity>

    /** 폴더 안의 파일링 사진(최신 촬영 순). */
    @Query("SELECT * FROM photos WHERE folderId = :folderId ORDER BY capturedAt DESC, id DESC")
    suspend fun getByFolder(folderId: Long): List<PhotoEntity>

    @Insert
    suspend fun insert(photo: PhotoEntity): Long

    @Update
    suspend fun update(photo: PhotoEntity)

    @Query("UPDATE photos SET status = :status, expiredAt = :expiredAt WHERE id IN (:ids)")
    suspend fun updateStatus(ids: List<Long>, status: String, expiredAt: Long?)

    /** 제품 코드(품번·모델코드) 저장·수정. null 이면 지운다. */
    @Query("UPDATE photos SET productCode = :productCode WHERE id = :id")
    suspend fun updateProductCode(id: Long, productCode: String?)

    /** 같은 GTIN + 같은 LOT 의 기존 기록 1건(파일링된 사진 우선, 없으면 id 순). */
    @Query(
        "SELECT * FROM photos WHERE gtin IS NOT NULL AND lot IS NOT NULL " +
            "AND gtin = :gtin AND lot = :lot " +
            "ORDER BY CASE WHEN folderId IS NOT NULL THEN 0 ELSE 1 END, id ASC LIMIT 1"
    )
    suspend fun findByGtinAndLot(gtin: String, lot: String): PhotoEntity?

    /** 이미 파일링(폴더 저장)된 것 중 같은 GTIN + 같은 LOT 인 기록. */
    @Query(
        "SELECT * FROM photos WHERE folderId IS NOT NULL AND gtin IS NOT NULL AND lot IS NOT NULL " +
            "AND gtin = :gtin AND lot = :lot ORDER BY id ASC LIMIT 1"
    )
    suspend fun findFiledByGtinAndLot(gtin: String, lot: String): PhotoEntity?

    @Query("UPDATE photos SET quantity = quantity + 1 WHERE id = :id")
    suspend fun incrementQuantity(id: Long)

    @Query("UPDATE photos SET quantity = :quantity WHERE id = :id")
    suspend fun updateQuantity(id: Long, quantity: Int)

    /** LOT·GTIN·EXP·회사·제품명 등 콘택트렌즈 라벨 인식 결과를 한 번에 저장한다. */
    @Query(
        "UPDATE photos SET lot = :lot, productExpiry = :productExpiry, gtin = :gtin, " +
            "company = :company, lotSource = :lotSource, companyReason = :companyReason, " +
            "productName = :productName WHERE id = :id"
    )
    suspend fun updateLotFields(
        id: Long,
        lot: String?,
        productExpiry: String?,
        gtin: String?,
        company: String?,
        lotSource: String?,
        companyReason: String?,
        productName: String?
    )

    /** 회사만 직접 선택/수정할 때 저장한다. */
    @Query("UPDATE photos SET company = :company, companyReason = :companyReason WHERE id = :id")
    suspend fun updateCompany(id: Long, company: String?, companyReason: String?)

    @Query("DELETE FROM photos WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM photos WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)
}
