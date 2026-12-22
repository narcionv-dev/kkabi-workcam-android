package com.kkabi.workcam

import android.content.ContentValues
import android.database.Cursor
import android.os.CancellationSignal
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteQuery
import androidx.sqlite.db.SupportSQLiteStatement
import com.kkabi.workcam.data.WorkCamDatabase
import com.kkabi.workcam.domain.FilingPolicy
import com.kkabi.workcam.domain.FolderPresets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.sql.Connection
import java.sql.DriverManager
import java.util.Locale

/**
 * Room v2→v3 `folders.keywords` 마이그레이션을 실제 SQLite(JDBC, 테스트 전용)로 검증한다.
 *
 * - v2 스키마(folders 4컬럼 + photos v2 12컬럼)에 데이터를 넣고 `MIGRATION_2_3` 을 실행해
 *   기존 폴더·사진(임시보관·파일링)이 그대로 보존되는지 확인한다.
 * - `keywords` 컬럼이 Room 엔티티와 같은 `TEXT NOT NULL` 로 추가되는지 PRAGMA 로 확인한다.
 * - 안경원 예시 프리셋이 기존 폴더 이름과 충돌하지 않게 시드되는지, AUTOINCREMENT 이어서 새 id 가
 *   기존 최대 id 보다 큰지 확인한다.
 * - v1→v2→v3 연쇄 마이그레이션에서도 v1 임시보관 사진이 보존되는지 확인한다.
 */
class WorkCamDatabaseMigrationTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun openDb(name: String): Connection {
        Class.forName("org.sqlite.JDBC")
        val file: File = tempFolder.newFile("$name.db")
        return DriverManager.getConnection("jdbc:sqlite:${file.absolutePath}")
    }

    private fun Connection.stmt(sql: String): java.sql.Statement = createStatement().also { it.execute(sql) }

    private fun Connection.queryStrings(sql: String): List<String> =
        createStatement().use { st ->
            st.executeQuery(sql).use { rs ->
                val rows = ArrayList<String>()
                while (rs.next()) rows += rs.getString(1)
                rows
            }
        }

    private fun Connection.applyMigration(migration: Migration) {
        val db = JdbcSupportSQLiteDatabase(this)
        migration.migrate(db)
    }

    private fun Connection.createV2Schema() {
        stmt(
            "CREATE TABLE IF NOT EXISTS `folders` (" +
                "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`name` TEXT NOT NULL, " +
                "`createdAt` INTEGER NOT NULL, " +
                "`isDefault` INTEGER NOT NULL)"
        ).close()
        stmt(
            "CREATE TABLE IF NOT EXISTS `photos` (" +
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
        ).close()
    }

    private fun Connection.createV3Schema() {
        stmt(
            "CREATE TABLE IF NOT EXISTS `folders` (" +
                "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`name` TEXT NOT NULL, " +
                "`createdAt` INTEGER NOT NULL, " +
                "`isDefault` INTEGER NOT NULL, " +
                "`keywords` TEXT NOT NULL)"
        ).close()
        stmt(
            "CREATE TABLE IF NOT EXISTS `photos` (" +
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
        ).close()
    }

    private fun Connection.createV1Schema() {
        stmt(
            "CREATE TABLE IF NOT EXISTS `photos` (" +
                "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`fileName` TEXT NOT NULL, " +
                "`thumbName` TEXT NOT NULL, " +
                "`capturedAt` INTEGER NOT NULL, " +
                "`expiresAt` INTEGER NOT NULL, " +
                "`status` TEXT NOT NULL, " +
                "`expiredAt` INTEGER, " +
                "`width` INTEGER NOT NULL, " +
                "`height` INTEGER NOT NULL, " +
                "`sizeBytes` INTEGER NOT NULL)"
        ).close()
    }

    private fun Connection.folderColumns(): Map<String, Triple<String, Boolean, Int>> =
        createStatement().use { st ->
            st.executeQuery("PRAGMA table_info(`folders`)").use { rs ->
                val map = LinkedHashMap<String, Triple<String, Boolean, Int>>()
                while (rs.next()) {
                    map[rs.getString("name")] = Triple(
                        rs.getString("type"),
                        rs.getInt("notnull") == 1,
                        rs.getInt("pk")
                    )
                }
                map
            }
        }

    @Test
    fun migration2To3_preservesExistingFoldersAndPhotos_addsKeywordsColumn_andSeedsPresetsWithoutConflict() {
        openDb("migration-2-3").use { conn ->
            conn.createV2Schema()
            conn.stmt("INSERT INTO folders (id, name, createdAt, isDefault) VALUES (1, '기본 폴더', 10, 1)").close()
            conn.stmt("INSERT INTO folders (id, name, createdAt, isDefault) VALUES (2, '선글라스', 20, 0)").close()
            // 사용자가 이미 만든 프리셋과 같은 이름의 폴더 — 중복으로 추가하면 안 되고 기존 데이터는 그대로 둔다.
            conn.stmt("INSERT INTO folders (id, name, createdAt, isDefault) VALUES (3, '안경테', 30, 0)").close()
            conn.stmt(
                "INSERT INTO photos (id, fileName, thumbName, capturedAt, expiresAt, status, expiredAt, width, height, sizeBytes, folderId, productCode) " +
                    "VALUES (1, 'IMG_1.jpg', 'IMG_1.thumb.jpg', 100, 500, 'TEMP', NULL, 1600, 1200, 1000, NULL, NULL)"
            ).close()
            conn.stmt(
                "INSERT INTO photos (id, fileName, thumbName, capturedAt, expiresAt, status, expiredAt, width, height, sizeBytes, folderId, productCode) " +
                    "VALUES (2, 'IMG_2.jpg', 'IMG_2.thumb.jpg', 200, NULL, 'FILED', NULL, 1600, 1200, 2000, 2, 'RB5154')"
            ).close()

            conn.applyMigration(WorkCamDatabase.MIGRATION_2_3)

            // 1) keywords 컬럼이 Room 엔티티와 같은 TEXT NOT NULL 로 추가됐다.
            val columns = conn.folderColumns()
            assertEquals(
                listOf("id", "name", "createdAt", "isDefault", "keywords"),
                columns.keys.toList()
            )
            assertEquals(Triple("TEXT", true, 0), columns["keywords"])
            assertEquals(Triple("INTEGER", true, 1), columns["id"])

            // 2) 기존 폴더 3개가 그대로 보존되고 keywords 는 빈 문자열로 시작한다.
            assertEquals(
                listOf("기본 폴더", "선글라스", "안경테"),
                conn.queryStrings("SELECT name FROM folders WHERE id IN (1, 2, 3) ORDER BY id")
            )
            assertEquals(
                listOf("", "", ""),
                conn.queryStrings("SELECT keywords FROM folders WHERE id IN (1, 2, 3) ORDER BY id")
            )
            assertEquals(
                listOf("1", "0", "0"),
                conn.queryStrings("SELECT isDefault FROM folders WHERE id IN (1, 2, 3) ORDER BY id")
            )

            // 3) 프리셋은 겹치지 않는 이름만 들어간다 — 이미 있는 '안경테' 는 중복 생성하지 않는다.
            assertEquals(1, conn.queryStrings("SELECT name FROM folders WHERE name = '안경테'").size)
            FolderPresets.entries
                .filter { it.name != "안경테" }
                .forEach { preset ->
                    assertEquals(
                        "프리셋 '${preset.name}' 이 한 번 들어가야 한다",
                        1,
                        conn.queryStrings("SELECT name FROM folders WHERE name = '${preset.name}'").size
                    )
                    val keywords = conn.queryStrings("SELECT keywords FROM folders WHERE name = '${preset.name}'")
                    assertEquals(listOf(FolderPresets.keywordsRaw(preset)), keywords)
                    assertTrue(FolderPresets.keywordsRaw(preset).isNotBlank())
                }
            assertEquals(
                listOf("0"),
                conn.queryStrings("SELECT isDefault FROM folders WHERE name = '렌즈·봉투'")
            )
            assertEquals(
                "기본 폴더는 하나만",
                1,
                conn.queryStrings("SELECT name FROM folders WHERE isDefault = 1").size
            )
            assertEquals(3 + FolderPresets.entries.count { it.name != "안경테" }, conn.queryStrings("SELECT name FROM folders").size)

            // 4) 사진 데이터(임시보관·파일링·제품 코드)가 그대로 남는다.
            assertEquals(
                listOf("1|NULL|TEMP|null", "2|2|FILED|RB5154"),
                conn.queryStrings(
                    "SELECT id || '|' || IFNULL(folderId, 'NULL') || '|' || status || '|' || IFNULL(productCode, 'null') " +
                        "FROM photos ORDER BY id"
                )
            )
            assertEquals(
                listOf("500", ""),
                conn.queryStrings("SELECT IFNULL(expiresAt, '') FROM photos ORDER BY id")
            )

            // 5) AUTOINCREMENT 순번이 이어져 새 폴더 id 가 기존 최대 id 보다 크다.
            val maxBefore = conn.queryStrings("SELECT MAX(id) FROM folders").first().toLong()
            conn.stmt("INSERT INTO folders (name, createdAt, isDefault, keywords) VALUES ('새 폴더', 999, 0, '')").close()
            val newId = conn.queryStrings("SELECT id FROM folders WHERE name = '새 폴더'").first().toLong()
            assertTrue("새 폴더 id($newId) 는 기존 최대 id($maxBefore) 보다 커야 한다", newId > maxBefore)
        }
    }

    @Test
    fun migrationChainV1ToV3_preservesTempPhoto_andAddsDefaultAndPresetFolders() {
        openDb("migration-1-3").use { conn ->
            conn.createV1Schema()
            conn.stmt(
                "INSERT INTO photos (id, fileName, thumbName, capturedAt, expiresAt, status, expiredAt, width, height, sizeBytes) " +
                    "VALUES (7, 'IMG_7.jpg', 'IMG_7.thumb.jpg', 700, 999, 'TEMP', NULL, 1600, 1200, 7000)"
            ).close()

            conn.applyMigration(WorkCamDatabase.MIGRATION_1_2)
            conn.applyMigration(WorkCamDatabase.MIGRATION_2_3)

            // v1 사진이 7일 임시보관 사진(folderId=NULL, productCode=NULL)으로 보존된다.
            assertEquals(
                listOf("7|null|TEMP|999"),
                conn.queryStrings(
                    "SELECT id || '|' || IFNULL(folderId, 'null') || '|' || status || '|' || expiresAt FROM photos"
                )
            )

            // 기본 폴더 1개 + 예시 프리셋 3개가 들어간다.
            val names = conn.queryStrings("SELECT name FROM folders")
            assertEquals(1 + FolderPresets.entries.size, names.size)
            assertEquals(listOf(FilingPolicy.DEFAULT_FOLDER_NAME), conn.queryStrings("SELECT name FROM folders WHERE isDefault = 1"))
            assertEquals(listOf(""), conn.queryStrings("SELECT keywords FROM folders WHERE isDefault = 1"))
            FolderPresets.entries.forEach { preset ->
                assertEquals(1, names.count { it == preset.name })
                assertEquals(
                    listOf(FolderPresets.keywordsRaw(preset)),
                    conn.queryStrings("SELECT keywords FROM folders WHERE name = '${preset.name}'")
                )
            }
        }
    }

    @Test
    fun seedPresetFolders_isIdempotent_andFreshV3SchemaMatchesEntity() {
        openDb("migration-fresh-seed").use { conn ->
            conn.stmt(
                "CREATE TABLE `folders` (" +
                    "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`name` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, " +
                    "`isDefault` INTEGER NOT NULL, `keywords` TEXT NOT NULL)"
            ).close()
            val db = JdbcSupportSQLiteDatabase(conn)

            WorkCamDatabase.seedPresetFolders(db, 1234L)
            WorkCamDatabase.seedPresetFolders(db, 5678L)

            assertEquals(FolderPresets.entries.size, conn.queryStrings("SELECT name FROM folders").size)
            assertEquals(columnsOfFreshV3(), conn.folderColumns())
        }
    }

    private fun columnsOfFreshV3(): Map<String, Triple<String, Boolean, Int>> = linkedMapOf(
        "id" to Triple("INTEGER", true, 1),
        "name" to Triple("TEXT", true, 0),
        "createdAt" to Triple("INTEGER", true, 0),
        "isDefault" to Triple("INTEGER", true, 0),
        "keywords" to Triple("TEXT", true, 0)
    )

    private data class PhotoColumn(
        val type: String,
        val notNull: Boolean,
        val pk: Int,
        val defaultValue: String?
    )

    private fun Connection.photoColumns(): Map<String, PhotoColumn> =
        createStatement().use { st ->
            st.executeQuery("PRAGMA table_info(`photos`)").use { rs ->
                val map = LinkedHashMap<String, PhotoColumn>()
                while (rs.next()) {
                    map[rs.getString("name")] = PhotoColumn(
                        type = rs.getString("type"),
                        notNull = rs.getInt("notnull") == 1,
                        pk = rs.getInt("pk"),
                        defaultValue = rs.getString("dflt_value")
                    )
                }
                map
            }
        }

    @Test
    fun migration3To4_addsLotColumnsWithoutLosingPhotosOrProductCode() {
        openDb("migration-3-4").use { conn ->
            conn.createV3Schema()
            conn.stmt(
                "INSERT INTO folders (id, name, createdAt, isDefault, keywords) " +
                    "VALUES (1, '기본 폴더', 10, 1, ''), (2, '선글라스', 20, 0, 'RAY-BAN, RB')"
            ).close()
            conn.stmt(
                "INSERT INTO photos (id, fileName, thumbName, capturedAt, expiresAt, status, expiredAt, width, height, sizeBytes, folderId, productCode) " +
                    "VALUES (1, 'IMG_1.jpg', 'IMG_1.thumb.jpg', 100, 500, 'TEMP', NULL, 1600, 1200, 1000, NULL, NULL)"
            ).close()
            conn.stmt(
                "INSERT INTO photos (id, fileName, thumbName, capturedAt, expiresAt, status, expiredAt, width, height, sizeBytes, folderId, productCode) " +
                    "VALUES (2, 'IMG_2.jpg', 'IMG_2.thumb.jpg', 200, NULL, 'FILED', NULL, 1600, 1200, 2000, 2, 'RB5154')"
            ).close()

            conn.applyMigration(WorkCamDatabase.MIGRATION_3_4)

            // 1) LOT 기록용 컬럼 8개가 Room 엔티티와 같은 타입·제약으로 추가됐다.
            val columns = conn.photoColumns()
            assertEquals(
                listOf(
                    "id", "fileName", "thumbName", "capturedAt", "expiresAt", "status",
                    "expiredAt", "width", "height", "sizeBytes", "folderId", "productCode",
                    "lot", "productExpiry", "gtin", "company", "quantity", "lotSource",
                    "companyReason", "productName"
                ),
                columns.keys.toList()
            )
            listOf("lot", "productExpiry", "gtin", "company", "lotSource", "companyReason", "productName")
                .forEach { name ->
                    assertEquals(name, PhotoColumn("TEXT", false, 0, null), columns[name])
                }
            assertEquals(PhotoColumn("INTEGER", true, 0, "1"), columns["quantity"])
            assertEquals(PhotoColumn("INTEGER", true, 1, null), columns["id"])

            // 2) 기존 사진·폴더·productCode 가 그대로 보존된다.
            assertEquals(
                listOf("1|null|TEMP|500|null|null|1", "2|2|FILED||RB5154|null|1"),
                conn.queryStrings(
                    "SELECT id || '|' || IFNULL(folderId, 'null') || '|' || status || '|' || " +
                        "IFNULL(expiresAt, '') || '|' || IFNULL(productCode, 'null') || '|' || " +
                        "IFNULL(lot, 'null') || '|' || quantity FROM photos ORDER BY id"
                )
            )
            assertEquals(2, conn.queryStrings("SELECT id FROM photos").size)
            assertEquals(
                listOf("기본 폴더", "선글라스"),
                conn.queryStrings("SELECT name FROM folders ORDER BY id")
            )
            assertEquals(listOf("RAY-BAN, RB"), conn.queryStrings("SELECT keywords FROM folders WHERE id = 2"))

            // 3) 새 컬럼에 LOT 기록을 저장할 수 있고, 기존 행은 quantity=1 로 시작한다.
            conn.stmt(
                "UPDATE photos SET lot = '255055017000120929', gtin = '00190090435414', " +
                    "company = 'CooperVision', companyReason = 'gtin:00190090435414', " +
                    "lotSource = 'barcode', productExpiry = '2033-01-31', productName = 'MyDay' WHERE id = 2"
            ).close()
            assertEquals(
                listOf("255055017000120929|00190090435414|CooperVision|2033-01-31|MyDay|1"),
                conn.queryStrings(
                    "SELECT lot || '|' || gtin || '|' || company || '|' || productExpiry || '|' || productName || '|' || quantity FROM photos WHERE id = 2"
                )
            )
        }
    }

    @Test
    fun migrationChainV1ToV4_preservesTempPhotoAndProductCode() {
        openDb("migration-1-4").use { conn ->
            conn.createV1Schema()
            conn.stmt(
                "INSERT INTO photos (id, fileName, thumbName, capturedAt, expiresAt, status, expiredAt, width, height, sizeBytes) " +
                    "VALUES (7, 'IMG_7.jpg', 'IMG_7.thumb.jpg', 700, 999, 'TEMP', NULL, 1600, 1200, 7000)"
            ).close()

            conn.applyMigration(WorkCamDatabase.MIGRATION_1_2)
            conn.applyMigration(WorkCamDatabase.MIGRATION_2_3)
            conn.applyMigration(WorkCamDatabase.MIGRATION_3_4)

            // v1 사진이 LOT 기록 컬럼(null, quantity=1)과 함께 그대로 보존된다.
            assertEquals(
                listOf("7|null|TEMP|999|null|null|1"),
                conn.queryStrings(
                    "SELECT id || '|' || IFNULL(folderId, 'null') || '|' || status || '|' || expiresAt || "
                        + "'|' || IFNULL(productCode, 'null') || '|' || IFNULL(lot, 'null') || '|' || quantity FROM photos"
                )
            )
            assertEquals(1 + FolderPresets.entries.size, conn.queryStrings("SELECT name FROM folders").size)
        }
    }

    /**
     * JVM 테스트에서 Room `Migration.migrate(SupportSQLiteDatabase)` 를 그대로 실행하기 위한 최소 어댑터.
     * 마이그레이션이 쓰는 `execSQL` 만 실제 SQLite JDBC 로 넘기고 나머지는 호출되면 실패시킨다.
     */
    private class JdbcSupportSQLiteDatabase(private val connection: Connection) : SupportSQLiteDatabase {

        private fun unsupported(): Nothing =
            throw UnsupportedOperationException("JVM SQLite 마이그레이션 테스트에서는 지원하지 않는 호출")

        override fun execSQL(sql: String) {
            connection.createStatement().use { it.execute(sql) }
        }

        override fun execSQL(sql: String, bindArgs: Array<out Any?>) {
            connection.prepareStatement(sql).use { statement ->
                bindArgs.forEachIndexed { index, value -> statement.setObject(index + 1, value) }
                statement.execute()
            }
        }

        override fun compileStatement(sql: String): SupportSQLiteStatement = unsupported()
        override fun beginTransaction() = unsupported()
        override fun beginTransactionNonExclusive() = unsupported()
        override fun beginTransactionWithListener(listener: android.database.sqlite.SQLiteTransactionListener) = unsupported()
        override fun beginTransactionWithListenerNonExclusive(listener: android.database.sqlite.SQLiteTransactionListener) = unsupported()
        override fun endTransaction() = unsupported()
        override fun setTransactionSuccessful() = unsupported()
        override fun inTransaction(): Boolean = unsupported()
        override val isDbLockedByCurrentThread: Boolean get() = unsupported()
        override fun yieldIfContendedSafely(): Boolean = unsupported()
        override fun yieldIfContendedSafely(sleepAfterYieldDelayMillis: Long): Boolean = unsupported()
        override var version: Int
            get() = unsupported()
            set(value) = unsupported()
        override var maximumSize: Long
            get() = unsupported()
            set(value) = unsupported()
        override fun setMaximumSize(numBytes: Long): Long = unsupported()
        override var pageSize: Long
            get() = unsupported()
            set(value) = unsupported()
        override fun query(query: String): Cursor = unsupported()
        override fun query(query: String, bindArgs: Array<out Any?>): Cursor = unsupported()
        override fun query(query: SupportSQLiteQuery): Cursor = unsupported()
        override fun query(query: SupportSQLiteQuery, cancellationSignal: CancellationSignal?): Cursor = unsupported()
        override fun insert(table: String, conflictAlgorithm: Int, values: ContentValues): Long = unsupported()
        override fun delete(table: String, whereClause: String?, whereArgs: Array<out Any?>?): Int = unsupported()
        override fun update(table: String, conflictAlgorithm: Int, values: ContentValues, whereClause: String?, whereArgs: Array<out Any?>?): Int = unsupported()
        override val isReadOnly: Boolean get() = unsupported()
        override val isOpen: Boolean get() = !connection.isClosed
        override fun needUpgrade(newVersion: Int): Boolean = unsupported()
        override val path: String? get() = unsupported()
        override fun setLocale(locale: Locale) = unsupported()
        override fun setMaxSqlCacheSize(cacheSize: Int) = unsupported()
        override fun setForeignKeyConstraintsEnabled(enable: Boolean) = unsupported()
        override fun enableWriteAheadLogging(): Boolean = unsupported()
        override fun disableWriteAheadLogging() = unsupported()
        override val isWriteAheadLoggingEnabled: Boolean get() = unsupported()
        override val attachedDbs: List<android.util.Pair<String, String>>? get() = unsupported()
        override val isDatabaseIntegrityOk: Boolean get() = unsupported()
        override fun close() = connection.close()
    }
}
