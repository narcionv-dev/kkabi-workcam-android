package com.kkabi.workcam

import com.kkabi.workcam.data.PhotoEntity
import com.kkabi.workcam.data.PhotoStatus
import com.kkabi.workcam.domain.ContactLensCompany
import com.kkabi.workcam.domain.FilingSearchPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 파일링 화면 검색 상태·같은 LOT 검색 규칙 테스트.
 *
 * - `searchSameLot(lot)` 은 검색어를 LOT 로 채우고 회사 필터를 `전체`(null)로 초기화한다
 * - 검색 결과에는 다른 회사·미확인 분류의 동일 LOT 은 물론, 임시 보관(미분류·7일 보관) 중인
 *   동일 LOT 사진까지 포함된다 (파일링 폴더만 보던 기존 범위를 해치지 않도록 필터가 없을 때는 그대로)
 */
class FilingSearchPolicyTest {

    private fun photo(
        id: Long,
        lot: String? = null,
        productCode: String? = null,
        company: ContactLensCompany = ContactLensCompany.UNKNOWN,
        folderId: Long? = null,
        capturedAt: Long = id
    ) = PhotoEntity(
        id = id,
        fileName = "IMG_$id.jpg",
        thumbName = "IMG_$id.thumb.jpg",
        capturedAt = capturedAt,
        expiresAt = if (folderId == null) capturedAt + 7 * 86_400_000L else null,
        status = if (folderId == null) PhotoStatus.TEMP.name else PhotoStatus.FILED.name,
        folderId = folderId,
        productCode = productCode,
        lot = lot,
        company = company.storageValue
    )

    @Test
    fun searchSameLot_fillsQuery_andResetsCompanyFilterToAll() {
        val before = FilingSearchPolicy.State(query = "RB5154", companyFilter = ContactLensCompany.ALCON.storageValue)

        val next = FilingSearchPolicy.searchSameLot("499938200010220175", before)

        assertEquals("499938200010220175", next?.query)
        assertNull("회사 필터는 전체(null)로 초기화된다", next?.companyFilter)
        assertNull(next?.company)
        assertTrue(next!!.isSearching)
        assertFalse(next.hasCompanyFilter)
        assertTrue(next.isFiltering)
    }

    @Test
    fun searchSameLot_normalizesLotInput() {
        val next = FilingSearchPolicy.searchSameLot("  l007mgz2hm ")
        assertEquals("L007MGZ2HM", next?.query)
        assertEquals(null, next?.companyFilter)

        val numeric = FilingSearchPolicy.searchSameLot("4999 3820-0010 220175")
        assertEquals("499938200010220175", numeric?.query)
    }

    @Test
    fun searchSameLot_returnsNullForBlankOrUnusableLot() {
        assertNull(FilingSearchPolicy.searchSameLot(null))
        assertNull(FilingSearchPolicy.searchSameLot("   "))
        assertNull(FilingSearchPolicy.searchSameLot("AB"))
    }

    @Test
    fun matches_lotAndProductCodeAndCompanyFilter() {
        val lotPhoto = photo(
            1,
            lot = "499938200010220175",
            company = ContactLensCompany.COOPER_VISION,
            folderId = 10L
        )
        val codePhoto = photo(2, productCode = "RB5154", folderId = 10L)

        // LOT 부분 일치
        assertTrue(FilingSearchPolicy.matches(lotPhoto, FilingSearchPolicy.State(query = "4999382")))
        assertFalse(FilingSearchPolicy.matches(codePhoto, FilingSearchPolicy.State(query = "4999382")))

        // 제품 코드 부분 일치
        assertTrue(FilingSearchPolicy.matches(codePhoto, FilingSearchPolicy.State(query = "rb5154")))
        assertFalse(FilingSearchPolicy.matches(lotPhoto, FilingSearchPolicy.State(query = "rb5154")))

        // 회사 필터: 전체(null)면 다른 회사·미확인도 통과, 선택하면 그 회사만 통과
        assertTrue(FilingSearchPolicy.matches(lotPhoto, FilingSearchPolicy.State()))
        assertTrue(
            FilingSearchPolicy.matches(
                lotPhoto,
                FilingSearchPolicy.State(companyFilter = ContactLensCompany.COOPER_VISION.storageValue)
            )
        )
        assertFalse(
            FilingSearchPolicy.matches(
                lotPhoto,
                FilingSearchPolicy.State(companyFilter = ContactLensCompany.ALCON.storageValue)
            )
        )
    }

    @Test
    fun visiblePhotos_withoutFilter_showsOnlySelectedFolderFilingPhotos() {
        val filed = listOf(
            photo(1, lot = "LOT1111", folderId = 10L),
            photo(2, lot = "LOT2222", folderId = 20L)
        )
        val temp = listOf(photo(3, lot = "LOT1111", folderId = null))

        val result = FilingSearchPolicy.visiblePhotos(filed, temp, selectedFolderId = 10L, state = FilingSearchPolicy.State())

        assertEquals(listOf(1L), result.map { it.id })
    }

    @Test
    fun visiblePhotos_sameLotSearch_includesOtherCompaniesUnknownAndTempPhotos() {
        val filed = listOf(
            photo(1, lot = "499938200010220175", company = ContactLensCompany.COOPER_VISION, folderId = 10L),
            photo(2, lot = "499938200010220175", company = ContactLensCompany.UNKNOWN, folderId = 20L),
            photo(3, lot = "255055017000120929", company = ContactLensCompany.ALCON, folderId = 10L)
        )
        val temp = listOf(
            photo(4, lot = "499938200010220175", company = ContactLensCompany.UNKNOWN, folderId = null),
            photo(5, lot = null, folderId = null)
        )

        val state = FilingSearchPolicy.searchSameLot("499938200010220175", FilingSearchPolicy.State(companyFilter = "Alcon"))!!
        val result = FilingSearchPolicy.visiblePhotos(filed, temp, selectedFolderId = 10L, state = state)

        // 다른 회사(CooperVision)·미확인·다른 폴더·임시 보관까지 모두 포함하고, 다른 LOT 는 빠진다.
        assertEquals(listOf(4L, 2L, 1L), result.map { it.id })
    }

    @Test
    fun visiblePhotos_companyFilterCombinesWithSearch() {
        val filed = listOf(
            photo(1, lot = "ABC12345", company = ContactLensCompany.ALCON, folderId = 10L),
            photo(2, lot = "ABC12345", company = ContactLensCompany.ACUVUE, folderId = 20L)
        )
        val temp = listOf(photo(3, lot = "ABC12345", company = ContactLensCompany.ACUVUE, folderId = null))

        val state = FilingSearchPolicy.State(
            query = "ABC12345",
            companyFilter = ContactLensCompany.ACUVUE.storageValue
        )
        val result = FilingSearchPolicy.visiblePhotos(filed, temp, selectedFolderId = 10L, state = state)

        assertEquals(listOf(3L, 2L), result.map { it.id })
    }
}
