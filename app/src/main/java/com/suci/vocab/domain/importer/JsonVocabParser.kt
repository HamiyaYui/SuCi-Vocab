package com.suci.vocab.domain.importer

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

object JsonVocabParser {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    data class JsonParseOutput(
        val format: ImportFormat,
        val candidates: List<ImportedWordCandidate>,
        val suggestedBookName: String? = null,
        val warnings: List<String> = emptyList()
    )

    fun parse(text: String): JsonParseOutput {
        val trimmed = text.trim().removePrefix("\uFEFF")
        if (trimmed.isEmpty()) {
            return JsonParseOutput(ImportFormat.JSON, emptyList())
        }

        // First try parsing as a single JSON document
        val singleDoc = runCatching { json.parseToJsonElement(trimmed) }.getOrNull()
        if (singleDoc != null) {
            return when (singleDoc) {
                is JsonArray -> {
                    val items = singleDoc.mapNotNull { parseElement(it) }
                    JsonParseOutput(ImportFormat.JSON, items)
                }

                is JsonObject -> {
                    val bookName = singleDoc.firstString("name", "title", "bookName", "wordbookName")
                    val listKey = listOf("words", "data", "list", "items", "entries", "vocab")
                        .firstOrNull { key -> singleDoc[key] is JsonArray }
                    if (listKey != null) {
                        val arr = singleDoc[listKey]!!.jsonArray
                        val items = arr.mapNotNull { parseElement(it) }
                        JsonParseOutput(ImportFormat.JSON, items, suggestedBookName = bookName)
                    } else if (singleDoc.containsKey("headWord")) {
                        val item = parseKajwebObject(singleDoc)
                        JsonParseOutput(
                            format = ImportFormat.NDJSON,
                            candidates = listOfNotNull(item)
                        )
                    } else if (singleDoc.containsKey("word") || singleDoc.containsKey("term")) {
                        JsonParseOutput(
                            format = ImportFormat.JSON,
                            candidates = listOfNotNull(parseFlatObject(singleDoc))
                        )
                    } else {
                        // Treat as key-value dictionary: {"abandon": "v. 放弃"}
                        val items = singleDoc.entries.mapNotNull { (k, v) ->
                            val word = k.trim()
                            if (word.isEmpty()) return@mapNotNull null
                            when (v) {
                                is JsonPrimitive -> ImportedWordCandidate(
                                    word = word,
                                    meaning = v.content.trim()
                                )
                                is JsonObject -> parseFlatObject(v)?.let {
                                    if (it.word.isBlank()) it.copy(word = word) else it
                                } ?: ImportedWordCandidate(
                                    word = word,
                                    meaning = v.firstString("meaning", "translation", "trans", "def", "zh").orEmpty()
                                )
                                else -> null
                            }
                        }
                        JsonParseOutput(ImportFormat.JSON, items)
                    }
                }

                else -> JsonParseOutput(ImportFormat.JSON, emptyList(), warnings = listOf("不支持的 JSON 根节点结构"))
            }
        }

        // Otherwise try NDJSON (one JSON object per line, e.g. Kajweb CET4/CET6/Gaokao datasets)
        val candidates = mutableListOf<ImportedWordCandidate>()
        var parseErrors = 0
        trimmed.lineSequence().forEach { line ->
            val clean = line.trim()
            if (clean.isEmpty()) return@forEach
            val elem = runCatching { json.parseToJsonElement(clean) }.getOrNull()
            if (elem == null) {
                parseErrors++
            } else {
                parseElement(elem)?.let { candidates.add(it) }
            }
        }
        val warnings = if (parseErrors > 0) {
            listOf("已跳过 $parseErrors 行无法解析的 JSON 内容")
        } else {
            emptyList()
        }
        return JsonParseOutput(
            format = ImportFormat.NDJSON,
            candidates = candidates,
            warnings = warnings
        )
    }

    private fun parseElement(elem: JsonElement): ImportedWordCandidate? {
        val obj = elem as? JsonObject ?: return null
        if (obj.containsKey("headWord") && obj.containsKey("content")) {
            return parseKajwebObject(obj)
        }
        return parseFlatObject(obj)
    }

