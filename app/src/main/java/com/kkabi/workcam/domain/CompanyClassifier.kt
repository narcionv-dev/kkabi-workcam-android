package com.kkabi.workcam.domain

import java.text.Normalizer

/**
 * 콘택트렌즈 제조 회사 구분 — 순수 Kotlin(Android 의존 없음).
 *
 * 지원 회사(저장 값):
 * `Alcon`, `Acuvue(J&J)`, `CooperVision`, `Bausch+Lomb`, `인터로조(클라렌)`, `기타`, `미확인`
 *
 * 판정 우선순위(반드시 이 순서):
 * 1. 내장 GTIN 사전의 **전체 GTIN 정확 일치** — 접두사만으로 회사를 확정하지 않는다.
 * 2. OCR 텍스트의 브랜드/제품 라인(ACUVUE, OASYS, MYDAY, BIOFINITY, AIR OPTIX 등).
 * 3. 둘 다 판단할 수 없으면 `미확인` — 박스 색상·디자인·외형으로 추측하지 않는다.
 *
 * 사용자가 저장 과정에서 직접 고른 회사는 [CompanyClassifier.REASON_MANUAL] 로 기록해
 * 자동 추천과 구분한다. UI 에서는 자동 판정에 `"추천"` 을 붙인다.
 */
enum class ContactLensCompany(
    /** DB `photos.company` 에 저장하는 값. */
    val storageValue: String,
    /** 필터 칩 등에 짧게 보여 줄 이름. */
    val filterLabel: String
) {
    ALCON("Alcon", "Alcon"),
    ACUVUE("Acuvue(J&J)", "Acuvue"),
    COOPER_VISION("CooperVision", "CooperVision"),
    BAUSCH_LOMB("Bausch+Lomb", "Bausch+Lomb"),
    INTEROJO("인터로조(클라렌)", "인터로조"),
    ETC("기타", "기타"),
    UNKNOWN("미확인", "미확인");

    companion object {
        fun fromStorage(value: String?): ContactLensCompany? {
            val v = value?.trim().orEmpty()
            if (v.isEmpty()) return null
            return entries.firstOrNull {
                it.storageValue.equals(v, ignoreCase = true) ||
                    it.filterLabel.equals(v, ignoreCase = true) ||
                    it.name.equals(v, ignoreCase = true)
            }
        }
    }
}

/** 내장 GTIN 전체 단위 사전 항목. GTIN 전체가 정확히 일치할 때만 쓴다. */
data class GtinCatalogEntry(
    val gtin: String,
    val company: ContactLensCompany,
    val productName: String? = null
)

/**
 * 실제 사진에서 확인한 GTIN 전체 단위 사전.
 * 접두사(예: `0019009`)만으로 회사를 확정하지 않으며, 새 GTIN 은 전체 14자리를 확인해 추가한다.
 */
object GtinCatalog {
    val entries: List<GtinCatalogEntry> = listOf(
        GtinCatalogEntry("00190090435414", ContactLensCompany.COOPER_VISION, "MyDay"),
        GtinCatalogEntry("00733905677649", ContactLensCompany.ACUVUE, "Acuvue")
    )

    private val byGtin: Map<String, GtinCatalogEntry> = entries.associateBy { it.gtin }

    fun lookup(gtin: String?): GtinCatalogEntry? {
        val raw = gtin?.trim().orEmpty()
        if (raw.isEmpty()) return null
        val key = raw.filter { it in '0'..'9' }.takeIf { it.length == 14 } ?: return null
        return byGtin[key]
    }
}

/** 회사 판정 결과. [reason] 이 [CompanyClassifier.REASON_MANUAL] 이 아니면 자동 추천이다. */
data class CompanyClassification(
    val company: ContactLensCompany,
    val reason: String,
    val productName: String? = null,
    val matchedKeyword: String? = null
) {
    /** UI 에 `"추천"` 배지를 붙일 자동 판정인가. 미확인·직접 선택은 추천이 아니다. */
    val isRecommended: Boolean
        get() = company != ContactLensCompany.UNKNOWN && reason != CompanyClassifier.REASON_MANUAL
}

object CompanyClassifier {

    const val REASON_MANUAL = "manual"
    const val REASON_NONE = "none"
    private const val REASON_GTIN_PREFIX = "gtin:"
    private const val REASON_BRAND_PREFIX = "brand:"

    private data class BrandKeyword(
        val company: ContactLensCompany,
        val pattern: String,
        val displayName: String? = null
    )

