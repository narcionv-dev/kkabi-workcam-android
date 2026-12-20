package com.kkabi.workcam.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.kkabi.workcam.domain.FilingPolicy

@Database(
    entities = [PhotoEntity::class, FilingFolderEntity::class],
    version = 2,
    exportSchema = false
)
abstract class WorkCamDatabase : RoomDatabase() {
    abstract fun photoDao(): PhotoDao
    abstract fun folderDao(): FilingFolderDao

    companion object {
        private const val DB_NAME = "workcam.db"

        /**
         * v1(7일 임시 보관함만) → v2(만기 없는 파일링 폴더 공간 추가).
         *
         * - `folders` 테이블 생성 + 기본 폴더("기본 폴더") 1개 시드.
         * - `photos.expiresAt` 을 nullable(파일링=null, 만기 없음)로 바꾸고 `photos.folderId`(nullable),
         *   `photos.productCode`(nullable, 제품 코드)를 추가.
         *   기존 SQLite 컬럼의 NOT NULL 제약은 ALTER 로 풀 수 없으므로 데이터를 옮겨 테이블을 재생성한다.
         *   기존 임시보관 사진은 folderId=NULL, productCode=NULL 로 그대로 보존되어 7일 만료 규칙을 이어간다.
         */
        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `folders` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`name` TEXT NOT NULL, " +
                        "`createdAt` INTEGER NOT NULL, " +
                        "`isDefault` INTEGER NOT NULL)"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `photos_new` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`fileName` TEXT NOT NULL, " +
                        "`thumbName` TEXT NOT NULL, " +
                        "`capturedAt` INTEGER NOT NULL, " +
                        "`expiresAt` INTEGER, " +
                        "`status` TEXT NOT NULL, " +
                        "`expiredAt` INTEGER, " +
                        "`width` INTEGER NOT NULL, " +
                        "`height` INTEGER NOT NULL, " +
                        "`sizeBytes` INTEGER NOT NULL, " +
                        "`folderId` INTEGER, " +
                        "`productCode` TEXT)"
                )
                db.execSQL(
                    "INSERT INTO `photos_new` (" +
                        "`id`, `fileName`, `thumbName`, `capturedAt`, `expiresAt`, `status`, " +
                        "`expiredAt`, `width`, `height`, `sizeBytes`, `folderId`, `productCode`) " +
                        "SELECT `id`, `fileName`, `thumbName`, `capturedAt`, `expiresAt`, `status`, " +
                        "`expiredAt`, `width`, `height`, `sizeBytes`, NULL, NULL FROM `photos`"
                )
                db.execSQL("DROP TABLE `photos`")
                db.execSQL("ALTER TABLE `photos_new` RENAME TO `photos`")
                db.execSQL(
                    "INSERT INTO `folders` (`name`, `createdAt`, `isDefault`) VALUES (?, ?, 1)",
                    arrayOf(FilingPolicy.DEFAULT_FOLDER_NAME, System.currentTimeMillis())
                )
            }
        }

        fun build(context: Context): WorkCamDatabase =
            Room.databaseBuilder(context.applicationContext, WorkCamDatabase::class.java, DB_NAME)
                // 파일링 사진은 만기 없는 영구 보관이라 destructive migration 으로 잃으면 안 된다.
                // 스키마가 바뀌면 반드시 안전한 Migration 을 추가한다.
                .addMigrations(MIGRATION_1_2)
                .build()
    }
}
