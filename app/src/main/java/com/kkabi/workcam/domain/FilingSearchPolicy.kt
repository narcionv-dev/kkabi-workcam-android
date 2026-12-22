package com.kkabi.workcam.domain

import com.kkabi.workcam.data.PhotoEntity

/**
 * 파일링 화면 검색 상태·같은 LOT 검색 규칙 — 순수 Kotlin(Android 의존 없음).
 *
 * - 검색어(LOT·제품 코드 부분 일치)와 회사 필터(저장값, null = 전체)를 함께 들고 있는다.
 * - 사진 상세의 `같은 LOT 검색` 은 [searchSameLot] 으로 검색어를 채우고
 *   회사 필터를 `전체`(null)로 초기화해 다른 회사·미확인 분류에 있는 동일 LOT 도 빠짐없이 찾는다.
 * - 검색어나 회사 필터가 걸리면 파일링 폴더뿐 아니라 **임시 보관(미분류·7일 보관) 사진까지** 함께
 *   뒤져서 같은 LOT 이 임시 보관함에 있어도 빠지지 않게 한다. (필터가 없으면 기존처럼 선택한 폴더만)
 */
object FilingSearchPolicy {

    /** 파일링 화면 검색 상태. [companyFilter] 는 회사 저장값이고 null 이면 `전체`. */
    data class State(
        val query: String = "",
        val companyFilter: String? = null
    ) {
        val company: ContactLensCompany? get() = ContactLensCompany.fromStorage(companyFilter)
        val isSearching: Boolean get() = query.isNotBlank()
        val hasCompanyFilter: Boolean get() = company != null
        val isFiltering: Boolean get() = isSearching || hasCompanyFilter
    }

    /**
     * 같은 LOT 검색 상태 — LOT 검색어를 채우고 회사 필터를 `전체`(null)로 초기화한다.
     * LOT 가 비었거나 너무 짧아 검색어로 쓸 수 없으면 null(상태 변경 없음).
     */
    fun searchSameLot(lot: String?, current: State = State()): State? {
        val cleaned = LotParser.sanitizeInput(lot) ?: return null
        return current.copy(query = cleaned, companyFilter = null)
    }

    /** 사진이 현재 검색 상태(검색어 + 회사 필터)에 맞는가. 검색어가 비면 제품 코드·LOT 는 항상 통과. */
    fun matches(photo: PhotoEntity, state: State): Boolean {
        val activeCompany = state.company
        val companyOk = activeCompany == null || photo.lotCompany == activeCompany
        val queryOk = !state.isSearching ||
            ProductCodeParser.matches(photo.productCode, state.query) ||
            LotParser.matches(photo.lot, state.query)
        return companyOk && queryOk
    }

    /**
     * 파일링 화면에 보여 줄 사진 목록.
     * - [state] 가 필터링 중이면 파일링 사진([filedPhotos])과 임시 보관 사진([tempPhotos])을 모두
     *   검색 범위에 넣는다 — 다른 회사·미확인 분류의 동일 LOT, 임시 보관 중인 동일 LOT 도 보인다.
     * - 필터가 없으면 기존 규칙대로 선택한 폴더([selectedFolderId])의 파일링 사진만 보인다.
     * - 최신 촬영 순(같으면 id 큰 순)으로 정렬한다.
     */
    fun visiblePhotos(
        filedPhotos: List<PhotoEntity>,
        tempPhotos: List<PhotoEntity>,
        selectedFolderId: Long?,
        state: State
    ): List<PhotoEntity> {
        val base = if (state.isFiltering) {
            (filedPhotos + tempPhotos).filter { matches(it, state) }
        } else {
            if (selectedFolderId == null) emptyList()
            else filedPhotos.filter { it.folderId == selectedFolderId }
        }
        return base.sortedWith(
            compareByDescending<PhotoEntity> { it.capturedAt }.thenByDescending { it.id }
        )
    }
}