    /**
     * 브랜드/제품 라인 키워드. 영문은 공백·하이픈·기호를 무시하고 단어 경계로 매칭하므로
     * `AIR OPTIX` = `AIROPTIX`, `MY DAY` = `MYDAY`, `BIO TRUE` = `BIOTRUE` 가 모두 잡힌다.
     */
    private val brandKeywords: List<BrandKeyword> = listOf(
        BrandKeyword(ContactLensCompany.ALCON, "AIR OPTIX"),
        BrandKeyword(ContactLensCompany.ALCON, "TOTAL30"),
        BrandKeyword(ContactLensCompany.ALCON, "TOTAL 30"),
        BrandKeyword(ContactLensCompany.ALCON, "PRECISION7"),
        BrandKeyword(ContactLensCompany.ALCON, "PRECISION 7"),
        BrandKeyword(ContactLensCompany.ALCON, "PRECISION1"),
        BrandKeyword(ContactLensCompany.ALCON, "PRECISION 1"),
        BrandKeyword(ContactLensCompany.ALCON, "DAILIES TOTAL"),
        BrandKeyword(ContactLensCompany.ALCON, "DAILIES"),
        BrandKeyword(ContactLensCompany.ALCON, "ALCON"),
        BrandKeyword(ContactLensCompany.ALCON, "OPTI-FREE"),
        BrandKeyword(ContactLensCompany.ALCON, "OPTIFREE"),
        BrandKeyword(ContactLensCompany.ACUVUE, "ACUVUE"),
        BrandKeyword(ContactLensCompany.ACUVUE, "OASYS"),
        BrandKeyword(ContactLensCompany.ACUVUE, "MOIST"),
        BrandKeyword(ContactLensCompany.ACUVUE, "VITA"),
        BrandKeyword(ContactLensCompany.ACUVUE, "JOHNSON & JOHNSON"),
        BrandKeyword(ContactLensCompany.COOPER_VISION, "MYDAY", "MyDay"),
        BrandKeyword(ContactLensCompany.COOPER_VISION, "MY DAY", "MyDay"),
        BrandKeyword(ContactLensCompany.COOPER_VISION, "BIOFINITY"),
        BrandKeyword(ContactLensCompany.COOPER_VISION, "PROCLEAR"),
        BrandKeyword(ContactLensCompany.COOPER_VISION, "COOPERVISION"),
        BrandKeyword(ContactLensCompany.COOPER_VISION, "COOPER VISION"),
        BrandKeyword(ContactLensCompany.COOPER_VISION, "AVARIA"),
        BrandKeyword(ContactLensCompany.BAUSCH_LOMB, "BAUSCH"),
        BrandKeyword(ContactLensCompany.BAUSCH_LOMB, "BAUSCH + LOMB"),
        BrandKeyword(ContactLensCompany.BAUSCH_LOMB, "BAUSCH & LOMB"),
        BrandKeyword(ContactLensCompany.BAUSCH_LOMB, "BIO TRUE"),
        BrandKeyword(ContactLensCompany.BAUSCH_LOMB, "BIOTRUE"),
        BrandKeyword(ContactLensCompany.BAUSCH_LOMB, "SOFLENS"),
        BrandKeyword(ContactLensCompany.BAUSCH_LOMB, "PUREVISION"),
        BrandKeyword(ContactLensCompany.INTEROJO, "CLAREN"),
        BrandKeyword(ContactLensCompany.INTEROJO, "INTEROJO"),
        BrandKeyword(ContactLensCompany.INTEROJO, "인터로조"),
        BrandKeyword(ContactLensCompany.INTEROJO, "클라렌")
    )

    /**
     * 회사 판정.
     * @param gtin 바코드·OCR 에서 읽은 GTIN(12~14자리 또는 null)
     * @param ocrText 사진 OCR 원문(브랜드/제품 라인 판단용)
     */
    fun classify(gtin: String?, ocrText: String): CompanyClassification {
        // ① GTIN 전체 정확 일치
        val normalizedGtin = gtin?.let { GtinParser.normalize(it) ?: it.trim().takeIf { v -> v.isNotEmpty() } }
        if (normalizedGtin != null) {
            val entry = GtinCatalog.lookup(normalizedGtin)
            if (entry != null) {
                return CompanyClassification(
                    company = entry.company,
                    reason = "$REASON_GTIN_PREFIX${entry.gtin}",
                    productName = entry.productName
                )
            }
        }

        // ② OCR 브랜드/제품 라인
        if (ocrText.isNotBlank()) {
            val normalizedText = normalizeOcr(ocrText)
            val match = brandKeywords.firstOrNull { keyword ->
                if (isKorean(keyword.pattern)) {
                    normalizedText.contains(keyword.pattern)
                } else {
                    latinKeywordRegex(keyword.pattern).containsMatchIn(normalizedText)
                }
            }
            if (match != null) {
                return CompanyClassification(
                    company = match.company,
                    reason = "$REASON_BRAND_PREFIX${match.pattern}",
                    productName = match.displayName ?: match.pattern,
                    matchedKeyword = match.pattern
                )
            }
        }

        // ③ 판단 불가 → 미확인 (임의 추측 금지)
        return CompanyClassification(
            company = ContactLensCompany.UNKNOWN,
            reason = REASON_NONE
        )
    }

    /** 저장 값이 지원 회사 중 하나인지 확인한다. */
    fun parseCompany(value: String?): ContactLensCompany? = ContactLensCompany.fromStorage(value)

    private fun isKorean(text: String): Boolean = text.any { it in '가'..'힣' }

    private fun normalizeOcr(text: String): String {
        val nfkc = Normalizer.normalize(text, Normalizer.Form.NFKC).uppercase()
        // 영문/숫자는 그대로 두고 구두점·기호는 공백으로 바꿔 단어 경계만 남긴다.
        val sb = StringBuilder(nfkc.length)
        nfkc.forEach { ch ->
            when {
                ch in 'A'..'Z' || ch in '0'..'9' || ch in '가'..'힣' -> sb.append(ch)
                else -> sb.append(' ')
            }
        }
        return sb.toString().replace(Regex("\\s+"), " ").trim()
    }

    private fun latinKeywordRegex(pattern: String): Regex {
        // 키워드 글자 사이의 공백·기호 차이를 허용: "AIR OPTIX" → AIR[\s]*OPTIX
        val parts = pattern.uppercase()
            .split(Regex("[\\s+&-]+"))
            .filter { it.isNotEmpty() }
        val joined = parts.joinToString("[\\s+&-]*") { Regex.escape(it) }
        return Regex("(?<![A-Z0-9])$joined(?![A-Z0-9])")
    }
}
