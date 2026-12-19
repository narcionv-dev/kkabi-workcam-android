package com.kkabi.workcam.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(entities = [PhotoEntity::class], version = 1, exportSchema = false)
abstract class WorkCamDatabase : RoomDatabase() {
    abstract fun photoDao(): PhotoDao

    companion object {
        private const val DB_NAME = "workcam.db"

        fun build(context: Context): WorkCamDatabase =
            Room.databaseBuilder(context.applicationContext, WorkCamDatabase::class.java, DB_NAME)
                // 보관함은 임시 사진 메타데이터라 스키마 변경 시 이전 데이터가 남아도 치명적이지 않다.
                .fallbackToDestructiveMigration()
                .build()
    }
}
