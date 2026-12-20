package com.kkabi.workcam

import com.kkabi.workcam.data.FilingFolderEntity
import com.kkabi.workcam.domain.FilingPolicy
import com.kkabi.workcam.domain.FolderAutoClassifier
import com.kkabi.workcam.domain.FolderPresets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 폴더 자동 분류 규칙 테스트.
 * - 키워드 파싱·정규화·검증(쉼표 구분, 공백 정리, 중복 제거)
 * - 대소문자·공백 무시 매칭(한글 조사/띄어쓰기, 영문 단어 경계)
 * - 여러 키워드 점수 → 최고 점수 폴더 1순위, 동점 시 매칭 수/긴 키워드/폴더 순서
 * - 영문 프리셋 키워드(대소문자 무시·단어/접두사/부분 매칭·구두점 변형) 분류
 * - 안경원 예시 프리셋 폴더 분류
 */
class FolderAutoClassifierTest {

    private fun folder(id: Long, name: String, keywords: String, isDefault: Boolean = false) =
        FilingFolderEntity(id = id, name = name, createdAt = id, isDefault = isDefault, keywords = keywords)

    private val frameFolder = folder(2, "안경테", "테, 안경테, 프레임, 브릿지, 메탈, 뿔테, RB, TF, GG")
    private val lensFolder = folder(3, "렌즈·봉투", "렌즈, 굴절률, 단초점, 누진, 변색, 비구면, SPH, CYL, ADD, PD")
    private val receiptFolder = folder(4, "영수증·서류", "TAX, VAT, INVOICE, RECEIPT, ORDER, TOTAL, CARD, 영수증, 거래명세서, 합계, 부가세, 사업자")
    private val defaultFolder = folder(1, "기본 폴더", "", isDefault = true)

    @Test
    fun parseKeywords_splitsByCommasSemicolonsAndNewlines_trimsAndDeduplicates() {
        assertEquals(
            listOf("테", "프레임", "브릿지", "RB", "거래 명세서"),
            FolderAutoClassifier.parseKeywords(" 테 , 프레임，브릿지、RB\nrb ; \n 거래   명세서 ; ")
        )
        assertEquals(emptyList<String>(), FolderAutoClassifier.parseKeywords("   ,, \n "))
        assertEquals("테, 프레임, rb", FolderAutoClassifier.normalizeKeywords("  테,, 프레임 , 테 , rb "))
    }

    @Test
    fun validateKeywords_checksLengthAndCount_andAllowsBlank() {
        assertNull(FolderAutoClassifier.validateKeywords(""))
        assertNull(FolderAutoClassifier.validateKeywords("테, 프레임, RB"))
        assertNotNull(FolderAutoClassifier.validateKeywords("가".repeat(FolderAutoClassifier.MAX_KEYWORDS_LENGTH + 1)))
        assertNotNull(FolderAutoClassifier.validateKeywords("가".repeat(FolderAutoClassifier.MAX_KEYWORD_LENGTH + 1)))
        val tooMany = (1..FolderAutoClassifier.MAX_KEYWORD_COUNT + 1).joinToString(", ") { "키워드$it" }
        assertNotNull(FolderAutoClassifier.validateKeywords(tooMany))
    }

    @Test
    fun classify_matchesKoreanAndEnglishIgnoringCaseAndSpaces() {
        val receiptText = """
            거래 명세서
            합계 금액  120,000
            부가세 10,909
            사업자번호 123-45-67890
        """.trimIndent()
        val receipt = FolderAutoClassifier.classify(receiptText, listOf(defaultFolder, frameFolder, lensFolder, receiptFolder))
        assertEquals("영수증·서류", receipt?.folder?.name)
        assertTrue(receipt!!.matchedKeywords.contains("거래명세서"))
        assertTrue(receipt.matchedKeywords.contains("부가세"))

        val lensText = "HOYA 1.67 비구면 단초점 렌즈\nS P H   C Y L   ADD"
        val lens = FolderAutoClassifier.classify(lensText, listOf(defaultFolder, frameFolder, lensFolder, receiptFolder))
        assertEquals("렌즈·봉투", lens?.folder?.name)
        assertTrue(lens!!.matchedKeywords.containsAll(listOf("렌즈", "비구면", "단초점", "SPH", "CYL", "ADD")))
    }

