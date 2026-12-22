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
 * 2. OCR 텍스트의 브랜드/제품 라인(ACUVUE, OASYS, MYDAY, BIOFINITY, TOTAL 30 등).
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
 * 접두사(예: `0019009`/`0019507`)만으로 회사를 확정하지 않으며, 새 GTIN 은 전체 14자리와
 * 체크디짓을 확인해 추가한다.
 *
 * 2026-12-22 실물 견본 사진에서 직접 확인한 항목을 추가했다.
 * - CooperVision Biofinity 7종 (`00195071443709`·`00195071436930`·`00195071436466`·
 *   `00195071457256`·`00195071469532`·`00195071462977` = Biofinity toric,
 *   `00195071352964` = Biofinity sphere)
 * - Acuvue OASYS 2종 (`00733905562730`·`00733905562723` = OASYS) 과 Acuvue 3종
 *   (`00733905819810`·`00888290550951`·`00888290550937` — 제품라인은 브랜드 `Acuvue` 로만 기록).
 *   `0088829…` 는 `(8014)733905…` 가 찍혀도 접두사가 `0073390` 이 아니므로 접두사 추정 금지 원칙을 지킨다.
 */
object GtinCatalog {
    val entries: List<GtinCatalogEntry> = listOf(
        GtinCatalogEntry("00190090435414", ContactLensCompany.COOPER_VISION, "MyDay"),
        GtinCatalogEntry("00195071443709", ContactLensCompany.COOPER_VISION, "Biofinity toric"),
        GtinCatalogEntry("00195071436930", ContactLensCompany.COOPER_VISION, "Biofinity toric"),
        GtinCatalogEntry("00195071436466", ContactLensCompany.COOPER_VISION, "Biofinity toric"),
        GtinCatalogEntry("00195071457256", ContactLensCompany.COOPER_VISION, "Biofinity toric"),
        GtinCatalogEntry("00195071469532", ContactLensCompany.COOPER_VISION, "Biofinity toric"),
        GtinCatalogEntry("00195071462977", ContactLensCompany.COOPER_VISION, "Biofinity toric"),
        GtinCatalogEntry("00195071352964", ContactLensCompany.COOPER_VISION, "Biofinity sphere"),
        GtinCatalogEntry("00733905677649", ContactLensCompany.ACUVUE, "Acuvue"),
        GtinCatalogEntry("00733905562730", ContactLensCompany.ACUVUE, "OASYS"),
        GtinCatalogEntry("00733905562723", ContactLensCompany.ACUVUE, "OASYS"),
        GtinCatalogEntry("00733905819810", ContactLensCompany.ACUVUE, "Acuvue"),
        GtinCatalogEntry("00888290550951", ContactLensCompany.ACUVUE, "Acuvue"),
        GtinCatalogEntry("00888290550937", ContactLensCompany.ACUVUE, "Acuvue")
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
        /** 제품라인 표시 이름. null 이면 pattern 을 쓰고, [productLine] 이 false 면 제품라인을 남기지 않는다. */
        val displayName: String? = null,
        /** 회사만 알려 주고 제품라인은 없는 키워드(예: ALCON, WATER CLUB 스티커, COOPERVISION)면 false. */
        val productLine: Boolean = true
    )

