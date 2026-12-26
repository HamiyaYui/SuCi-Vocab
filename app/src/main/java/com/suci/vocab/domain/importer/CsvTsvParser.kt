package com.suci.vocab.domain.importer

object CsvTsvParser {

    fun parseCsv(text: String, delimiter: Char = ','): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        val currentRow = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0
        val len = text.length

        while (i < len) {
            val c = text[i]
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < len && text[i + 1] == '"') {
                        field.append('"')
                        i++
                    } else {
                        inQuotes = false
                    }
                } else {
                    field.append(c)
                }
            } else {
                when (c) {
                    '"' -> inQuotes = true
                    delimiter -> {
                        currentRow.add(field.toString().trim())
                        field.setLength(0)
                    }
                    '\r' -> {
                        if (i + 1 < len && text[i + 1] == '\n') i++
                        currentRow.add(field.toString().trim())
                        field.setLength(0)
                        if (currentRow.any { it.isNotEmpty() }) {
                            rows.add(currentRow.toList())
                        }
                        currentRow.clear()
                    }
                    '\n' -> {
                        currentRow.add(field.toString().trim())
                        field.setLength(0)
                        if (currentRow.any { it.isNotEmpty() }) {
                            rows.add(currentRow.toList())
                        }
                        currentRow.clear()
                    }
                    else -> field.append(c)
                }
            }
            i++
        }

        if (field.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow.add(field.toString().trim())
            if (currentRow.any { it.isNotEmpty() }) {
                rows.add(currentRow.toList())
            }
        }
        return rows
    }

    fun buildTabularPreview(rows: List<List<String>>): TabularPreview {
        if (rows.isEmpty()) {
            return TabularPreview(emptyList(), emptyList(), ColumnMapping())
        }
        val maxCols = rows.maxOf { it.size }.coerceAtLeast(1)
        val normalized = rows.map { row ->
            if (row.size >= maxCols) row else row + List(maxCols - row.size) { "" }
        }
        val firstRow = normalized.first()
        val hasHeader = looksLikeHeaderRow(firstRow)
        val headers = if (hasHeader) {
            firstRow.mapIndexed { idx, value -> value.ifBlank { "第 ${idx + 1} 列" } }
        } else {
            List(maxCols) { idx -> "第 ${idx + 1} 列" }
        }

        val mapping = suggestMapping(firstRow, normalized, hasHeader, maxCols)
        return TabularPreview(
            headers = headers,
            rows = normalized,
            suggestedMapping = mapping
        )
    }

    fun applyColumnMapping(
        preview: TabularPreview,
        mapping: ColumnMapping
    ): List<ImportedWordCandidate> {
        val dataRows = if (mapping.hasHeaderRow && preview.rows.isNotEmpty()) {
            preview.rows.drop(1)
        } else {
            preview.rows
        }
        return dataRows.mapNotNull { row ->
            val word = row.getOrNull(mapping.wordCol)?.trim().orEmpty()
            if (word.isEmpty()) return@mapNotNull null
            val meaning = row.getOrNull(mapping.meaningCol)?.trim().orEmpty()
            val phonetic = mapping.phoneticCol?.let { row.getOrNull(it)?.trim() }.orEmpty()
            val pos = mapping.posCol?.let { row.getOrNull(it)?.trim() }.orEmpty()
            val exEn = mapping.exampleEnCol?.let { row.getOrNull(it)?.trim() }.orEmpty()
            val exZh = mapping.exampleZhCol?.let { row.getOrNull(it)?.trim() }.orEmpty()
            ImportedWordCandidate(
                word = word,
                phonetic = phonetic,
                partOfSpeech = pos,
                meaning = meaning,
                exampleEn = exEn,
                exampleZh = exZh
            )
        }
    }

    private val wordHeaderKeys = setOf(
        "word", "vocab", "vocabulary", "term", "headword", "english", "front", "en",
        "单词", "词汇", "英文", "词条", "正面", "生词"
    )
    private val meaningHeaderKeys = setOf(
        "meaning", "meanings", "translation", "trans", "definition", "def", "chinese", "zh", "cn", "back",
        "释义", "意思", "中文", "翻译", "解释", "汉语", "背面", "词义"
    )
    private val phoneticHeaderKeys = setOf(
        "phonetic", "ipa", "pronunciation", "pron", "sound", "usphone", "ukphone",
        "音标", "发音", "美式音标", "英式音标"
    )
    private val posHeaderKeys = setOf(
        "pos", "partofspeech", "part_of_speech", "type", "词性"
    )
    private val exampleEnHeaderKeys = setOf(
        "example", "exampleen", "example_en", "sentence", "sentenceen", "例句", "英文例句"
    )
    private val exampleZhHeaderKeys = setOf(
        "examplezh", "example_zh", "examplecn", "sentencezh", "sentence_trans", "例句翻译", "例句中文", "中文例句"
    )

    private fun normalizeHeader(value: String): String =
        value.trim().lowercase().replace(" ", "").replace("-", "_")

    private fun looksLikeHeaderRow(row: List<String>): Boolean {
        val matches = row.count { cell ->
            val n = normalizeHeader(cell)
            n in wordHeaderKeys ||
                n in meaningHeaderKeys ||
                n in phoneticHeaderKeys ||
                n in posHeaderKeys ||
                n in exampleEnHeaderKeys ||
                n in exampleZhHeaderKeys
        }
        return matches >= 2 || (row.size == 1 && normalizeHeader(row[0]) in wordHeaderKeys)
    }

    private fun suggestMapping(
        firstRow: List<String>,
        allRows: List<List<String>>,
        hasHeader: Boolean,
        maxCols: Int
    ): ColumnMapping {
        var wordCol: Int? = null
        var meaningCol: Int? = null
        var phoneticCol: Int? = null
        var posCol: Int? = null
        var exampleEnCol: Int? = null
        var exampleZhCol: Int? = null

        if (hasHeader) {
            firstRow.forEachIndexed { idx, cell ->
                val n = normalizeHeader(cell)
                when {
                    wordCol == null && (n in wordHeaderKeys || n.contains("单词") || n.contains("word")) -> wordCol = idx
                    meaningCol == null && (n in meaningHeaderKeys || n.contains("释义") || n.contains("meaning") || n.contains("翻译") || n.contains("trans")) -> meaningCol = idx
                    phoneticCol == null && (n in phoneticHeaderKeys || n.contains("音标") || n.contains("phonetic") || n.contains("ipa")) -> phoneticCol = idx
                    posCol == null && (n in posHeaderKeys || n.contains("词性")) -> posCol = idx
                    exampleEnCol == null && (n in exampleEnHeaderKeys || (n.contains("例句") && !n.contains("翻译") && !n.contains("中文"))) -> exampleEnCol = idx
                    exampleZhCol == null && (n in exampleZhHeaderKeys || n.contains("例句翻译") || n.contains("例句中文")) -> exampleZhCol = idx
                }
            }
        } else {
            // Heuristic column sniffing for headerless CSV/TSV/XLSX/Anki
            val sample = allRows.take(15)
            for (c in 0 until maxCols) {
                val values = sample.mapNotNull { it.getOrNull(c)?.takeIf(String::isNotBlank) }
                if (values.isEmpty()) continue
                val phoneticRatio = values.count { it.startsWith("/") && it.endsWith("/") || it.startsWith("[") && it.endsWith("]") }.toFloat() / values.size
                val chineseRatio = values.count { v -> v.any { it.code in 0x4E00..0x9FFF } }.toFloat() / values.size
                val englishWordRatio = values.count { v -> v.matches(Regex("^[A-Za-z][A-Za-z'\\- ]{0,40}$")) }.toFloat() / values.size

                when {
                    phoneticCol == null && phoneticRatio >= 0.5f -> phoneticCol = c
                    wordCol == null && englishWordRatio >= 0.6f -> wordCol = c
                    meaningCol == null && chineseRatio >= 0.5f -> meaningCol = c
                }
            }
        }

        val finalWord = wordCol ?: 0
        val finalMeaning = meaningCol ?: if (maxCols > 1 && finalWord != 1) 1 else if (maxCols > 2) 2 else 0
        return ColumnMapping(
            wordCol = finalWord,
            meaningCol = if (finalMeaning < maxCols) finalMeaning else 0,
            phoneticCol = phoneticCol?.takeIf { it < maxCols && it != finalWord && it != finalMeaning },
            posCol = posCol?.takeIf { it < maxCols && it != finalWord && it != finalMeaning },
            exampleEnCol = exampleEnCol?.takeIf { it < maxCols },
            exampleZhCol = exampleZhCol?.takeIf { it < maxCols },
            hasHeaderRow = hasHeader
        )
    }

    fun escapeCsvField(value: String): String {
        return if (value.contains(',') || value.contains('"') || value.contains('\n') || value.contains('\r')) {
            "\"${value.replace("\"", "\"\"")}\""
        } else {
            value
        }
    }
}
