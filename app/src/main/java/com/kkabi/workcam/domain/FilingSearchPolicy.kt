package com.kkabi.workcam.domain

import com.kkabi.workcam.data.PhotoEntity

/**
 * 파일링 화면 검색 상태·같은 LOT 검색 규칙 — 순수 Kotlin(Android 의존 없음).
 *
 * - 검색어(LOT · EXP · 제품 코드 · 제품라인 부분 일치)와 회사 필터(저장값, null = 전체),
 *   제품라인(서브칩) 필터(정규화 그룹 이름, null = 전체)를 함께 들고 있는다.
 * - 사진 상세의 `같은 LOT 검색` 은 [searchSameLot] 으로 검색어를 채우고
 *   회사·제품라인 필터를 `전체`(null)로 초기화해 다른 회사·미확인 분류에 있는 동일 LOT 도 빠짐없이 찾는다.
 * - 검색어나 회사·제품라인 필터가 걸리면 파일링 폴더뿐 아니라 **임시 보관(미분류·7일 보관) 사진까지** 함께
 *   뒤져서 같은 LOT 이 임시 보관함에 있어도 빠지지 않게 한다. (필터가 없으면 기존처럼 선택한 폴더만)
 */
object FilingSearchPolicy {

    /** 파일링 화면 검색 상태. [companyFilter] 는 회사 저장값, [productLineFilter] 는 정규화된 제품라인 그룹. */
    data class State(
        val query: String = "",
        val companyFilter: String? = null,
        val productLineFilter: String? = null
    ) {
        val company: ContactLensCompany? get() = ContactLensCompany.fromStorage(companyFilter)
        val productLine: String? get() = productLineFilter?.trim()?.takeIf { it.isNotEmpty() }
        val isSearching: Boolean get() = query.isNotBlank()
        val hasCompanyFilter: Boolean get() = company != null
        val hasProductLineFilter: Boolean get() = productLine != null
        val isFiltering: Boolean get() = isSearching || hasCompanyFilter || hasProductLineFilter
    }

    /**
     * 같은 LOT 검색 상태 — LOT 검색어를 채우고 회사·제품라인 필터를 `전체`(null)로 초기화한다.
     * LOT 가 비었거나 너무 짧아 검색어로 쓸 수 없으면 null(상태 변경 없음).
     */
    fun searchSameLot(lot: String?, current: State = State()): State? {
        val cleaned = LotParser.sanitizeInput(lot) ?: return null
        return current.copy(query = cleaned, companyFilter = null, productLineFilter = null)
    }

    /** 사진이 현재 검색 상태(검색어 + 회사 필터 + 제품라인 필터)에 맞는가. */
    fun matches(photo: PhotoEntity, state: State): Boolean {
        val activeCompany = state.company
        val companyOk = activeCompany == null || photo.lotCompany == activeCompany
        val activeLine = state.productLine
        val lineOk = activeLine == null || ProductLineNormalizer.group(photo.productName) == activeLine
        val queryOk = !state.isSearching || matchesQuery(photo, state.query)
        return companyOk && lineOk && queryOk
    }

    /** 검색어가 사진의 제품 코드 · LOT · EXP(유효기한) · 제품라인 중 하나라도 부분 일치하는가. */
    fun matchesQuery(photo: PhotoEntity, query: String): Boolean =
        ProductCodeParser.matches(photo.productCode, query) ||
            LotParser.matches(photo.lot, query) ||
            expiryMatches(photo.productExpiry, query) ||
            ProductLineNormalizer.matchesQuery(photo.productName, query)

    /**
     * EXP(유효기한, 예: `2033-01-31`) 검색 — 하이픈·점·슬래시를 무시한 숫자 부분 일치.
     * - `2033` → `2033-01-31` 매칭
     * - `2033-01` / `203301` → `2033-01-31` 매칭
     * - `2032-09-30` / `20320930` → `2032-09-30` 매칭
     * - 유효기한이 없는 사진(null/공백)은 항상 불일치.
     */
    fun expiryMatches(expiry: String?, query: String): Boolean {
        if (expiry.isNullOrBlank()) return false
        val q = query.trim()
        if (q.isEmpty()) return false
        // 날짜 검색어는 숫자와 구분 기호(- . / 공백)만 허용한다.
        if (q.any { !(it.isDigit() || it in "-./ ") }) return false
        val queryDigits = q.filter { it.isDigit() }
        if (queryDigits.isEmpty()) return false
        val expiryDigits = expiry.filter { it.isDigit() }
        return expiryDigits.contains(queryDigits)
    }

    /**
     * 회사별 제품라인 서브칩 개수 — 회사가 선택된 사진 중 `productName` 이 있는 것만
     * [ProductLineNormalizer.group] 으로 묶어 센다. 표준 순서를 우선하고 나머지는 많은 순.
     */
    fun productLineCounts(
        photos: List<PhotoEntity>,
        company: ContactLensCompany?
    ): List<Pair<String, Int>> {
        if (company == null) return emptyList()
        val counts = LinkedHashMap<String, Int>()
        for (photo in photos) {
            if (photo.lotCompany != company) continue
            val line = ProductLineNormalizer.group(photo.productName) ?: continue
            counts[line] = (counts[line] ?: 0) + 1
        }
        val preferred = ProductLineNormalizer.groupsFor(company)
        return counts.entries
            .sortedWith(
                compareBy<Map.Entry<String, Int>> { entry ->
                    preferred.indexOf(entry.key).let { if (it < 0) Int.MAX_VALUE else it }
                }.thenByDescending { it.value }.thenBy { it.key }
            )
            .map { it.key to it.value }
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