    private fun parseFlatObject(obj: JsonObject): ImportedWordCandidate? {
        val word = obj.firstString("word", "term", "headword", "headWord", "vocab", "english", "en", "name")
            ?.trim().orEmpty()
        if (word.isEmpty()) return null

        val meaning = obj.firstString(
            "meaning", "meanings", "translation", "trans", "definition", "def", "chinese", "zh", "cn", "explain"
        )?.trim() ?: obj["translations"]?.let { elem ->
            (elem as? JsonArray)?.mapNotNull { item ->
                val o = item as? JsonObject
                o?.firstString("translation", "meaning", "tranCn", "cn")
                    ?: (item as? JsonPrimitive)?.content
            }?.joinToString("；")
        }.orEmpty()

        val rawPhonetic = obj.firstString("phonetic", "ipa", "usphone", "ukphone", "pron", "pronunciation")
            ?.trim().orEmpty()
        val phonetic = normalizePhonetic(rawPhonetic)
        val pos = obj.firstString("pos", "partOfSpeech", "part_of_speech", "type")?.trim().orEmpty()
        val exampleEn = obj.firstString("exampleEn", "example_en", "example", "sentence", "sentenceEn")
            ?.trim().orEmpty()
        val exampleZh = obj.firstString("exampleZh", "example_zh", "exampleCn", "sentenceZh", "sentence_trans")
            ?.trim().orEmpty()

        return ImportedWordCandidate(
            word = word,
            phonetic = phonetic,
            partOfSpeech = pos,
            meaning = meaning,
            exampleEn = exampleEn,
            exampleZh = exampleZh
        )
    }

    /**
     * Parses Kajweb / Youdao CET-4, CET-6, GaoZhong, ChuZhong JSON/NDJSON dictionary objects.
     */
    private fun parseKajwebObject(obj: JsonObject): ImportedWordCandidate? {
        val word = obj.firstString("headWord", "word")?.trim().orEmpty()
        if (word.isEmpty()) return null

        val innerWord = obj["content"]
            ?.let { it as? JsonObject }?.get("word")
            ?.let { it as? JsonObject }?.get("content")
            ?.let { it as? JsonObject }

        val rawPhone = innerWord?.firstString("usphone", "ukphone", "phone").orEmpty()
        val phonetic = normalizePhonetic(rawPhone)

        val transArray = innerWord?.get("trans") as? JsonArray
        val posParts = mutableListOf<String>()
        val meaningParts = mutableListOf<String>()
        transArray?.forEach { t ->
            val to = t as? JsonObject ?: return@forEach
            val pos = to.firstString("pos")?.trim().orEmpty()
            val tranCn = to.firstString("tranCn")?.trim().orEmpty()
            if (pos.isNotEmpty()) {
                val formatted = if (pos.endsWith(".")) pos else "$pos."
                if (formatted !in posParts) posParts.add(formatted)
            }
            if (tranCn.isNotEmpty()) {
                meaningParts.add(tranCn)
            }
        }

        val firstSentence = innerWord?.get("sentence")
            ?.let { it as? JsonObject }?.get("sentences")
            ?.let { it as? JsonArray }?.firstOrNull()
            ?.let { it as? JsonObject }

        val exampleEn = firstSentence?.firstString("sContent")?.trim().orEmpty()
        val exampleZh = firstSentence?.firstString("sCn")?.trim().orEmpty()

        return ImportedWordCandidate(
            word = word,
            phonetic = phonetic,
            partOfSpeech = posParts.joinToString("/"),
            meaning = meaningParts.joinToString("；"),
            exampleEn = exampleEn,
            exampleZh = exampleZh
        )
    }

    private fun normalizePhonetic(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        return if ((trimmed.startsWith("/") && trimmed.endsWith("/")) ||
            (trimmed.startsWith("[") && trimmed.endsWith("]"))
        ) {
            trimmed
        } else {
            "/$trimmed/"
        }
    }

    private fun JsonObject.firstString(vararg keys: String): String? {
        for (key in keys) {
            val value = this[key] ?: continue
            if (value is JsonPrimitive && value.isString) {
                val s = value.content.trim()
                if (s.isNotEmpty()) return s
            } else if (value is JsonPrimitive) {
                val s = value.jsonPrimitive.content.trim()
                if (s.isNotEmpty() && s != "null") return s
            }
        }
        return null
    }
}
