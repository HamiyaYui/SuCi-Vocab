package com.suci.vocab

import com.suci.vocab.data.db.WordEntity
import com.suci.vocab.domain.photoscan.ExtractedWordCandidate
import com.suci.vocab.domain.photoscan.OnlineDictionaryEnricher
import com.suci.vocab.domain.photoscan.PhotoScanParser
import com.suci.vocab.domain.photoscan.ScanSourceCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoScanParserTest {
    @Test
    fun parseAiVisionJsonHandlesCodeFenceAndSeparatesThreeCategories() {
        val raw = """
            ```json
            [
              {"word": "invest", "phonetic": "/ɪnˈvest/", "partOfSpeech": "v.", "meaning": "投资", "sourceTag": "红笔手写"},
              {"word": "Invest", "meaning": "重复项"},
              {"word": "despite", "pos": "prep.", "meaning": "尽管", "sourceTag": "红笔画圈"},
              {"word": "tension", "pos": "n.", "meaning": "紧张", "sourceTag": "红笔下划线"}
            ]
            ```
        """.trimIndent()

        val parsed = PhotoScanParser.parseAiVisionJson(raw)
        assertEquals(3, parsed.size)
        assertEquals(ScanSourceCategory.HANDWRITTEN, parsed[0].sourceCategory)
        assertEquals(ScanSourceCategory.CIRCLED, parsed[1].sourceCategory)
        assertEquals(ScanSourceCategory.UNDERLINED, parsed[2].sourceCategory)
    }

    @Test
    fun normalizeSourceCategoryClassifiesDistinctly() {
        assertEquals(ScanSourceCategory.HANDWRITTEN, PhotoScanParser.normalizeSourceCategory("红笔手写"))
        assertEquals(ScanSourceCategory.CIRCLED, PhotoScanParser.normalizeSourceCategory("红笔画圈"))
        assertEquals(ScanSourceCategory.CIRCLED, PhotoScanParser.normalizeSourceCategory("红笔圈画"))
        assertEquals(ScanSourceCategory.UNDERLINED, PhotoScanParser.normalizeSourceCategory("红笔下划线"))
        assertEquals(ScanSourceCategory.OTHER, PhotoScanParser.normalizeSourceCategory("离线 OCR"))
    }

    @Test
    fun splitPosAndMeaningAndOnlineDictParsingWork() {
        val (pos, meaning) = PhotoScanParser.splitPosAndMeaning("adj. 令人尴尬的；难处理的；局促不安的；笨拙的")
        assertEquals("adj.", pos)
        assertEquals("令人尴尬的；难处理的；局促不安的", meaning)

        val jsonApi = """{"ec":{"word":[{"usphone":"ˈʃɔːrtɪdʒ","trs":[{"tr":[{"l":{"i":["n. 短缺，不足"]}}]}]}]},"blng_sents_part":{"sentence-pair":[{"sentence":"A <b>shortage</b> of staff.","sentence-translation":"人员短缺。"}]}}"""
        val entry = OnlineDictionaryEnricher.parseYoudaoJsonApi(jsonApi)!!
        assertEquals("/ˈʃɔːrtɪdʒ/", entry.phonetic)
        assertEquals("n.", entry.partOfSpeech)
        assertEquals("短缺，不足", entry.meaning)
        assertEquals("A shortage of staff.", entry.exampleEn)

        val suggest = """{"data":{"entries":[{"explain":"n. 策略"}]}}"""
        val sug = OnlineDictionaryEnricher.parseYoudaoSuggestJson(suggest)!!
        assertEquals("n.", sug.partOfSpeech)
        assertEquals("策略", sug.meaning)
    }

    @Test
    fun isRedInkRgbDistinguishesRedPenFromPaperAndBlackPrint() {
        assertTrue(PhotoScanParser.isRedInkRgb(200, 42, 48))
        assertTrue(PhotoScanParser.isRedInkRgb(178, 35, 60))
        assertFalse(PhotoScanParser.isRedInkRgb(24, 24, 24))
        assertFalse(PhotoScanParser.isRedInkRgb(245, 244, 238))
        assertFalse(PhotoScanParser.isRedInkRgb(55, 110, 185))
    }

    @Test
    fun enrichWithLocalDictionaryLinksExistingCardIdAndBookName() {
        val dict = listOf(
            WordEntity(id = 11L, wordbookId = 2L, word = "challenge", phonetic = "/ˈtʃælɪndʒ/", partOfSpeech = "n.", meaning = "挑战"),
            WordEntity(id = 12L, wordbookId = 3L, word = "adjust", phonetic = "/əˈdʒʌst/", partOfSpeech = "v.", meaning = "调整")
        )
        val input = listOf(
            ExtractedWordCandidate(word = "challenges", sourceCategory = ScanSourceCategory.CIRCLED),
            ExtractedWordCandidate(word = "adjusted", sourceCategory = ScanSourceCategory.UNDERLINED)
        )

        val enriched = PhotoScanParser.enrichWithLocalDictionary(input, dict, mapOf(2L to "四级核心词", 3L to "高中核心词"))
        assertEquals(11L, enriched[0].matchedWordId)
        assertEquals("四级核心词", enriched[0].matchedWordbookName)
        assertEquals("挑战", enriched[0].meaning)
        assertEquals(12L, enriched[1].matchedWordId)
        assertEquals("高中核心词", enriched[1].matchedWordbookName)
        assertEquals("调整", enriched[1].meaning)
    }
}
