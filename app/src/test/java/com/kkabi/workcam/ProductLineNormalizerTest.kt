package com.kkabi.workcam

import com.kkabi.workcam.data.PhotoEntity
import com.kkabi.workcam.data.PhotoStatus
import com.kkabi.workcam.domain.ContactLensCompany
import com.kkabi.workcam.domain.FilingSearchPolicy
import com.kkabi.workcam.domain.ProductLineNormalizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 제품라인(2차 분류) 정규화 테스트.
 * - Biofinity toric/sphere → 필터 그룹 `Biofinity`
 * - CooperVision(MyDay / 1 day asphere / 1 day toric), Alcon(TOTAL 30 / DAILIES TOTAL 1),
 *   Acuvue(OASYS MAX / OASYS / MOIST / VITA / TruEye / DEFINE) 라인 정규화
 * - 회사별 서브칩 그룹화(productLineCounts)와 직접 선택 옵션
 */
class ProductLineNormalizerTest {

    @Test
    fun biofinityVariants_groupUnderBiofinity() {
        assertEquals("Biofinity toric", ProductLineNormalizer.normalizeProductName("biofinity toric"))
        assertEquals("Biofinity sphere", ProductLineNormalizer.normalizeProductName("BIOFINITY® SPHERE"))
        assertEquals("Biofinity", ProductLineNormalizer.normalizeProductName("BIOFINITY"))

        assertEquals("Biofinity", ProductLineNormalizer.group("Biofinity toric"))
        assertEquals("Biofinity", ProductLineNormalizer.group("Biofinity sphere"))
        assertEquals("Biofinity", ProductLineNormalizer.group("BIOFINITY"))
    }

    @Test
    fun cooperVisionLines_areNormalized() {
        assertEquals("MyDay", ProductLineNormalizer.group("MyDay"))
        assertEquals("MyDay", ProductLineNormalizer.group("my day"))
        assertEquals("1 day asphere", ProductLineNormalizer.group("1 DAY ASPHERE"))
        assertEquals("1 day toric", ProductLineNormalizer.group("1 day toric"))
        assertTrue(ProductLineNormalizer.optionsFor(ContactLensCompany.COOPER_VISION).containsAll(
            listOf("Biofinity", "Biofinity toric", "Biofinity sphere", "MyDay", "1 day asphere", "1 day toric")
        ))
    }

    @Test
    fun alconLines_areNormalized() {
        assertEquals("TOTAL 30", ProductLineNormalizer.group("TOTAL 30"))
        assertEquals("TOTAL 30", ProductLineNormalizer.group("total30"))
        assertEquals("DAILIES TOTAL 1", ProductLineNormalizer.group("DAILIES TOTAL 1"))
        assertEquals("DAILIES TOTAL 1", ProductLineNormalizer.group("dailies total1"))
        assertEquals("AIR OPTIX", ProductLineNormalizer.group("AIR OPTIX"))
        assertEquals("PRECISION 7", ProductLineNormalizer.group("PRECISION7"))
        assertEquals("PRECISION 1", ProductLineNormalizer.group("PRECISION 1"))
    }

    @Test
    fun acuvueLines_areNormalized() {
        val cases = mapOf(
            "1-DAY ACUVUE OASYS MAX" to "OASYS MAX",
            "ACUVUE OASYS MAX" to "OASYS MAX",
            "ACUVUE OASYS" to "OASYS",
            "OASYS for ASTIGMATISM" to "OASYS",
            "OASYS 1-DAY" to "OASYS",
            "OASYS MULTIFOCAL" to "OASYS",
            "1-DAY ACUVUE MOIST" to "MOIST",
            "MOIST MULTIFOCAL" to "MOIST",
            "MOIST ASTIGMATISM" to "MOIST",
            "ACUVUE VITA" to "VITA",
            "1-DAY ACUVUE TruEye" to "TruEye",
            "ACUVUE TRUEYE" to "TruEye",
            "1-DAY ACUVUE DEFINE" to "DEFINE"
        )
        cases.forEach { (raw, expected) ->
            assertEquals("제품라인 '$raw'", expected, ProductLineNormalizer.normalizeProductName(raw))
            assertEquals("필터 그룹 '$raw'", expected, ProductLineNormalizer.group(raw))
        }
        assertNull(ProductLineNormalizer.group(null))
        assertNull(ProductLineNormalizer.group("   "))
    }