    @Test
    fun classify_matchesEnglishKeywordAtWordBoundary_butNotInsideAnotherWord() {
        val rayBan = FolderAutoClassifier.classify("RAY-BAN rb5154 49□21-145 메탈 프레임", listOf(defaultFolder, frameFolder))
        assertEquals("안경테", rayBan?.folder?.name)
        assertTrue(rayBan!!.matchedKeywords.contains("RB"))

        // BURBERRY 안의 'RB' 는 키워드 RB 와 다른 단어 안이므로 매칭되면 안 된다.
        assertNull(FolderAutoClassifier.classify("BURBERRY", listOf(folder(5, "프레임", "RB"))))
        assertNull(FolderAutoClassifier.classify("ACETATE", listOf(folder(5, "프레임", "테"))))
        // 한글 키워드는 조사가 붙어도 찾는다.
        val koreanParticle = FolderAutoClassifier.classify("렌즈를 구입했습니다", listOf(folder(5, "렌즈", "렌즈")))
        assertEquals("렌즈", koreanParticle?.folder?.name)
    }

    @Test
    fun classify_englishKeywords_supportWordPrefixAndPartialMatching() {
        val frames = listOf(folder(5, "안경테", "FRAME, TRANSITION, NULUX, RAY-BAN, TOM FORD, B&L, RB"))

        // 1) 단어 일치 + 대소문자 무시 + 구두점/공백 변형 무시
        assertEquals("안경테", FolderAutoClassifier.classify("gucci frames", frames)?.folder?.name)
        assertEquals("안경테", FolderAutoClassifier.classify("RAYBAN rb5154", frames)?.folder?.name)
        assertEquals("안경테", FolderAutoClassifier.classify("ray ban", frames)?.folder?.name)
        assertEquals("안경테", FolderAutoClassifier.classify("Tom Ford", frames)?.folder?.name)
        assertEquals("안경테", FolderAutoClassifier.classify("B&L lens", frames)?.folder?.name)
        assertEquals("안경테", FolderAutoClassifier.classify("B L 1.67", frames)?.folder?.name)

        // 2) 접두사 일치 — 4자 이상 키워드가 더 긴 영단어의 앞부분
        val prefixFrame = FolderAutoClassifier.classify("EYEGLASS FRAMES", frames)
        assertEquals("안경테", prefixFrame?.folder?.name)
        assertTrue(prefixFrame!!.matchedKeywords.contains("FRAME"))
        assertTrue(FolderAutoClassifier.classify("TRANSITIONS", frames)!!.matchedKeywords.contains("TRANSITION"))
        // 3) 부분 일치 — 5자 이상 키워드가 다른 글자에 붙어도 토큰 안에 나타나면 일치
        assertTrue(FolderAutoClassifier.classify("HOYANULUX", frames)!!.matchedKeywords.contains("NULUX"))

        // 짧은 영문 약어는 단어 경계를 지킨다 — 우연히 다른 단어 안에 든 경우는 매칭하지 않는다.
        assertNull(FolderAutoClassifier.classify("BURBERRY", listOf(folder(6, "테", "RB"))))
        assertNull(FolderAutoClassifier.classify("PRODUCT", listOf(folder(6, "테", "PR"))))
        assertNull(FolderAutoClassifier.classify("ACETATE", listOf(folder(6, "테", "CE"))))
        assertNull(FolderAutoClassifier.classify("ADDRESS", listOf(folder(6, "렌즈", "ADD"))))
    }

    @Test
    fun classify_picksHighestScoreAndBreaksTiesByMatchCount() {
        val many = folder(10, "다수", "메탈, 프레임, 브릿지, 테")
        val few = folder(11, "소수", "테")
        val winner = FolderAutoClassifier.classify("브릿지 메탈 프레임", listOf(few, many))
        assertEquals("다수", winner?.folder?.name)
        assertEquals(3, winner?.matchedKeywords?.size)
        assertTrue(winner!!.score > 0)

        // 점수 동점(5글자 1개=6 vs 2글자 2개=3+3)이면 매칭 키워드 수가 많은 쪽이 1순위.
        val oneLong = folder(20, "하나", "가나다라마")
        val twoShort = folder(21, "둘", "가나, 다라")
        val tie = FolderAutoClassifier.classify("가나다라마", listOf(oneLong, twoShort))
        assertEquals("둘", tie?.folder?.name)
        assertEquals(listOf("가나", "다라"), tie?.matchedKeywords)
    }

    @Test
    fun classify_returnsNullWhenNothingMatchesOrNoKeywords() {
        assertNull(FolderAutoClassifier.classify("", listOf(frameFolder, lensFolder)))
        assertNull(FolderAutoClassifier.classify("아무 글자도 없음", listOf(defaultFolder)))
        assertNull(FolderAutoClassifier.classify("테스트 문장", listOf(folder(1, "빈 폴더", ""))))
    }

