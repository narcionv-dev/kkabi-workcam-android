package com.kkabi.workcam.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface PhotoDao {

    @Query("SELECT * FROM photos ORDER BY expiresAt ASC, capturedAt DESC")
    fun observeAll(): Flow<List<PhotoEntity>>

    @Query("SELECT * FROM photos WHERE id = :id")
    suspend fun findById(id: Long): PhotoEntity?

    /** 보관함 전체 사진 — 상태·만료 시각과 무관한 '전체 삭제' 대상 조회. */
    @Query("SELECT * FROM photos ORDER BY expiresAt ASC, capturedAt DESC")
    suspend fun getAll(): List<PhotoEntity>

    @Query("SELECT * FROM photos WHERE id IN (:ids)")
    suspend fun findByIds(ids: List<Long>): List<PhotoEntity>

    @Query("SELECT * FROM photos WHERE status = :status ORDER BY expiresAt ASC, capturedAt DESC")
    suspend fun getByStatus(status: String): List<PhotoEntity>

    /** 만료 시각이 지났는데 아직 '만료됨'으로 바뀌지 않은 항목. */
    @Query("SELECT * FROM photos WHERE status != 'EXPIRED' AND expiresAt <= :now ORDER BY expiresAt ASC")
    suspend fun findDueForExpiry(now: Long): List<PhotoEntity>

    @Insert
    suspend fun insert(photo: PhotoEntity): Long

    @Update
    suspend fun update(photo: PhotoEntity)

    @Query("UPDATE photos SET status = :status, expiredAt = :expiredAt WHERE id IN (:ids)")
    suspend fun updateStatus(ids: List<Long>, status: String, expiredAt: Long?)

    @Query("DELETE FROM photos WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM photos WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)
}
