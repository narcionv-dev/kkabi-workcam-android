package com.kkabi.workcam.domain

/** 사진 한 장에서 읽어 낸 콘택트렌즈 라벨 정보(LOT·GTIN·EXP·회사 추천). */
data class RecognizedLabel(
    val lot: String? = null,
    val productExpiry: String? = null,
    val gtin: String? = null,
    val company: String? = null,
    val companyReason: String? = null,
    val productName: String? = null,
    val lotSource: String? = null,
    val lotCandidates: List<String> = emptyList()
) {
    val isEmpty: Boolean
        get() = lot == null && gtin == null && productExpiry == null &&
            (company == null || company == ContactLensCompany.UNKNOWN.storageValue)
}

/**
 * OCR 원문과 바코드 원문을 합쳐 LOT·GTIN·EXP·제조 회사 추천을 만든다.
 *
 * - 바코드에서 LOT 를 읽을 수 있으면 **바코드 LOT 가 OCR LOT 보다 우선**한다.
 *   (예: OCR `25505501700012092B` vs Barcode `255055017000120929` → 바코드 값 저장)
 * - 바코드에 LOT 가 없으면 OCR LOT 후보를 쓰고 `lotSource = "ocr"` 로 남긴다.
 * - GTIN 도 바코드 → OCR 순으로 우선한다.
 * - 회사는 [CompanyClassifier] 규칙(GTIN 전체 정확 일치 → OCR 브랜드 → 미확인)을 따른다.
 */
object LabelRecognizer {

    const val SOURCE_BARCODE = "barcode"
    const val SOURCE_OCR = "ocr"
    const val SOURCE_MANUAL = "manual"

    fun recognize(ocrText: String, barcodeRaw: String? = null): RecognizedLabel {
        val gs1 = Gs1Parser.parse(barcodeRaw)
        val barcodeGtin = gs1.gtin ?: GtinParser.normalize(barcodeRaw)
        val barcodeLot = gs1.lot?.let { LotParser.sanitizeInput(it) }?.takeIf { it.isNotEmpty() }

        val ocrGtins = GtinParser.extract(ocrText)
        val gtin = barcodeGtin ?: ocrGtins.firstOrNull()
        val ocrLotCandidates = LotParser.extractCandidates(ocrText)
        // OCR 원문에 GTIN 만 있고 (10)/LOT 라벨이 없으면 같은 숫자를 LOT 로 중복 저장하지 않는다.
        val ocrLot = ocrLotCandidates.firstOrNull { candidate ->
            candidate != gtin && candidate != barcodeGtin
        }
        val expiry = gs1.expiry ?: Gs1Parser.extractExpiryFromText(ocrText)

        val lot: String?
        val lotSource: String?
        if (barcodeLot != null) {
            lot = barcodeLot
            lotSource = SOURCE_BARCODE
        } else if (ocrLot != null) {
            lot = ocrLot
            lotSource = SOURCE_OCR
        } else {
            lot = null
            lotSource = null
        }

        val classification = CompanyClassifier.classify(gtin, ocrText)
        return RecognizedLabel(
            lot = lot,
            productExpiry = expiry,
            gtin = gtin,
            company = classification.company.storageValue,
            companyReason = classification.reason,
            productName = classification.productName,
            lotSource = lotSource,
            lotCandidates = ocrLotCandidates
        )
    }

    /** 바코드 원문만으로 인식(바코드 스캐너 단독 경로). */
    fun fromBarcode(barcodeRaw: String?): RecognizedLabel = recognize("", barcodeRaw)

    /**
     * OCR 원문에서 제품 코드(productCode) 후보를 뽑되, LOT 후보로 인식되는 토큰은 제외한다.
     * 예: `LOT(10): L007MGZ2HM` 의 `L007MGZ2HM` 은 제품 코드가 아니라 LOT 이므로 제품 코드 제안에 넣지 않는다.
     */
    fun productCodeCandidates(rawText: String, limit: Int = ProductCodeParser.MAX_CANDIDATES): List<String> {
        if (rawText.isBlank() || limit <= 0) return emptyList()
        val lots = LotParser.extractCandidates(rawText, 10)
        val codes = ProductCodeParser.extractCandidates(rawText, limit + lots.size)
        return codes.filterNot { code ->
            lots.any { lot ->
                lot == code || lot.startsWith(code) || code.startsWith(lot)
            }
        }.take(limit)
    }
}
