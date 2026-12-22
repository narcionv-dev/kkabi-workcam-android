package com.kkabi.workcam.domain

import java.text.Normalizer

/**
 * 제품라인(2차 분류) 정규화 — 순수 Kotlin(Android 의존 없음).
 *
 * 1차 회사([CompanyClassifier]) 아래에서 저장된 `photos.productName` 값을
 * 사람이 읽기 좋은 **제품라인** 이름과 **필터 서브칩 그룹**으로 정리한다.
 * Room v4 스키마를 바꾸지 않고 기존 `productName` 컬럼을 그대로 재활용한다.
 *
 * 예:
 * - `Biofinity toric` / `Biofinity sphere` → 필터 그룹 `Biofinity`
 * - `MyDay`, `1 day asphere`, `1 day toric`
 * - `TOTAL 30`, `DAILIES TOTAL 1`, `AIR OPTIX`, `PRECISION 7`, `PRECISION 1`
 * - `OASYS MAX`, `OASYS`, `MOIST`, `VITA`, `TruEye`, `DEFINE` (Acuvue)
 */
object ProductLineNormalizer {

    const val MAX_LENGTH = 40

    /** 필터 서브칩 그룹 이름. 대부분 제품라인 이름과 같고, Biofinity 변형만 `Biofinity` 로 묶는다. */
    private val GROUP_BY_PRODUCT_LINE: Map<String, String> = mapOf(
        "Biofinity toric" to "Biofinity",
        "Biofinity sphere" to "Biofinity",
        "Biofinity" to "Biofinity",
        "MyDay" to "MyDay",
        "1 day asphere" to "1 day asphere",
        "1 day toric" to "1 day toric",
        "OASYS MAX" to "OASYS MAX",
        "OASYS" to "OASYS",
        "MOIST" to "MOIST",
        "VITA" to "VITA",
        "TruEye" to "TruEye",
        "DEFINE" to "DEFINE",
        "TOTAL 30" to "TOTAL 30",
        "DAILIES TOTAL 1" to "DAILIES TOTAL 1",
        "DAILIES TOTAL" to "DAILIES TOTAL",
        "DAILIES" to "DAILIES",
        "AIR OPTIX" to "AIR OPTIX",
        "PRECISION 7" to "PRECISION 7",
        "PRECISION 1" to "PRECISION 1",
        "Proclear" to "Proclear",
        "AVARIA" to "AVARIA",
        "BIO TRUE" to "BIO TRUE",
        "SOFLENS" to "SOFLENS",
        "PUREVISION" to "PUREVISION",
        "CLAREN" to "CLAREN",
        "Acuvue" to "Acuvue"
    )

    /** 회사별 대표 제품라인 — 직접 선택 칩 및 필터 서브칩의 기본 순서. */
    private val OPTIONS_BY_COMPANY: Map<ContactLensCompany, List<String>> = mapOf(
        ContactLensCompany.ALCON to listOf(
            "TOTAL 30", "DAILIES TOTAL 1", "DAILIES", "AIR OPTIX", "PRECISION 7", "PRECISION 1"
        ),
        ContactLensCompany.ACUVUE to listOf(
            "OASYS MAX", "OASYS", "MOIST", "VITA", "TruEye", "DEFINE", "Acuvue"
        ),
        ContactLensCompany.COOPER_VISION to listOf(
            "Biofinity", "Biofinity toric", "Biofinity sphere",
            "MyDay", "1 day asphere", "1 day toric", "Proclear", "AVARIA"
        ),
        ContactLensCompany.BAUSCH_LOMB to listOf("BIO TRUE", "SOFLENS", "PUREVISION"),
        ContactLensCompany.INTEROJO to listOf("CLAREN")
    )

    /**
     * 사용자가 입력·선택한 제품라인 문자열을 정규화한다.
     * 빈 값이면 null, 알려진 라인이면 표시 이름(예: `biofinity toric` → `Biofinity toric`),
     * 모르는 값은 공백 정리만 한 원문을 최대 [MAX_LENGTH]자로 돌려준다.
     */
    fun normalizeProductName(raw: String?): String? {
        val cleaned = raw
            ?.let { Normalizer.normalize(it, Normalizer.Form.NFKC) }
            ?.trim()
            ?.replace(Regex("\\s+"), " ")
            ?.take(MAX_LENGTH)
            ?.takeIf { it.isNotEmpty() }
            ?: return null
        return canonicalProductName(cleaned) ?: cleaned
    }