    @Test
    fun wordBoundariesPreventFalseMatches() {
        // VITAMIN / MOISTURE 는 VITA / MOIST 라인이 아니다 (정규화는 원문 유지).
        assertEquals("VITAMIN", ProductLineNormalizer.group("VITAMIN"))
        assertEquals("MOISTURE", ProductLineNormalizer.group("MOISTURE"))
        assertFalse(ProductLineNormalizer.group("VITAMIN") == "VITA")
        assertFalse(ProductLineNormalizer.group("MOISTURE") == "MOIST")
    }

    @Test
    fun optionsForCompany_includesAcuvueRepresentativeLines() {
        val acuvue = ProductLineNormalizer.optionsFor(ContactLensCompany.ACUVUE)
        assertTrue(acuvue.containsAll(listOf("OASYS MAX", "OASYS", "MOIST", "VITA", "TruEye", "DEFINE")))
        assertEquals(
            listOf("OASYS MAX", "OASYS", "MOIST", "VITA", "TruEye", "DEFINE", "Acuvue"),
            ProductLineNormalizer.groupsFor(ContactLensCompany.ACUVUE)
        )
        assertTrue(ProductLineNormalizer.optionsFor(ContactLensCompany.UNKNOWN).isEmpty())
        assertTrue(ProductLineNormalizer.optionsFor(ContactLensCompany.ETC).isEmpty())
    }

    @Test
    fun matchesQuery_usesProductLineNameAndGroup() {
        assertTrue(ProductLineNormalizer.matchesQuery("Biofinity toric", "biofinity"))
        assertTrue(ProductLineNormalizer.matchesQuery("Biofinity toric", "toric"))
        assertTrue(ProductLineNormalizer.matchesQuery("OASYS MAX", "oasys"))
        assertTrue(ProductLineNormalizer.matchesQuery("1 day asphere", "asphere"))
        assertFalse(ProductLineNormalizer.matchesQuery("OASYS MAX", "MOIST"))
        assertFalse(ProductLineNormalizer.matchesQuery(null, "OASYS"))
        assertTrue(ProductLineNormalizer.matchesQuery(null, "  "))
    }

    @Test
    fun productLineCounts_groupsAcuvueSubchips() {
        val photos = listOf(
            acuvuePhoto(1, "OASYS MAX"),
            acuvuePhoto(2, "OASYS"),
            acuvuePhoto(3, "OASYS"),
            acuvuePhoto(4, "MOIST"),
            acuvuePhoto(5, "VITA"),
            acuvuePhoto(6, "TruEye"),
            acuvuePhoto(7, "DEFINE"),
            acuvuePhoto(8, null),
            // 다른 회사 사진은 Acuvue 서브칩에 들어가지 않는다.
            PhotoEntity(
                id = 9, fileName = "IMG_9.jpg", thumbName = "IMG_9.thumb.jpg",
                capturedAt = 9, expiresAt = null, status = PhotoStatus.FILED.name,
                folderId = 1L, company = ContactLensCompany.COOPER_VISION.storageValue,
                productName = "Biofinity toric"
            )
        )

        val counts = FilingSearchPolicy.productLineCounts(photos, ContactLensCompany.ACUVUE)

        assertEquals(
            listOf(
                "OASYS MAX" to 1,
                "OASYS" to 2,
                "MOIST" to 1,
                "VITA" to 1,
                "TruEye" to 1,
                "DEFINE" to 1
            ),
            counts
        )
    }

    @Test
    fun productLineCounts_mergesBiofinityVariants() {
        val photos = listOf(
            photo(1, ContactLensCompany.COOPER_VISION, "Biofinity toric"),
            photo(2, ContactLensCompany.COOPER_VISION, "Biofinity sphere"),
            photo(3, ContactLensCompany.COOPER_VISION, "Biofinity"),
            photo(4, ContactLensCompany.COOPER_VISION, "MyDay")
        )
        val counts = FilingSearchPolicy.productLineCounts(photos, ContactLensCompany.COOPER_VISION)
        assertEquals(listOf("Biofinity" to 3, "MyDay" to 1), counts)
    }

    private fun photo(id: Long, company: ContactLensCompany, productName: String?) = PhotoEntity(
        id = id,
        fileName = "IMG_$id.jpg",
        thumbName = "IMG_$id.thumb.jpg",
        capturedAt = id,
        expiresAt = null,
        status = PhotoStatus.FILED.name,
        folderId = 1L,
        company = company.storageValue,
        productName = productName
    )

    private fun acuvuePhoto(id: Long, productName: String?) =
        photo(id, ContactLensCompany.ACUVUE, productName)
}
