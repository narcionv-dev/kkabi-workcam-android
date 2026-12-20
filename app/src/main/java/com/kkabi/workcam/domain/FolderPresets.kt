package com.kkabi.workcam.domain

/**
 * 안경원 실무 예시 자동 분류 폴더 프리셋.
 *
 * 앱 첫 설치(새 DB)와 v2→v3 마이그레이션 때 기본 폴더(`기본 폴더`)와 충돌하지 않게 한 번만 시드한다.
 * 사용자 폴더와 같은 이름이 이미 있으면 건너뛰고, 시드된 폴더도 일반 사용자 폴더(`isDefault=false`)라
 * 이름·키워드를 자유롭게 수정하거나 삭제할 수 있다.
 *
 * 실무에서 가장 많이 찍는 렌즈(안경렌즈 봉투·콘택트 박스)를 맨 앞에 두고,
 * 영문 브랜드·품명·규격 표기와 굴절률을 가장 촘촘하게 담는다. 안경테 각인·거래명세서 영문 키워드도
 * 함께 넣고, 한국어 키워드로 한국어 인쇄물도 잡도록 한다.
 */
data class FolderPreset(
    val name: String,
    val keywords: List<String>
)

object FolderPresets {

    val entries: List<FolderPreset> = listOf(
        FolderPreset(
            name = "렌즈·봉투",
            keywords = listOf(
                // 굴절률
                "1.56", "1.60", "1.67", "1.74",
                // 도수·규격
                "SPH", "CYL", "AX", "AXIS", "ADD", "PD", "EP", "BC", "DIA", "PRISM",
                // 주요 브랜드·라인업(안경렌즈 + 콘택트)
                "ZEISS", "HOYA", "ESSILOR", "NIKON", "CHEMI", "TOKAI", "SEIKO", "RODENSTOCK",
                "NULUX", "VARILUX", "CLEARVIEW", "TRANSITIONS", "SENSITY",
                "ACUVUE", "ALCON", "COOPER", "BIOFINITY", "OASYS", "B&L",
                // 한국어
                "렌즈", "누진", "변색", "단초점", "굴절률", "콘택트", "난시"
            )
        ),
        FolderPreset(
            name = "안경테",
            keywords = listOf(
                "RB", "TF", "GG", "PR", "OO", "OAKLEY", "RAY-BAN", "TOM FORD", "GUCCI",
                "LINDBERG", "SILHOUETTE", "TITANIUM", "FRAME", "MADE IN", "CE",
                "테", "프레임", "메탈", "뿔테"
            )
        ),
        FolderPreset(
            name = "영수증·서류",
            keywords = listOf(
                "TAX", "VAT", "INVOICE", "RECEIPT", "ORDER", "TOTAL", "CARD",
                "영수증", "거래명세서", "합계", "부가세", "사업자"
            )
        )
    )

    /** 저장 형태(쉼표 구분)로 정리된 프리셋 키워드. */
    fun keywordsRaw(preset: FolderPreset): String =
        FolderAutoClassifier.normalizeKeywords(preset.keywords.joinToString(", "))
}