    /** 필터 서브칩 그룹 이름. 예: `Biofinity toric` → `Biofinity`, `OASYS MAX` → `OASYS MAX`. */
    fun group(productName: String?): String? {
        val canonical = normalizeProductName(productName) ?: return null
        return GROUP_BY_PRODUCT_LINE[canonical] ?: canonical
    }

    /** 검색어가 제품라인(표시 이름 또는 필터 그룹)과 부분 일치하는지(대소문자·공백·기호 무시). */
    fun matchesQuery(productName: String?, query: String): Boolean {
        val q = compact(query)
        if (q.isEmpty()) return true
        val name = productName?.trim().orEmpty()
        if (name.isEmpty()) return false
        if (compact(name).contains(q)) return true
        val group = group(name) ?: return false
        return compact(group).contains(q)
    }

    /** 회사별 대표 제품라인 목록(직접 선택 칩). 지원하지 않는 회사(미확인·기타)는 빈 목록. */
    fun optionsFor(company: ContactLensCompany?): List<String> =
        OPTIONS_BY_COMPANY[company].orEmpty()

    /** 회사별 필터 서브칩 그룹 순서(중복 그룹 제거). */
    fun groupsFor(company: ContactLensCompany?): List<String> =
        optionsFor(company).mapNotNull { GROUP_BY_PRODUCT_LINE[it] ?: it }.distinct()

    private fun canonicalProductName(trimmed: String): String? {
        val c = compact(trimmed)
        if (c.isEmpty()) return null
        val words = c.split(' ')
        return when {
            c.contains("BIOFINITY") && words.contains("TORIC") -> "Biofinity toric"
            c.contains("BIOFINITY") && words.contains("SPHERE") -> "Biofinity sphere"
            c.contains("BIOFINITY") -> "Biofinity"
            c.contains("MYDAY") || (words.size >= 2 && c.contains("MY DAY")) -> "MyDay"
            c.contains("1 DAY ASPHERE") || c.contains("1DAY ASPHERE") || c.contains("ONE DAY ASPHERE") ->
                "1 day asphere"
            c.contains("1 DAY TORIC") || c.contains("1DAY TORIC") || c.contains("ONE DAY TORIC") ->
                "1 day toric"
            c.contains("OASYS MAX") || c.contains("OASYSMAX") -> "OASYS MAX"
            words.contains("OASYS") || c.contains("OASYS") -> "OASYS"
            words.contains("MOIST") -> "MOIST"
            words.contains("VITA") -> "VITA"
            c.contains("TRU EYE") || c.contains("TRUEYE") -> "TruEye"
            words.contains("DEFINE") -> "DEFINE"
            c.contains("DAILIES TOTAL 1") || c.contains("DAILIES TOTAL1") -> "DAILIES TOTAL 1"
            c.contains("DAILIES TOTAL") -> "DAILIES TOTAL"
            words.contains("DAILIES") -> "DAILIES"
            c.contains("TOTAL 30") || c.contains("TOTAL30") -> "TOTAL 30"
            c.contains("AIR OPTIX") || c.contains("AIROPTIX") -> "AIR OPTIX"
            c.contains("PRECISION 7") || c.contains("PRECISION7") -> "PRECISION 7"
            c.contains("PRECISION 1") || c.contains("PRECISION1") -> "PRECISION 1"
            words.contains("PROCLEAR") -> "Proclear"
            words.contains("AVARIA") -> "AVARIA"
            c.contains("BIO TRUE") || c.contains("BIOTRUE") -> "BIO TRUE"
            words.contains("SOFLENS") -> "SOFLENS"
            words.contains("PUREVISION") -> "PUREVISION"
            words.contains("CLAREN") || trimmed.contains("클라렌") -> "CLAREN"
            words.contains("ACUVUE") -> "Acuvue"
            else -> null
        }
    }

    private fun compact(raw: String): String =
        Normalizer.normalize(raw, Normalizer.Form.NFKC)
            .uppercase()
            .replace(Regex("[^A-Z0-9가-힣]+"), " ")
            .trim()
            .replace(Regex("\\s+"), " ")
}