    @Test
    fun classify_listOfTexts_usesCombinedText() {
        val combined = FolderAutoClassifier.classify(
            listOf("영수증", "부가세 10% 사업자번호"),
            listOf(defaultFolder, receiptFolder)
        )
        assertEquals("영수증·서류", combined?.folder?.name)
        assertTrue(combined!!.matchedKeywords.containsAll(listOf("영수증", "부가세", "사업자")))
    }

    @Test
    fun presets_areOpticianExamples_separateFromDefaultFolder_andClassifySampleTexts() {
        val names = FolderPresets.entries.map { it.name }
        assertEquals(names.distinct().size, names.size)
        assertFalse(names.contains(FilingPolicy.DEFAULT_FOLDER_NAME))
        assertTrue(names.containsAll(listOf("안경테", "렌즈·봉투", "영수증·서류")))
        FolderPresets.entries.forEach { preset ->
            assertTrue(preset.name.length <= FilingPolicy.MAX_NAME_LENGTH)
            assertTrue(preset.keywords.isNotEmpty())
            assertNull(FolderAutoClassifier.validateKeywords(FolderPresets.keywordsRaw(preset)))
        }

        val presetFolders = FolderPresets.entries.mapIndexed { index, preset ->
            folder(index + 2L, preset.name, FolderPresets.keywordsRaw(preset))
        } + defaultFolder

        assertEquals(
            "안경테",
            FolderAutoClassifier.classify("RB5154 메탈 프레임 브릿지", presetFolders)?.folder?.name
        )
        assertEquals(
            "렌즈·봉투",
            FolderAutoClassifier.classify("1.67 비구면 단초점 렌즈 SPH CYL ADD", presetFolders)?.folder?.name
        )
        assertEquals(
            "영수증·서류",
            FolderAutoClassifier.classify("영수증 합계 금액 부가세 사업자", presetFolders)?.folder?.name
        )

        // 영문 실무 키워드 중심 프리셋 — 브랜드·품번·규격·세금 문서가 각 폴더로 분류된다.
        assertEquals(
            "안경테",
            FolderAutoClassifier.classify("RAY-BAN RB5154 MADE IN ITALY TITANIUM FRAME", presetFolders)?.folder?.name
        )
        assertEquals(
            "안경테",
            FolderAutoClassifier.classify("Tom Ford TF5401 49□21-145", presetFolders)?.folder?.name
        )
        assertEquals(
            "렌즈·봉투",
            FolderAutoClassifier.classify("HOYA NULUX 1.67 SPH CYL AX AXIS ADD PD", presetFolders)?.folder?.name
        )
        assertEquals(
            "렌즈·봉투",
            FolderAutoClassifier.classify("ACUVUE OASYS ALCON BIOFINITY BC DIA", presetFolders)?.folder?.name
        )
        // 렌즈 프리셋은 굴절률·도수/규격·주요 브랜드·라인업을 촘촘히 잡는다.
        listOf("1.56", "1.60", "1.67", "1.74").forEach { power ->
            val lens = FolderAutoClassifier.classify("HOYA $power SPH CYL", presetFolders)
            assertEquals("굴절률 $power 렌즈는 렌즈·봉투로 추천", "렌즈·봉투", lens?.folder?.name)
            assertTrue(lens!!.matchedKeywords.contains(power))
        }
        val lensSpec = FolderAutoClassifier.classify("SPH CYL AX AXIS ADD PD EP BC DIA PRISM", presetFolders)
        assertEquals("렌즈·봉투", lensSpec?.folder?.name)
        assertTrue(lensSpec!!.matchedKeywords.containsAll(listOf("SPH", "CYL", "AX", "AXIS", "ADD", "PD", "EP", "BC", "DIA", "PRISM")))
        listOf("ZEISS", "HOYA", "ESSILOR", "NIKON", "CHEMI", "TOKAI", "SEIKO", "RODENSTOCK", "COOPER", "OASYS").forEach { brand ->
            assertEquals("브랜드 $brand 는 렌즈·봉투로 추천", "렌즈·봉투", FolderAutoClassifier.classify("$brand LENS", presetFolders)?.folder?.name)
        }
        assertEquals(
            "영수증·서류",
            FolderAutoClassifier.classify("TAX INVOICE TOTAL VAT RECEIPT CARD", presetFolders)?.folder?.name
        )
        // 브랜드명 안의 짧은 약어는 오매칭되지 않는다.
        assertNull(FolderAutoClassifier.classify("BURBERRY", presetFolders))
    }
}
