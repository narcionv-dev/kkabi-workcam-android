package com.kkabi.workcam

import com.kkabi.workcam.data.FilingFolderEntity
import com.kkabi.workcam.domain.FilingPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 파일링(폴더) 정책 테스트 — 이름 정리·검증, 기본 폴더 보호, 삭제 확인 문구. */
class FilingPolicyTest {

    private val defaultFolder = FilingFolderEntity(id = 1, name = "기본 폴더", createdAt = 1L, isDefault = true)
    private val userFolder = FilingFolderEntity(id = 2, name = "선글라스", createdAt = 2L, isDefault = false)

    @Test
    fun normalizeName_trimsAndCollapsesSpaces() {
        assertEquals("고객 주문", FilingPolicy.normalizeName("  고객   주문  "))
        assertEquals("기본 폴더", FilingPolicy.normalizeName("기본 폴더"))
        assertEquals("", FilingPolicy.normalizeName("   "))
    }

    @Test
    fun validateName_rejectsEmptyTooLongAndDuplicate() {
        assertNotNull(FilingPolicy.validateName("   ", listOf("기본 폴더")))
        assertNotNull(FilingPolicy.validateName("가".repeat(FilingPolicy.MAX_NAME_LENGTH + 1), emptyList()))
        // 공백을 정리한 뒤 같은 이름이면 중복으로 막는다.
        assertNotNull(FilingPolicy.validateName("  기본   폴더 ", listOf("기본 폴더")))
        assertEquals("같은 이름의 폴더가 이미 있습니다.", FilingPolicy.validateName("선글라스", listOf("선글라스")))
    }

    @Test
    fun validateName_acceptsValidNamesIncludingMaxLength() {
        assertNull(FilingPolicy.validateName("선글라스", listOf("기본 폴더")))
        assertNull(FilingPolicy.validateName("가".repeat(FilingPolicy.MAX_NAME_LENGTH), emptyList()))
        assertNull(FilingPolicy.validateName("  뿔테 2026 ", listOf("기본 폴더")))
    }

    @Test
    fun defaultFolderCannotBeDeleted_butUserFolderCan() {
        assertFalse(FilingPolicy.canDeleteFolder(defaultFolder))
        assertTrue(FilingPolicy.canDeleteFolder(userFolder))
        assertTrue(FilingPolicy.defaultFolderDeleteBlockedMessage().contains("기본 폴더"))
    }

    @Test
    fun deleteFolderConfirm_mentionsPhotosAndIrreversibility() {
        val withPhotos = FilingPolicy.deleteFolderConfirmMessage("선글라스", 7)
        assertTrue(withPhotos.contains("「선글라스」"))
        assertTrue(withPhotos.contains("7장"))
        assertTrue(withPhotos.contains("되돌릴 수 없습니다"))
        assertEquals("폴더·사진 삭제(7장)", FilingPolicy.deleteFolderConfirmLabel(7))

        val empty = FilingPolicy.deleteFolderConfirmMessage("선글라스", 0)
        assertTrue(empty.contains("사진이 없습니다"))
        assertEquals("폴더 삭제", FilingPolicy.deleteFolderConfirmLabel(0))
    }

    @Test
    fun messagesAndLabels_areConsistent() {
        assertEquals("「선글라스」 폴더에 3장을 저장했습니다.", FilingPolicy.fileMessage("선글라스", 3))
        assertEquals("「선글라스」 폴더를 만들고 2장을 저장했습니다.", FilingPolicy.fileToNewFolderMessage("선글라스", 2))
        assertEquals("「선글라스」 폴더와 사진 4장을 삭제했습니다.", FilingPolicy.folderDeletedMessage("선글라스", 4))
        assertEquals("「선글라스」 폴더를 삭제했습니다.", FilingPolicy.folderDeletedMessage("선글라스", 0))
        assertEquals("폴더 2개 · 5장 · 만기 없음 (영구 보관)", FilingPolicy.folderSummary(2, 5))
        assertEquals("폴더 저장", FilingPolicy.pickerTitle(1))
        assertEquals("폴더 저장 (3장)", FilingPolicy.pickerTitle(3))
        assertEquals("새 폴더 만들고 저장", FilingPolicy.newFolderSaveLabel(1))
        assertEquals("새 폴더 만들고 3장 저장", FilingPolicy.newFolderSaveLabel(3))
        assertEquals("기본 폴더", FilingPolicy.DEFAULT_FOLDER_NAME)
    }
}
