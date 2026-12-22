package com.kkabi.workcam.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.kkabi.workcam.domain.FilingPolicy
import com.kkabi.workcam.domain.FolderAutoClassifier
import com.kkabi.workcam.domain.FolderPresets

@Database(
    entities = [PhotoEntity::class, FilingFolderEntity::class],
    version = 4,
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

        /**
         * v2(파일링 폴더: id, name, createdAt, isDefault) → v3(폴더 자동 분류 키워드 추가).
         *
         * - `folders` 에 `keywords`(TEXT NOT NULL)를 추가한다. 기존 Room 스키마(기본값 없는 NOT NULL)와
         *   똑같이 맞추기 위해 테이블을 재생성해 기존 폴더·사진 데이터를 그대로 보존한다.
         *   기존 폴더의 keywords 는 빈 문자열("")로 시작한다(사용자가 수정 다이얼로그에서 추가).
         * - 안경원 실무 예시 프리셋 폴더를 이름이 겹치지 않는 것만 시드한다(기본 폴더와 충돌 없음,
         *   isDefault=false 라 사용자가 자유롭게 수정·삭제할 수 있다).
         */
        val MIGRATION_2_3: Migration = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `folders_new` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`name` TEXT NOT NULL, " +
                        "`createdAt` INTEGER NOT NULL, " +
                        "`isDefault` INTEGER NOT NULL, " +
                        "`keywords` TEXT NOT NULL)"
                )
                db.execSQL(
                    "INSERT INTO `folders_new` (`id`, `name`, `createdAt`, `isDefault`, `keywords`) " +
                        "SELECT `id`, `name`, `createdAt`, `isDefault`, '' FROM `folders`"
                )
                db.execSQL("DROP TABLE `folders`")
                db.execSQL("ALTER TABLE `folders_new` RENAME TO `folders`")
                seedPresetFolders(db, System.currentTimeMillis())
            }
        }

        /**
         * v3(파일링 + 폴더 키워드) → v4(LOT·GTIN·EXP·회사·수량 기록).
         *
         * - `photos` 에 LOT 기록용 컬럼을 추가한다: `lot`, `productExpiry`, `gtin`, `company`,
         *   `quantity`(기본 1), `lotSource`, `companyReason`, `productName`.
         * - 모두 NULL 허용(또는 기본값 1)이라 기존 사진 행은 그대로 보존된다. 기존 임시보관·파일링
         *   사진·폴더·`productCode` 데이터는 손대지 않으며 destructive migration 을 쓰지 않는다.
         */
        val MIGRATION_3_4: Migration = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `photos` ADD COLUMN `lot` TEXT")
                db.execSQL("ALTER TABLE `photos` ADD COLUMN `productExpiry` TEXT")
                db.execSQL("ALTER TABLE `photos` ADD COLUMN `gtin` TEXT")
                db.execSQL("ALTER TABLE `photos` ADD COLUMN `company` TEXT")
                db.execSQL("ALTER TABLE `photos` ADD COLUMN `quantity` INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE `photos` ADD COLUMN `lotSource` TEXT")
                db.execSQL("ALTER TABLE `photos` ADD COLUMN `companyReason` TEXT")
                db.execSQL("ALTER TABLE `photos` ADD COLUMN `productName` TEXT")
            }
        }

        /** 안경원 실무 예시 프리셋 폴더를 이름이 없는 것만 넣는다(기본 폴더·기존 사용자 폴더 보존). */
        internal fun seedPresetFolders(db: SupportSQLiteDatabase, now: Long) {
            FolderPresets.entries.forEach { preset ->
                db.execSQL(
                    "INSERT INTO `folders` (`name`, `createdAt`, `isDefault`, `keywords`) " +
                        "SELECT ?, ?, 0, ? WHERE NOT EXISTS (SELECT 1 FROM `folders` WHERE `name` = ?)",
                    arrayOf(preset.name, now, FolderPresets.keywordsRaw(preset), preset.name)
                )
            }
        }

        /** 새 DB(v4)를 처음 만들 때 기본 폴더 1개 + 예시 프리셋 폴더를 시드한다. */
        private val FRESH_SEED_CALLBACK = object : RoomDatabase.Callback() {
            override fun onCreate(db: SupportSQLiteDatabase) {
                val now = System.currentTimeMillis()
                val hasDefault = db.query(
                    "SELECT 1 FROM `folders` WHERE `isDefault` = 1 LIMIT 1"
                ).use { it.moveToFirst() }
                if (!hasDefault) {
                    db.execSQL(
                        "INSERT INTO `folders` (`name`, `createdAt`, `isDefault`, `keywords`) VALUES (?, ?, 1, '')",
                        arrayOf(FilingPolicy.DEFAULT_FOLDER_NAME, now)
                    )
                }
                seedPresetFolders(db, now)
            }
        }

        fun build(context: Context): WorkCamDatabase =
            Room.databaseBuilder(context.applicationContext, WorkCamDatabase::class.java, DB_NAME)
                // 파일링 사진은 만기 없는 영구 보관이라 destructive migration 으로 잃으면 안 된다.
                // 스키마가 바뀌면 반드시 안전한 Migration 을 추가한다.
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                .addCallback(FRESH_SEED_CALLBACK)
                .build()
    }
}
