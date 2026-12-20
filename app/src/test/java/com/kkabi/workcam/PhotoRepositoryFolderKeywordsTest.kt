package com.kkabi.workcam

import com.kkabi.workcam.data.FilingFolderEntity
import com.kkabi.workcam.data.FolderResult
import com.kkabi.workcam.data.PhotoRepository
import com.kkabi.workcam.domain.FolderAutoClassifier
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** 폴더 자동 분류 키워드 저장·검증 — 추가·수정 시 정리/검증하고 null 인자는 기존 키워드를 유지한다. */
class PhotoRepositoryFolderKeywordsTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val now = 1_800_000_000_000L

    private fun repository(root: java.io.File, folders: FakeFilingFolderDao): PhotoRepository =
        PhotoRepository(FakePhotoDao(), folders, FakePhotoFiles(root), FakeGalleryExport(), clock = { now })

    @Test
    fun addFolder_normalizesValidatesAndSavesKeywords() = runBlocking {
        val root = tempFolder.newFolder("keywords-add")
        val folders = FakeFilingFolderDao(
            listOf(FilingFolderEntity(id = 1L, name = "기본 폴더", createdAt = 1L, isDefault = true))
        )
        val repository = repository(root, folders)

        val added = repository.addFolder("  선글라스 ", " 뿔테 , 썬글라스 , rb , 뿔테 ")
        assertTrue(added is FolderResult.Success)
        val folder = (added as FolderResult.Success).folder
        assertEquals("선글라스", folder.name)
        assertEquals("뿔테, 썬글라스, rb", folder.keywords)
        assertEquals("뿔테, 썬글라스, rb", folders.rows.getValue(folder.id).keywords)

        // 키워드 검증 실패 시 폴더를 만들지 않는다.
        val before = folders.rows.size
        assertTrue(repository.addFolder("새 폴더", "가".repeat(FolderAutoClassifier.MAX_KEYWORD_LENGTH + 1)) is FolderResult.Invalid)
        val tooMany = (1..FolderAutoClassifier.MAX_KEYWORD_COUNT + 1).joinToString(", ") { "k$it" }
        assertTrue(repository.addFolder("새 폴더", tooMany) is FolderResult.Invalid)
        assertEquals(before, folders.rows.size)

        // 키워드 없이 추가해도 된다.
        val plain = repository.addFolder("빈 키워드 폴더")
        assertTrue(plain is FolderResult.Success)
        assertEquals("", (plain as FolderResult.Success).folder.keywords)
    }

    @Test
    fun renameFolder_updatesKeywords_whenGiven_andKeepsThemWhenNull() = runBlocking {
        val root = tempFolder.newFolder("keywords-rename")
        val folders = FakeFilingFolderDao(
            listOf(
                FilingFolderEntity(id = 1L, name = "기본 폴더", createdAt = 1L, isDefault = true),
                FilingFolderEntity(id = 2L, name = "렌즈", createdAt = 2L, keywords = "렌즈, 단초점")
            )
        )
        val repository = repository(root, folders)

        // 키워드를 넘기지 않으면 기존 키워드를 그대로 둔 채 이름만 바꾼다.
        val renamed = repository.renameFolder(2L, "렌즈·봉투")
        assertTrue(renamed is FolderResult.Success)
        assertEquals("렌즈·봉투", (renamed as FolderResult.Success).folder.name)
        assertEquals("렌즈, 단초점", renamed.folder.keywords)
        assertEquals("렌즈, 단초점", folders.rows.getValue(2L).keywords)

        // 키워드를 함께 넘기면 정리해 저장한다.
        val updated = repository.renameFolder(2L, "렌즈·봉투", " 렌즈 ,  누진 , 변색 ")
        assertTrue(updated is FolderResult.Success)
        assertEquals("렌즈, 누진, 변색", (updated as FolderResult.Success).folder.keywords)

        // 잘못된 키워드면 변경하지 않는다.
        assertNotNull(repository.renameFolder(2L, "렌즈", "가".repeat(FolderAutoClassifier.MAX_KEYWORDS_LENGTH + 1)) as? FolderResult.Invalid)
        assertEquals("렌즈, 누진, 변색", folders.rows.getValue(2L).keywords)

        // 저장된 키워드가 곧 자동 분류 추천에 쓰인다.
        val suggestion = FolderAutoClassifier.classify("HOYA 변색 누진 렌즈", folders.getAll())
        assertEquals("렌즈·봉투", suggestion?.folder?.name)
    }
}
