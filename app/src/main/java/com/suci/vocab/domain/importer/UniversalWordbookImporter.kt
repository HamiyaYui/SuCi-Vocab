package com.suci.vocab.domain.importer

object UniversalWordbookImporter {

    fun parseBytes(fileName: String, bytes: ByteArray): ParsedImportResult {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        val baseName = fileName.substringBeforeLast('.').trim().takeIf { it.isNotEmpty() }

        if (ext == "xlsx") {
            val (preview, warnings) = XlsxVocabParser.parse(bytes)
            val candidates = CsvTsvParser.applyColumnMapping(preview, preview.suggestedMapping)
            return ParsedImportResult(
                format = ImportFormat.XLSX,
                detectedCharset = "ZIP / XML",
                candidates = candidates,
                tabularPreview = preview,
                suggestedBookName = baseName,
                warnings = warnings
            )
        }

        val decoded = CharsetDetector.decode(bytes)
        val result = parseText(decoded.text, ext, decoded.charsetName)
        return result.copy(suggestedBookName = result.suggestedBookName ?: baseName)
    }

    fun parsePastedText(text: String): ParsedImportResult {
        return parseText(text, extensionHint = "", charsetName = "UTF-8")
    }

    fun remapTabular(
        preview: TabularPreview,
        mapping: ColumnMapping
    ): List<ImportedWordCandidate> {
        return CsvTsvParser.applyColumnMapping(preview, mapping)
    }

    private fun parseText(
        text: String,
        extensionHint: String,
        charsetName: String
    ): ParsedImportResult {
        val trimmed = text.trim().removePrefix("\uFEFF")
        if (trimmed.isEmpty()) {
            return ParsedImportResult(
                format = ImportFormat.TXT,
                detectedCharset = charsetName,
                candidates = emptyList(),
                warnings = listOf("文件内容为空")
            )
        }

        // Content sniffing handles renamed files (e.g., JSON saved as .txt)
        val isXml = extensionHint == "xml" ||
            (trimmed.startsWith("<") && (trimmed.contains("<wordbook") || trimmed.contains("<item>")))
        if (isXml) {
            val candidates = runCatching { YoudaoXmlParser.parse(trimmed) }.getOrElse { emptyList() }
            val warnings = if (candidates.isEmpty()) listOf("未能从 XML 中提取到生词节点 (<item><word>...</word></item>)") else emptyList()
            return ParsedImportResult(
                format = ImportFormat.YOUDAO_XML,
                detectedCharset = charsetName,
                candidates = candidates,
                warnings = warnings
            )
        }

        val looksJson = extensionHint in setOf("json", "ndjson", "jsonl") ||
            trimmed.startsWith("[") ||
            (trimmed.startsWith("{") && trimmed.contains(":"))
        if (looksJson) {
            val jsonOut = JsonVocabParser.parse(trimmed)
            if (jsonOut.candidates.isNotEmpty() || extensionHint in setOf("json", "ndjson", "jsonl")) {
                return ParsedImportResult(
                    format = jsonOut.format,
                    detectedCharset = charsetName,
                    candidates = jsonOut.candidates,
                    suggestedBookName = jsonOut.suggestedBookName,
                    warnings = jsonOut.warnings
                )
            }
        }

        if (extensionHint in setOf("md", "markdown") || MarkdownTableParser.looksLikeMarkdownTable(trimmed)) {
            val preview = MarkdownTableParser.parse(trimmed)
            if (preview.rows.isNotEmpty()) {
                val candidates = CsvTsvParser.applyColumnMapping(preview, preview.suggestedMapping)
                return ParsedImportResult(
                    format = ImportFormat.MARKDOWN,
                    detectedCharset = charsetName,
                    candidates = candidates,
                    tabularPreview = preview
                )
            }
        }

        if (extensionHint == "tsv") {
            val rows = CsvTsvParser.parseCsv(trimmed, delimiter = '\t')
            val preview = CsvTsvParser.buildTabularPreview(rows)
            val candidates = CsvTsvParser.applyColumnMapping(preview, preview.suggestedMapping)
            return ParsedImportResult(
                format = ImportFormat.TSV,
                detectedCharset = charsetName,
                candidates = candidates,
                tabularPreview = preview
            )
        }

        if (extensionHint == "csv" || looksLikeCsv(trimmed)) {
            val rows = CsvTsvParser.parseCsv(trimmed, delimiter = ',')
            val preview = CsvTsvParser.buildTabularPreview(rows)
            val candidates = CsvTsvParser.applyColumnMapping(preview, preview.suggestedMapping)
            return ParsedImportResult(
                format = ImportFormat.CSV,
                detectedCharset = charsetName,
                candidates = candidates,
                tabularPreview = preview
            )
        }

        // Fallback: heuristic TXT parser supporting tabs, pipes, colons, dashes, inline IPA, numbered lists, etc.
        val sampleLines = trimmed.lineSequence().filter { it.isNotBlank() }.take(5).toList()
        if (sampleLines.size >= 2 && sampleLines.all { it.count { ch -> ch == '\t' } >= 1 }) {
            val rows = CsvTsvParser.parseCsv(trimmed, delimiter = '\t')
            val preview = CsvTsvParser.buildTabularPreview(rows)
            val candidates = CsvTsvParser.applyColumnMapping(preview, preview.suggestedMapping)
            return ParsedImportResult(
                format = ImportFormat.TSV,
                detectedCharset = charsetName,
                candidates = candidates,
                tabularPreview = preview
            )
        }

        val candidates = TxtHeuristicParser.parse(trimmed)
        val warnings = if (candidates.isEmpty()) {
            listOf("未能识别出有效的单词行，请参考格式示例或改用 CSV/JSON/TXT 导入。")
        } else {
            emptyList()
        }
        return ParsedImportResult(
            format = ImportFormat.TXT,
            detectedCharset = charsetName,
            candidates = candidates,
            warnings = warnings
        )
    }

    private fun looksLikeCsv(text: String): Boolean {
        val sample = text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.take(5).toList()
        if (sample.size < 2) return false
        val counts = sample.map { line ->
            var commas = 0
            var inQuotes = false
            for (ch in line) {
                when (ch) {
                    '"' -> inQuotes = !inQuotes
                    ',' -> if (!inQuotes) commas++
                }
            }
            commas
        }
        return counts.all { it >= 1 } && counts.distinct().size <= 2
    }
}
