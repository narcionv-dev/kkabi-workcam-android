package com.kkabi.workcam.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface FilingFolderDao {

    /** 기본 폴더를 맨 앞에, 나머지는 만든 순서대로. */
    @Query("SELECT * FROM folders ORDER BY isDefault DESC, createdAt ASC, id ASC")
    fun observeAll(): Flow<List<FilingFolderEntity>>

    @Query("SELECT * FROM folders ORDER BY isDefault DESC, createdAt ASC, id ASC")
    suspend fun getAll(): List<FilingFolderEntity>

    @Query("SELECT * FROM folders WHERE id = :id")
    suspend fun findById(id: Long): FilingFolderEntity?

    @Query("SELECT * FROM folders WHERE isDefault = 1 ORDER BY id ASC LIMIT 1")
    suspend fun findDefault(): FilingFolderEntity?

    @Insert
    suspend fun insert(folder: FilingFolderEntity): Long

    @Update
    suspend fun update(folder: FilingFolderEntity)

    @Query("DELETE FROM folders WHERE id = :id")
    suspend fun deleteById(id: Long)
}
