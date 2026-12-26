package com.suci.vocab.domain.photoscan

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class OnlineDictionaryEntry(
    val phonetic: String = "",
    val partOfSpeech: String = "",
    val meaning: String = "",
    val exampleEn: String = "",
    val exampleZh: String = ""
)

object OnlineDictionaryEnricher {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    suspend fun enrichMissingMeanings(
        candidates: List<ExtractedWordCandidate>
    ): List<ExtractedWordCandidate> = withContext(Dispatchers.IO) {
        if (candidates.isEmpty()) return@withContext candidates
        val sem = Semaphore(5)
        coroutineScope {
            candidates.map { item ->
                async {
                    if (item.meaning.isNotBlank() && item.phonetic.isNotBlank()) {
                        return@async item
                    }
                    sem.withPermit {
                        val entry = lookupWithLemmaFallback(item.word) ?: return@withPermit item
                        val filled = (item.meaning.isBlank() && entry.meaning.isNotBlank()) ||
                            (item.phonetic.isBlank() && entry.phonetic.isNotBlank())
                        item.copy(
                            phonetic = item.phonetic.ifBlank { entry.phonetic },
                            partOfSpeech = item.partOfSpeech.ifBlank { entry.partOfSpeech },
                            meaning = item.meaning.ifBlank { entry.meaning },
                            exampleEn = item.exampleEn.ifBlank { entry.exampleEn },
                            exampleZh = item.exampleZh.ifBlank { entry.exampleZh },
                            autoFilled = item.autoFilled || filled
                        )
                    }
                }
            }.awaitAll()
        }
    }

    private fun lookupWithLemmaFallback(word: String): OnlineDictionaryEntry? {
        val queries = listOf(word.trim()) + PhotoScanParser.candidateLemmaStems(word)
        for (q in queries.distinct()) {
            val encoded = URLEncoder.encode(q, "UTF-8")
            val jsonApiBody = httpGet("https://dict.youdao.com/jsonapi?q=$encoded")
            if (jsonApiBody != null) {
                val parsed = parseYoudaoJsonApi(jsonApiBody)
                if (parsed != null && parsed.meaning.isNotBlank()) return parsed
            }
        }
        val primaryEncoded = URLEncoder.encode(word.trim(), "UTF-8")
        val suggestBody = httpGet("https://dict.youdao.com/suggest?num=1&ver=3.0&doctype=json&cache=false&le=en&q=$primaryEncoded")
        if (suggestBody != null) {
            return parseYoudaoSuggestJson(suggestBody)
        }
        return null
    }

    fun parseYoudaoJsonApi(rawJson: String): OnlineDictionaryEntry? {
        val root = runCatching { json.parseToJsonElement(rawJson) as? JsonObject }.getOrNull() ?: return null
        val ecWord = ((root["ec"] as? JsonObject)?.get("word") as? JsonArray)?.firstOrNull() as? JsonObject
        val usPhone = ecWord?.str("usphone")?.let { if (it.startsWith("/")) it else "/$it/" }.orEmpty()
        val ukPhone = ecWord?.str("ukphone")?.let { if (it.startsWith("/")) it else "/$it/" }.orEmpty()
        val phonetic = usPhone.ifBlank { ukPhone }

        val firstTr = (ecWord?.get("trs") as? JsonArray)
            ?.firstOrNull()?.let { it as? JsonObject }
            ?.get("tr")?.let { it as? JsonArray }
            ?.firstOrNull()?.let { it as? JsonObject }
            ?.get("l")?.let { it as? JsonObject }
            ?.get("i")?.let { it as? JsonArray }
            ?.firstOrNull()?.let { (it as? JsonPrimitive)?.contentOrNull }
            .orEmpty()

        val (pos, meaning) = PhotoScanParser.splitPosAndMeaning(firstTr)

        val pair = ((root["blng_sents_part"] as? JsonObject)?.get("sentence-pair") as? JsonArray)
            ?.firstOrNull() as? JsonObject
        val exEn = pair?.str("sentence").orEmpty().replace(Regex("<[^>]+>"), "").trim()
        val exZh = pair?.str("sentence-translation").orEmpty().replace(Regex("<[^>]+>"), "").trim()

        if (meaning.isBlank() && phonetic.isBlank()) return null
        return OnlineDictionaryEntry(
            phonetic = phonetic,
            partOfSpeech = pos,
            meaning = meaning,
            exampleEn = exEn,
            exampleZh = exZh
        )
    }

    fun parseYoudaoSuggestJson(rawJson: String): OnlineDictionaryEntry? {
        val root = runCatching { json.parseToJsonElement(rawJson) as? JsonObject }.getOrNull() ?: return null
        val entry = ((root["data"] as? JsonObject)?.get("entries") as? JsonArray)
            ?.firstOrNull() as? JsonObject ?: return null
        val explain = entry.str("explain").orEmpty()
        val (pos, meaning) = PhotoScanParser.splitPosAndMeaning(explain)
        if (meaning.isBlank()) return null
        return OnlineDictionaryEntry(partOfSpeech = pos, meaning = meaning)
    }

    private fun httpGet(url: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 4500
                readTimeout = 5000
                setRequestProperty("User-Agent", "SuCiVocab/1.4")
            }
            if (conn.responseCode in 200..299) {
                conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            } else {
                null
            }
        } catch (_: Exception) {
            null
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    private fun JsonObject.str(key: String): String? {
        val p = this[key] as? JsonPrimitive ?: return null
        return p.contentOrNull?.takeIf { it.isNotBlank() && it != "null" }
    }
}
