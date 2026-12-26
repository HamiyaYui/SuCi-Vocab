package com.suci.vocab.domain.importer

data class ImportedWordCandidate(
    val word: String,
    val phonetic: String = "",
    val partOfSpeech: String = "",
    val meaning: String,
    val exampleEn: String = "",
    val exampleZh: String = ""
)

enum class ImportFormat(val label: String, val extensionHint: String) {
    CSV("CSV 表格", ".csv"),
    TSV("TSV 制表符表格", ".tsv"),
    TXT("TXT 纯文本", ".txt"),
    JSON("JSON 词库", ".json"),
    NDJSON("NDJSON 四六级/有道格式", ".json / .ndjson"),
    XLSX("Excel 表格", ".xlsx"),
    MARKDOWN("Markdown 表格", ".md"),
    YOUDAO_XML("有道生词本 XML", ".xml"),
    ANKI_APKG("Anki 牌组", ".apkg")
}

data class ColumnMapping(
    val wordCol: Int = 0,
    val meaningCol: Int = 1,
    val phoneticCol: Int? = null,
    val posCol: Int? = null,
    val exampleEnCol: Int? = null,
    val exampleZhCol: Int? = null,
    val hasHeaderRow: Boolean = false
)

data class TabularPreview(
    val headers: List<String>,
    val rows: List<List<String>>,
    val suggestedMapping: ColumnMapping
)

data class ParsedImportResult(
    val format: ImportFormat,
    val detectedCharset: String,
    val candidates: List<ImportedWordCandidate>,
    val tabularPreview: TabularPreview? = null,
    val suggestedBookName: String? = null,
    val warnings: List<String> = emptyList()
)

enum class DuplicateStrategy(val label: String) {
    SKIP("跳过重复"),
    OVERWRITE("覆盖更新")
}
