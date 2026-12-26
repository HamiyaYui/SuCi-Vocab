package com.suci.vocab.domain.importer

object TxtHeuristicParser {
    private val leadingNumberRegex = Regex("^\\s*\\d+\\s*[.\\)、)）\\]]\\s*")
    private val phoneticInlineRegex = Regex("^([A-Za-z][A-Za-z'\\- ]{0,45}?)\\s+([/\\[][^/\\]]{1,40}[/\\]])\\s*(.*)$")
    private val englishThenChineseRegex = Regex("^([A-Za-z][A-Za-z'\\- ]{0,45}?)\\s+((?:(?:n|v|vt|vi|adj|adv|prep|conj|pron|num|art|int)\\.\\s*)?[\\u4E00-\\u9FFF].*)$")
    private val englishPosMeaningRegex = Regex("^([A-Za-z][A-Za-z'\\- ]{0,45}?)\\s+((?:n|v|vt|vi|adj|adv|prep|conj|pron)\\.\\s+.+)$")
    private val dashSeparatorRegex = Regex("\\s+[\\-—–]{1,2}\\s+")
    private val standaloneWordRegex = Regex("^[A-Za-z][A-Za-z'\\-]{0,40}$")
    private val posPrefixRegex = Regex("^((?:(?:n|v|vt|vi|adj|adv|prep|conj|pron|num|art|int)\\./?)+)\\s*(.+)$")

    fun parse(text: String): List<ImportedWordCandidate> {
        val candidates = mutableListOf<ImportedWordCandidate>()
        text.lineSequence().forEach { rawLine ->
            val cleaned = rawLine.trim().removePrefix("\uFEFF")
            if (cleaned.isEmpty() || cleaned.startsWith("#") || cleaned.startsWith("//")) {
                return@forEach
            }
            val line = cleaned.replaceFirst(leadingNumberRegex, "").trim()
            if (line.isEmpty()) return@forEach

            parseLine(line)?.let { candidates.add(it) }
        }
        return candidates
    }

    private fun parseLine(line: String): ImportedWordCandidate? {
        // 1. Tab separated
        if (line.contains('\t')) {
            val parts = line.split('\t').map { it.trim() }.filter { it.isNotEmpty() }
            if (parts.size >= 2) {
                return fromParts(parts)
            }
        }

        // 2. Pipe separated
        if (line.contains('|')) {
            val parts = line.split('|').map { it.trim() }.filter { it.isNotEmpty() }
            if (parts.size >= 2) {
                return fromParts(parts)
            }
        }

        // 3. Inline phonetic: word [phonetic] meaning  OR  word /phonetic/ meaning
        phoneticInlineRegex.matchEntire(line)?.let { match ->
            val word = match.groupValues[1].trim()
            val phonetic = match.groupValues[2].trim()
            val rest = match.groupValues[3].trim()
            val (pos, meaning) = extractPos(rest)
            return ImportedWordCandidate(
                word = word,
                phonetic = phonetic,
                partOfSpeech = pos,
                meaning = meaning
            )
        }

        // 4. Colon separated (Chinese or ASCII)
        val colonIdx = listOf(line.indexOf('：'), line.indexOf(':')).filter { it > 0 }.minOrNull()
        if (colonIdx != null) {
            val left = line.substring(0, colonIdx).trim()
            val right = line.substring(colonIdx + 1).trim()
            if (left.isNotEmpty() && right.isNotEmpty() && left.any { it in 'A'..'Z' || it in 'a'..'z' }) {
                val (pos, meaning) = extractPos(right)
                return ImportedWordCandidate(word = left, partOfSpeech = pos, meaning = meaning)
            }
        }

        // 5. Dash separated: word - meaning  or  word — meaning
        dashSeparatorRegex.split(line, limit = 2).takeIf { it.size == 2 }?.let { parts ->
            val left = parts[0].trim()
            val right = parts[1].trim()
            if (left.isNotEmpty() && right.isNotEmpty()) {
                val (pos, meaning) = extractPos(right)
                return ImportedWordCandidate(word = left, partOfSpeech = pos, meaning = meaning)
            }
        }

        // 6. Comma separated (ASCII or Chinese)
        if (line.contains(',') && !line.contains(' ')) {
            val parts = line.split(',', limit = 2).map { it.trim() }
            if (parts.size == 2 && parts[0].isNotEmpty() && parts[1].isNotEmpty()) {
                val (pos, meaning) = extractPos(parts[1])
                return ImportedWordCandidate(word = parts[0], partOfSpeech = pos, meaning = meaning)
            }
        }

        // 7. English word + whitespace + Chinese meaning
        englishThenChineseRegex.matchEntire(line)?.let { match ->
            val word = match.groupValues[1].trim()
            val rest = match.groupValues[2].trim()
            val (pos, meaning) = extractPos(rest)
            return ImportedWordCandidate(word = word, partOfSpeech = pos, meaning = meaning)
        }

        // 8. English word + pos. + meaning
        englishPosMeaningRegex.matchEntire(line)?.let { match ->
            val word = match.groupValues[1].trim()
            val rest = match.groupValues[2].trim()
            val (pos, meaning) = extractPos(rest)
            return ImportedWordCandidate(word = word, partOfSpeech = pos, meaning = meaning)
        }

        // 9. Standalone English word
        if (standaloneWordRegex.matches(line)) {
            return ImportedWordCandidate(word = line, meaning = "")
        }

        return null
    }

    private fun fromParts(parts: List<String>): ImportedWordCandidate {
        val word = parts[0]
        val second = parts.getOrNull(1).orEmpty()
        val third = parts.getOrNull(2).orEmpty()
        return if ((second.startsWith("/") && second.endsWith("/")) ||
            (second.startsWith("[") && second.endsWith("]"))
        ) {
            val (pos, meaning) = extractPos(third)
            ImportedWordCandidate(
                word = word,
                phonetic = second,
                partOfSpeech = pos,
                meaning = meaning,
                exampleEn = parts.getOrNull(3).orEmpty(),
                exampleZh = parts.getOrNull(4).orEmpty()
            )
        } else {
            val (pos, meaning) = extractPos(second)
            ImportedWordCandidate(
                word = word,
                partOfSpeech = pos,
                meaning = meaning,
                exampleEn = third,
                exampleZh = parts.getOrNull(3).orEmpty()
            )
        }
    }

    private fun extractPos(raw: String): Pair<String, String> {
        val trimmed = raw.trim()
        val match = posPrefixRegex.matchEntire(trimmed)
        return if (match != null) {
            match.groupValues[1].trim() to match.groupValues[2].trim()
        } else {
            "" to trimmed
        }
    }
}
