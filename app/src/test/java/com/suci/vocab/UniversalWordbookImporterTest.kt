package com.suci.vocab

import com.suci.vocab.domain.importer.AnkiApkgParser
import com.suci.vocab.domain.importer.ColumnMapping
import com.suci.vocab.domain.importer.ImportFormat
import com.suci.vocab.domain.importer.UniversalWordbookImporter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.charset.Charset
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class UniversalWordbookImporterTest {

    @Test
    fun parsesCsvWithQuotedCommasAndHeader() {
        val csv = """
            单词,音标,释义,例句
            abandon,/əˈbændən/,"放弃, 抛弃",Never abandon hope.
            acquire,/əˈkwaɪər/,"获得, 习得",Acquire good habits.
        """.trimIndent()

        val result = UniversalWordbookImporter.parseBytes("vocab.csv", csv.toByteArray(Charsets.UTF_8))
        assertEquals(ImportFormat.CSV, result.format)
        assertEquals(2, result.candidates.size)
        assertEquals("abandon", result.candidates[0].word)
        assertEquals("/əˈbændən/", result.candidates[0].phonetic)
        assertEquals("放弃, 抛弃", result.candidates[0].meaning)
        assertEquals("Never abandon hope.", result.candidates[0].exampleEn)
    }

    @Test
    fun detectsGb18030EncodedChineseCsv() {
        val csv = "word,meaning\nresilient,有韧性的\nserene,宁静的\n"
        val gbkBytes = csv.toByteArray(Charset.forName("GB18030"))

        val result = UniversalWordbookImporter.parseBytes("gbk_words.csv", gbkBytes)
        assertEquals("GB18030", result.detectedCharset)
        assertEquals(2, result.candidates.size)
        assertEquals("有韧性的", result.candidates[0].meaning)
        assertEquals("宁静的", result.candidates[1].meaning)
    }

    @Test
    fun parsesTsvAndSupportsColumnRemapping() {
        val tsv = "放弃\tabandon\t/əˈbændən/\n宁静\tserene\t/səˈriːn/"
        val result = UniversalWordbookImporter.parseBytes("deck.tsv", tsv.toByteArray(Charsets.UTF_8))
        assertEquals(ImportFormat.TSV, result.format)
        assertNotNull(result.tabularPreview)

        val remapped = UniversalWordbookImporter.remapTabular(
            result.tabularPreview!!,
            ColumnMapping(wordCol = 1, meaningCol = 0, phoneticCol = 2, hasHeaderRow = false)
        )
        assertEquals(2, remapped.size)
        assertEquals("abandon", remapped[0].word)
        assertEquals("放弃", remapped[0].meaning)
        assertEquals("/əˈbændən/", remapped[0].phonetic)
    }

    @Test
    fun parsesTxtHeuristicsWithMixedFormats() {
        val txt = """
            # comment line
            1. abandon /əˈbændən/ v. 放弃；遗弃
            2) acquire - 获得；习得
            3、serene：宁静的
            resilient	/rɪˈzɪliənt/	adj. 有韧性的
            eloquent n. 雄辩的
            ubiquitous
        """.trimIndent()

        val result = UniversalWordbookImporter.parsePastedText(txt)
        assertEquals(ImportFormat.TXT, result.format)
        assertEquals(6, result.candidates.size)
        assertEquals("abandon", result.candidates[0].word)
        assertEquals("/əˈbændən/", result.candidates[0].phonetic)
        assertEquals("v.", result.candidates[0].partOfSpeech)
        assertEquals("放弃；遗弃", result.candidates[0].meaning)
        assertEquals("acquire", result.candidates[1].word)
        assertEquals("获得；习得", result.candidates[1].meaning)
        assertEquals("serene", result.candidates[2].word)
        assertEquals("宁静的", result.candidates[2].meaning)
        assertEquals("resilient", result.candidates[3].word)
        assertEquals("ubiquitous", result.candidates[5].word)
    }

    @Test
    fun parsesJsonArrayWrapperKeyValueAndKajwebNdjson() {
        val arrayJson = """[{"word":"lucid","phonetic":"/ˈluːsɪd/","meaning":"清晰明了的"}]"""
        val r1 = UniversalWordbookImporter.parseBytes("a.json", arrayJson.toByteArray(Charsets.UTF_8))
        assertEquals(ImportFormat.JSON, r1.format)
        assertEquals(1, r1.candidates.size)
        assertEquals("lucid", r1.candidates[0].word)

        val wrapperJson = """{"name":"自定义四级","words":[{"term":"mitigate","trans":"减轻"}]}"""
        val r2 = UniversalWordbookImporter.parseBytes("w.json", wrapperJson.toByteArray(Charsets.UTF_8))
        assertEquals("自定义四级", r2.suggestedBookName)
        assertEquals("mitigate", r2.candidates[0].word)
        assertEquals("减轻", r2.candidates[0].meaning)

        val mapJson = """{"pragmatic":"务实的","subtle":"微妙的"}"""
        val r3 = UniversalWordbookImporter.parseBytes("m.json", mapJson.toByteArray(Charsets.UTF_8))
        assertEquals(2, r3.candidates.size)

        val ndjson = """
            {"headWord":"abolish","content":{"word":{"content":{"usphone":"əˈbɑːlɪʃ","trans":[{"pos":"v","tranCn":"废除"}],"sentence":{"sentences":[{"sContent":"Abolish old rules.","sCn":"废除旧规。"}]}}}}}
            {"headWord":"cite","content":{"word":{"content":{"usphone":"saɪt","trans":[{"pos":"v","tranCn":"引用"}]}}}}
        """.trimIndent()
        val r4 = UniversalWordbookImporter.parseBytes("cet4_kajweb.txt", ndjson.toByteArray(Charsets.UTF_8))
        assertEquals(ImportFormat.NDJSON, r4.format)
        assertEquals(2, r4.candidates.size)
        assertEquals("abolish", r4.candidates[0].word)
        assertEquals("/əˈbɑːlɪʃ/", r4.candidates[0].phonetic)
        assertEquals("v.", r4.candidates[0].partOfSpeech)
        assertEquals("废除", r4.candidates[0].meaning)
        assertEquals("Abolish old rules.", r4.candidates[0].exampleEn)
        assertEquals("废除旧规。", r4.candidates[0].exampleZh)
    }

    @Test
    fun parsesMarkdownTable() {
        val md = """
            | 单词 | 音标 | 释义 |
            | --- | --- | --- |
            | retain | /rɪˈteɪn/ | 保留；记住 |
            | foster | /ˈfɒstər/ | 培养；促进 |
        """.trimIndent()

        val result = UniversalWordbookImporter.parseBytes("words.md", md.toByteArray(Charsets.UTF_8))
        assertEquals(ImportFormat.MARKDOWN, result.format)
        assertEquals(2, result.candidates.size)
        assertEquals("retain", result.candidates[0].word)
        assertEquals("培养；促进", result.candidates[1].meaning)
    }

    @Test
    fun parsesYoudaoXml() {
        val xml = """
            <wordbook>
              <item>
                <word>nuance</word>
                <trans><![CDATA[n. 细微差别]]></trans>
                <phonetic><![CDATA[/ˈnjuːɑːns/]]></phonetic>
              </item>
            </wordbook>
        """.trimIndent()

        val result = UniversalWordbookImporter.parseBytes("youdao.xml", xml.toByteArray(Charsets.UTF_8))
        assertEquals(ImportFormat.YOUDAO_XML, result.format)
        assertEquals(1, result.candidates.size)
        assertEquals("nuance", result.candidates[0].word)
        assertEquals("n. 细微差别", result.candidates[0].meaning)
    }

    @Test
    fun parsesAnkiFieldListAndStripsHtmlAndSoundTags() {
        val rawFlds = "<b>serene</b> [sound:serene.mp3]\u001F/səˈriːn/\u001Fadj. 宁静的&nbsp;平静的<br/>calm"
        val fields = AnkiApkgParser.parseAnkiFieldList(rawFlds)
        assertEquals(3, fields.size)
        assertEquals("serene", fields[0])
        assertEquals("/səˈriːn/", fields[1])
        assertEquals("adj. 宁静的 平静的 calm", fields[2])
    }

    @Test
    fun parsesRealZippedXlsxWorkbookWithSharedStringsAndGaps() {
        val xlsxBytes = createMinimalXlsxBytes()
        val result = UniversalWordbookImporter.parseBytes("test.xlsx", xlsxBytes)
        assertEquals(ImportFormat.XLSX, result.format)
        assertTrue(result.candidates.size == 2)
        assertEquals("abundant", result.candidates[0].word)
        assertEquals("丰富的", result.candidates[0].meaning)
        assertEquals("candid", result.candidates[1].word)
        assertEquals("坦率的", result.candidates[1].meaning)
    }

    private fun createMinimalXlsxBytes(): ByteArray {
        val sharedStrings = """
            <?xml version="1.0" encoding="UTF-8"?>
            <sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" count="6" uniqueCount="6">
              <si><t>单词</t></si>
              <si><t>音标</t></si>
              <si><t>释义</t></si>
              <si><t>abundant</t></si>
              <si><t>丰富的</t></si>
              <si><t>candid</t></si>
              <si><t>坦率的</t></si>
            </sst>
        """.trimIndent()

        val sheet1 = """
            <?xml version="1.0" encoding="UTF-8"?>
            <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
              <sheetData>
                <row r="1">
                  <c r="A1" t="s"><v>0</v></c>
                  <c r="B1" t="s"><v>1</v></c>
                  <c r="C1" t="s"><v>2</v></c>
                </row>
                <row r="2">
                  <c r="A2" t="s"><v>3</v></c>
                  <c r="C2" t="s"><v>4</v></c>
                </row>
                <row r="3">
                  <c r="A3" t="s"><v>5</v></c>
                  <c r="C3" t="s"><v>6</v></c>
                </row>
              </sheetData>
            </worksheet>
        """.trimIndent()

        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zos ->
            zos.putNextEntry(ZipEntry("xl/sharedStrings.xml"))
            zos.write(sharedStrings.toByteArray(Charsets.UTF_8))
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("xl/worksheets/sheet1.xml"))
            zos.write(sheet1.toByteArray(Charsets.UTF_8))
            zos.closeEntry()
        }
        return out.toByteArray()
    }
}