    /**
     * 브랜드/제품 라인 키워드. 영문은 공백·하이픈·기호를 무시하고 단어 경계로 매칭하므로
     * `AIR OPTIX` = `AIROPTIX`, `MY DAY` = `MYDAY`, `BIO TRUE` = `BIOTRUE`, `OASYS MAX` = `OASYSMAX` 가 모두 잡힌다.
     *
     * 순서가 중요하다 — 더 구체적인 제품라인(`OASYS MAX`, `BIOFINITY TORIC`, `DAILIES TOTAL 1`)을
     * 일반 브랜드(`OASYS`, `BIOFINITY`, `DAILIES`)보다 **앞**에 둔다.
     */
    private val brandKeywords: List<BrandKeyword> = listOf(
        // ---- Alcon ----
        BrandKeyword(ContactLensCompany.ALCON, "DAILIES TOTAL 1", "DAILIES TOTAL 1"),
        BrandKeyword(ContactLensCompany.ALCON, "DAILIES TOTAL", "DAILIES TOTAL"),
        BrandKeyword(ContactLensCompany.ALCON, "DAILIES", "DAILIES"),
        BrandKeyword(ContactLensCompany.ALCON, "AIR OPTIX", "AIR OPTIX"),
        BrandKeyword(ContactLensCompany.ALCON, "TOTAL 30", "TOTAL 30"),
        BrandKeyword(ContactLensCompany.ALCON, "TOTAL30", "TOTAL 30"),
        BrandKeyword(ContactLensCompany.ALCON, "PRECISION 7", "PRECISION 7"),
        BrandKeyword(ContactLensCompany.ALCON, "PRECISION7", "PRECISION 7"),
        BrandKeyword(ContactLensCompany.ALCON, "PRECISION 1", "PRECISION 1"),
        BrandKeyword(ContactLensCompany.ALCON, "PRECISION1", "PRECISION 1"),
        // WATER CLUB By Alcon 홀로그램 스티커 — 회사만 Alcon 으로 추천하고 제품라인은 남기지 않는다.
        BrandKeyword(ContactLensCompany.ALCON, "WATER CLUB", productLine = false),
        BrandKeyword(ContactLensCompany.ALCON, "ALCON", productLine = false),
        BrandKeyword(ContactLensCompany.ALCON, "OPTI-FREE", productLine = false),
        BrandKeyword(ContactLensCompany.ALCON, "OPTIFREE", productLine = false),

        // ---- Acuvue (J&J) ----
        BrandKeyword(ContactLensCompany.ACUVUE, "OASYS MAX", "OASYS MAX"),
        BrandKeyword(ContactLensCompany.ACUVUE, "OASYS", "OASYS"),
        BrandKeyword(ContactLensCompany.ACUVUE, "MOIST", "MOIST"),
        BrandKeyword(ContactLensCompany.ACUVUE, "VITA", "VITA"),
        BrandKeyword(ContactLensCompany.ACUVUE, "TRU EYE", "TruEye"),
        BrandKeyword(ContactLensCompany.ACUVUE, "DEFINE", "DEFINE"),
        BrandKeyword(ContactLensCompany.ACUVUE, "ACUVUE", "Acuvue"),
        BrandKeyword(ContactLensCompany.ACUVUE, "JOHNSON & JOHNSON", productLine = false),

        // ---- CooperVision ----
        BrandKeyword(ContactLensCompany.COOPER_VISION, "BIOFINITY TORIC", "Biofinity toric"),
        BrandKeyword(ContactLensCompany.COOPER_VISION, "BIOFINITY SPHERE", "Biofinity sphere"),
        BrandKeyword(ContactLensCompany.COOPER_VISION, "BIOFINITY", "Biofinity"),
        BrandKeyword(ContactLensCompany.COOPER_VISION, "MYDAY", "MyDay"),
        BrandKeyword(ContactLensCompany.COOPER_VISION, "MY DAY", "MyDay"),
        BrandKeyword(ContactLensCompany.COOPER_VISION, "1 DAY ASPHERE", "1 day asphere"),
        BrandKeyword(ContactLensCompany.COOPER_VISION, "1 DAY TORIC", "1 day toric"),
        BrandKeyword(ContactLensCompany.COOPER_VISION, "PROCLEAR", "Proclear"),
        BrandKeyword(ContactLensCompany.COOPER_VISION, "AVARIA", "AVARIA"),
        BrandKeyword(ContactLensCompany.COOPER_VISION, "COOPERVISION", productLine = false),
        BrandKeyword(ContactLensCompany.COOPER_VISION, "COOPER VISION", productLine = false),

        // ---- Bausch + Lomb ----
        BrandKeyword(ContactLensCompany.BAUSCH_LOMB, "BAUSCH", productLine = false),
        BrandKeyword(ContactLensCompany.BAUSCH_LOMB, "BAUSCH + LOMB", productLine = false),
        BrandKeyword(ContactLensCompany.BAUSCH_LOMB, "BAUSCH & LOMB", productLine = false),
        BrandKeyword(ContactLensCompany.BAUSCH_LOMB, "BIO TRUE", "BIO TRUE"),
        BrandKeyword(ContactLensCompany.BAUSCH_LOMB, "BIOTRUE", "BIO TRUE"),
        BrandKeyword(ContactLensCompany.BAUSCH_LOMB, "SOFLENS", "SOFLENS"),
        BrandKeyword(ContactLensCompany.BAUSCH_LOMB, "PUREVISION", "PUREVISION"),

        // ---- 인터로조 ----
        BrandKeyword(ContactLensCompany.INTEROJO, "CLAREN", "CLAREN"),
        BrandKeyword(ContactLensCompany.INTEROJO, "INTEROJO", productLine = false),
        BrandKeyword(ContactLensCompany.INTEROJO, "인터로조", productLine = false),
        BrandKeyword(ContactLensCompany.INTEROJO, "클라렌", "CLAREN")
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
                    productName = if (match.productLine) match.displayName ?: match.pattern else null,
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
        var nfkc = Normalizer.normalize(text, Normalizer.Form.NFKC).uppercase()
        // 박스에 흔히 찍히는 포장 수량 괄호 `(6)`·`(30)` 은 제품라인 단어 사이를 가로지르므로 먼저 걷어 낸다.
        // 예: `Biofinity® (6) toric` → `BIOFINITY TORIC`
        nfkc = nfkc.replace(Regex("\\(\\s*\\d{1,3}\\s*\\)"), " ")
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
