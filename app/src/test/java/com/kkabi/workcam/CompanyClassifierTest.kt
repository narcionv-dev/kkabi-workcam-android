package com.kkabi.workcam

import com.kkabi.workcam.domain.CompanyClassifier
import com.kkabi.workcam.domain.ContactLensCompany
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 회사 판정 테스트.
 * - ① GTIN 전체 정확 일치 → ② OCR 브랜드/제품 라인 → ③ 미확인 순서
 * - GTIN 접두사만으로는 절대 회사를 확정하지 않는다
 * - 실제 테스트 데이터 3건(CooperVision MyDay / Acuvue / 미확인) 검증
 */
class CompanyClassifierTest {

    @Test
    fun gtinExactMatch_recommendsCompanyWithGtinReason() {
        val cooper = CompanyClassifier.classify("00190090435414", "")
        assertEquals(ContactLensCompany.COOPER_VISION, cooper.company)
        assertEquals("gtin:00190090435414", cooper.reason)
        assertEquals("MyDay", cooper.productName)
        assertTrue(cooper.isRecommended)

        val acuvue = CompanyClassifier.classify("00733905677649", "")
        assertEquals(ContactLensCompany.ACUVUE, acuvue.company)
        assertEquals("gtin:00733905677649", acuvue.reason)
        assertEquals("Acuvue(J&J)", acuvue.company.storageValue)
        assertTrue(acuvue.isRecommended)
    }

    @Test
    fun unknownGtin_00198651414298_isUnknown() {
        val result = CompanyClassifier.classify("00198651414298", "")
        assertEquals(ContactLensCompany.UNKNOWN, result.company)
        assertEquals(CompanyClassifier.REASON_NONE, result.reason)
        assertEquals("미확인", result.company.storageValue)
        assertFalse(result.isRecommended)
    }

    @Test
    fun gtinPrefixAlone_neverClassifiesCompany() {
        // 0019009 → CooperVision 같은 접두사 추측 금지
        assertEquals(ContactLensCompany.UNKNOWN, CompanyClassifier.classify("0019009", "").company)
        assertEquals(ContactLensCompany.UNKNOWN, CompanyClassifier.classify("0019507", "").company)
        assertEquals(ContactLensCompany.UNKNOWN, CompanyClassifier.classify("0073390", "").company)
        // 0019009 로 시작하는 유효한 14자리지만 사전에 없는 GTIN
        val notInCatalog = "00190090000000"
        assertEquals(ContactLensCompany.UNKNOWN, CompanyClassifier.classify(notInCatalog, "").company)
        // 0019507 prefix 로 시작하는 다른 GTIN
        assertEquals(ContactLensCompany.UNKNOWN, CompanyClassifier.classify("00195070000000", "").company)
    }

    @Test
    fun priorityGtinExactWinsOverOcrBrand() {
        // GTIN 은 CooperVision 인데 OCR 에 ACUVUE 가 있어도 GTIN 정확 일치가 우선
        val cooper = CompanyClassifier.classify("00190090435414", "ACUVUE OASYS")
        assertEquals(ContactLensCompany.COOPER_VISION, cooper.company)
        assertEquals("gtin:00190090435414", cooper.reason)

        // GTIN 은 Acuvue — OCR 에 MyDay 가 있어도 GTIN 우선
        val acuvue = CompanyClassifier.classify("00733905677649", "MyDay BIOFINITY")
        assertEquals(ContactLensCompany.ACUVUE, acuvue.company)
        assertEquals("gtin:00733905677649", acuvue.reason)
    }

    @Test
    fun unknownGtin_fallsBackToOcrBrand() {
        val cooper = CompanyClassifier.classify("00198651414298", "CooperVision MyDay")
        assertEquals(ContactLensCompany.COOPER_VISION, cooper.company)
        assertEquals("brand:MYDAY", cooper.reason)
        assertTrue(cooper.isRecommended)

        val acuvue = CompanyClassifier.classify("00198651414298", "1-DAY ACUVUE MOIST")
        assertEquals(ContactLensCompany.ACUVUE, acuvue.company)
    }

