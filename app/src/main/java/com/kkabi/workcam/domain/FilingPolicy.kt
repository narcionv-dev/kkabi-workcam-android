package com.kkabi.workcam.domain

import com.kkabi.workcam.data.FilingFolderEntity

/**
 * 파일링(폴더별 영구 보관) 공간 규칙 — 순수 계산(Android 의존 없음).
 *
 * - 기본 폴더("기본 폴더")가 항상 1개 있으며 삭제할 수 없다(이름 변경은 가능).
 * - 폴더 이름은 앞뒤 공백 제거·연속 공백 정리 후 1~[MAX_NAME_LENGTH]자, 같은 이름 중복 불가.
 * - 폴더 삭제는 확인 다이얼로그로 소속 사진 건수를 명시하고, 소속 사진도 함께 영구 삭제한다.
 */
object FilingPolicy {
    const val DEFAULT_FOLDER_NAME = "기본 폴더"
    const val MAX_NAME_LENGTH = 20

    private val multipleSpaces = Regex("\\s+")

    fun normalizeName(raw: String): String = raw.trim().replace(multipleSpaces, " ")

    /** 폴더 이름 검증. 문제가 없으면 null, 있으면 사용자에게 보여줄 메시지. */
    fun validateName(raw: String, existingNames: Collection<String>): String? {
        val name = normalizeName(raw)
        return when {
            name.isEmpty() -> "폴더 이름을 입력해 주세요."
            name.length > MAX_NAME_LENGTH -> "폴더 이름은 ${MAX_NAME_LENGTH}자 이하로 입력해 주세요."
            existingNames.any { normalizeName(it) == name } -> "같은 이름의 폴더가 이미 있습니다."
            else -> null
        }
    }

    /** 기본 폴더는 삭제할 수 없다. 사용자가 만든 폴더만 삭제할 수 있다. */
    fun canDeleteFolder(folder: FilingFolderEntity): Boolean = !folder.isDefault

    fun defaultFolderDeleteBlockedMessage(): String =
        "기본 폴더는 삭제할 수 없습니다. 이름을 바꾸거나 다른 폴더에 저장하세요."

    fun deleteFolderConfirmTitle(): String = "폴더 삭제"

    fun deleteFolderConfirmMessage(folderName: String, photoCount: Int): String =
        if (photoCount > 0) {
            "「$folderName」 폴더와 이 폴더의 사진 ${photoCount}장을 함께 삭제할까요?\n" +
                "원본·썸네일·기록이 모두 삭제되며 되돌릴 수 없습니다."
        } else {
            "「$folderName」 폴더를 삭제할까요?\n폴더 안에 사진이 없습니다."
        }

    fun deleteFolderConfirmLabel(photoCount: Int): String =
        if (photoCount > 0) "폴더·사진 삭제(${photoCount}장)" else "폴더 삭제"

    fun folderDeletedMessage(folderName: String, deletedPhotos: Int): String =
        if (deletedPhotos > 0) "「$folderName」 폴더와 사진 ${deletedPhotos}장을 삭제했습니다."
        else "「$folderName」 폴더를 삭제했습니다."

    fun fileMessage(folderName: String, count: Int): String =
        "「$folderName」 폴더에 ${count}장을 저장했습니다."

    fun fileToNewFolderMessage(folderName: String, count: Int): String =
        "「$folderName」 폴더를 만들고 ${count}장을 저장했습니다."

    fun fileNothingMessage(): String = "폴더에 저장할 사진이 없습니다."

    /** 파일링 공간 헤더 요약 — 만기 없음(영구 보관)을 분명히 표시. */
    fun folderSummary(folderCount: Int, photoCount: Int): String =
        "폴더 ${folderCount}개 · ${photoCount}장 · 만기 없음 (영구 보관)"

    fun pickerTitle(photoCount: Int): String =
        if (photoCount >= 2) "폴더 저장 (${photoCount}장)" else "폴더 저장"

    fun pickerNewFolderRowLabel(): String = "새 폴더 만들고 저장"

    fun newFolderSaveLabel(photoCount: Int): String =
        if (photoCount >= 2) "새 폴더 만들고 ${photoCount}장 저장" else "새 폴더 만들고 저장"

    fun addFolderDialogTitle(): String = "새 폴더"

    fun renameFolderDialogTitle(): String = "폴더 수정"

    fun updateFolderDialogTitle(): String = "폴더 수정"

    fun movePickerTitle(photoCount: Int): String =
        if (photoCount >= 2) "폴더 이동 (${photoCount}장)" else "폴더 이동"

    fun folderAddedMessage(folderName: String): String = "「$folderName」 폴더를 만들었습니다."

    fun folderRenamedMessage(folderName: String): String = "폴더 이름을 「$folderName」로 바꿨습니다."

    fun folderUpdatedMessage(folderName: String): String = "「$folderName」 폴더를 수정했습니다."

    fun folderNoKeywordsLabel(): String = "자동 분류 키워드 없음 · 수정에서 추가"

    fun folderKeywordsLabel(keywords: String): String =
        if (keywords.isBlank()) folderNoKeywordsLabel() else "키워드: $keywords"

    /** 자동 분류 추천 버튼 문구 — 예: "📁 추천: 안경테". */
    fun autoSuggestLabel(folderName: String): String = "📁 추천: $folderName"

    fun autoSuggestMatchedLabel(matchedKeywords: List<String>): String =
        "일치 키워드: ${matchedKeywords.joinToString(", ")}"

    fun autoSuggestSaveHint(photoCount: Int): String =
        if (photoCount >= 2) "탭 1번으로 ${photoCount}장 바로 저장" else "탭 1번으로 바로 저장"

    fun autoSuggestEmptyHint(): String = "일치하는 자동 분류 키워드가 없습니다."
}
