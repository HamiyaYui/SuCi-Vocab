package com.suci.vocab.domain.importer

object MarkdownTableParser {
    private val separatorRowRegex = Regex("^[\\s|:—\\-]+$")

    fun looksLikeMarkdownTable(text: String): Boolean {
        val lines = text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.take(10).toList()
        if (lines.size < 2) return false
        val pipeLines = lines.count { it.contains('|') }
        val hasSeparator = lines.any { it.contains('|') && it.contains('-') && separatorRowRegex.matches(it) }
        return pipeLines >= 2 && hasSeparator
    }

    fun parse(text: String): TabularPreview {
        val rows = mutableListOf<List<String>>()
        text.lineSequence().forEach { raw ->
            val line = raw.trim()
            if (!line.contains('|')) return@forEach
            if (separatorRowRegex.matches(line)) return@forEach

            val stripped = line.removePrefix("|").removeSuffix("|")
            val cells = stripped.split('|').map { it.trim() }
            if (cells.any { it.isNotEmpty() }) {
                rows.add(cells)
            }
        }
        return CsvTsvParser.buildTabularPreview(rows)
    }
}