    @Test
    fun ocrBrandKeywords_classifyAllSupportedCompanies() {
        val cases = mapOf(
            "AIR OPTIX" to ContactLensCompany.ALCON,
            "TOTAL30" to ContactLensCompany.ALCON,
            "PRECISION7" to ContactLensCompany.ALCON,
            "ACUVUE" to ContactLensCompany.ACUVUE,
            "OASYS" to ContactLensCompany.ACUVUE,
            "MOIST" to ContactLensCompany.ACUVUE,
            "VITA" to ContactLensCompany.ACUVUE,
            "MyDay" to ContactLensCompany.COOPER_VISION,
            "BIOFINITY" to ContactLensCompany.COOPER_VISION,
            "PROCLEAR" to ContactLensCompany.COOPER_VISION,
            "BAUSCH + LOMB" to ContactLensCompany.BAUSCH_LOMB,
            "BIO TRUE" to ContactLensCompany.BAUSCH_LOMB,
            "CLAREN" to ContactLensCompany.INTEROJO,
            "인터로조" to ContactLensCompany.INTEROJO
        )
        cases.forEach { (text, expected) ->
            val result = CompanyClassifier.classify(null, text)
            assertEquals("OCR '$text'", expected, result.company)
            assertTrue("OCR '$text' 는 추천이어야 한다", result.isRecommended)
            assertTrue(result.reason.startsWith("brand:"))
        }
    }

    @Test
    fun ocrBrandMatching_isCaseSpaceAndPunctuationInsensitive() {
        assertEquals(ContactLensCompany.COOPER_VISION, CompanyClassifier.classify(null, "my day").company)
        assertEquals(ContactLensCompany.COOPER_VISION, CompanyClassifier.classify(null, "MY\nDAY").company)
        assertEquals(ContactLensCompany.ALCON, CompanyClassifier.classify(null, "AIR-OPTIX").company)
        assertEquals(ContactLensCompany.ALCON, CompanyClassifier.classify(null, "AIROPTIX").company)
        assertEquals(ContactLensCompany.BAUSCH_LOMB, CompanyClassifier.classify(null, "BIO-TRUE").company)
    }

    @Test
    fun ocrBrandMatching_doesNotMatchInsideOtherWords() {
        // VITA 가 VITAMIN 안에서, MOIST 가 MOISTURE 안에서 잘못 매칭되면 안 된다
        assertEquals(ContactLensCompany.UNKNOWN, CompanyClassifier.classify(null, "VITAMIN").company)
        assertEquals(ContactLensCompany.UNKNOWN, CompanyClassifier.classify(null, "MOISTURE").company)
        assertEquals(ContactLensCompany.UNKNOWN, CompanyClassifier.classify(null, "ACETATE").company)
    }

    @Test
    fun noInformation_isUnknown_noGuessing() {
        val unknown = CompanyClassifier.classify(null, "")
        assertEquals(ContactLensCompany.UNKNOWN, unknown.company)
        assertEquals(CompanyClassifier.REASON_NONE, unknown.reason)
        assertFalse(unknown.isRecommended)

        val random = CompanyClassifier.classify(null, "RAY-BAN RB5154 49□21-145")
        assertEquals(ContactLensCompany.UNKNOWN, random.company)
    }

    @Test
    fun companyValues_andManualReason_areSupported() {
        listOf(
            "Alcon", "Acuvue(J&J)", "CooperVision", "Bausch+Lomb",
            "인터로조(클라렌)", "기타", "미확인"
        ).forEach { value ->
            assertNotNull("지원 회사 값: $value", ContactLensCompany.fromStorage(value))
        }
        assertEquals(ContactLensCompany.ETC, ContactLensCompany.fromStorage("기타"))
        assertEquals(ContactLensCompany.INTEROJO, ContactLensCompany.fromStorage("인터로조"))
        // 수동 선택 결과는 추천 배지 대상이 아니다
        val manual = CompanyClassifier.classify("00190090435414", "").copy(
            reason = CompanyClassifier.REASON_MANUAL
        )
        assertFalse(manual.isRecommended)
        assertEquals(ContactLensCompany.ETC.storageValue, "기타")
        assertEquals(ContactLensCompany.UNKNOWN.storageValue, "미확인")
    }
}
