package com.suci.vocab.domain.photoscan

import com.suci.vocab.data.db.WordEntity
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

enum class PhotoScanEngine(val label: String) {
    AI_VISION("AI 精准识图"),
    OFFLINE_RED_INK("离线红笔圈词")
}

enum class ScanSourceCategory(val label: String) {
    HANDWRITTEN("红笔手写"),
    CIRCLED("红笔画圈"),
    UNDERLINED("红笔下划线"),
    OTHER("其他标记")
}

data class AiVisionPreset(
    val id: String,
    val label: String,
    val baseUrl: String,
    val defaultModel: String,
    val hint: String
)

val AI_VISION_PRESETS: List<AiVisionPreset> = listOf(
    AiVisionPreset(
        id = "ZHIPU",
        label = "智谱免费版",
        baseUrl = "https://open.bigmodel.cn/api/paas/v4",
        defaultModel = "glm-4v-flash",
        hint = "推荐：glm-4v-flash 支持免费额度，手写与红笔圈词识别准确"
    ),
    AiVisionPreset(
        id = "QWEN",
        label = "通义千问",
        baseUrl = "https://dashscope.aliyuncs.com/compatible-mode/v1",
        defaultModel = "qwen-vl-plus",
        hint = "阿里云百炼兼容端点，中文手写批注识别优秀"
    ),
    AiVisionPreset(
        id = "GEMINI",
        label = "Gemini",
        baseUrl = "https://generativelanguage.googleapis.com/v1beta/openai",
        defaultModel = "gemini-2.5-flash",
        hint = "Google Gemini OpenAI 兼容接口"
    ),
    AiVisionPreset(
        id = "OPENAI",
        label = "OpenAI",
        baseUrl = "https://api.openai.com/v1",
        defaultModel = "gpt-4o-mini",
        hint = "标准 OpenAI Chat Completions 视觉接口"
    ),
    AiVisionPreset(
        id = "CUSTOM",
        label = "自定义",
        baseUrl = "",
        defaultModel = "",
        hint = "支持任意 OpenAI 兼容的视觉模型接口"
    )
)

data class ExtractedWordCandidate(
    val word: String,
    val phonetic: String = "",
    val partOfSpeech: String = "",
    val meaning: String = "",
    val exampleEn: String = "",
    val exampleZh: String = "",
    val sourceCategory: ScanSourceCategory = ScanSourceCategory.CIRCLED,
    val sourceTag: String = ScanSourceCategory.CIRCLED.label,
    val matchedWordId: Long? = null,
    val matchedWordbookName: String = "",
    val autoFilled: Boolean = false,
    val selected: Boolean = true
)

object PhotoScanParser {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val wordRegex = Regex("^[A-Za-z][A-Za-z'-]{1,28}[A-Za-z]$")
    private val posPrefixRegex = Regex("^([a-z]{1,6}\\.)\\s*(.+)$", RegexOption.IGNORE_CASE)

    private val stopWords = setOf(
        "the", "and", "for", "that", "this", "with", "from", "have", "has", "had",
        "was", "were", "are", "but", "not", "you", "your", "his", "her", "its",
        "our", "their", "they", "them", "who", "whom", "which", "what", "when",
        "where", "why", "how", "will", "would", "can", "could", "should", "may",
        "might", "must", "shall", "into", "onto", "upon", "about", "after", "before",
        "over", "under", "again", "then", "than", "also", "just", "very", "more",
        "most", "some", "any", "each", "both", "such", "only", "own", "same",
        "other", "been", "being", "does", "did", "done", "doing", "say", "says",
        "said", "get", "got", "one", "two", "three", "four", "five", "all", "out",
        "off", "use", "used", "using", "she", "him", "new", "now", "way", "like",
        "make", "made", "take", "took", "come", "came", "know", "knew", "see", "saw",
        "paragraph", "page", "option", "question", "answer", "read", "following"
    )

    fun normalizeSourceCategory(rawTag: String?): ScanSourceCategory {
        val t = rawTag?.trim()?.lowercase().orEmpty()
        return when {
            t.contains("手写") || t.contains("笔记") || t.contains("hand") -> ScanSourceCategory.HANDWRITTEN
            t.contains("下划线") || t.contains("划线") || t.contains("underline") -> ScanSourceCategory.UNDERLINED
            t.contains("圈") || t.contains("circle") -> ScanSourceCategory.CIRCLED
            else -> ScanSourceCategory.OTHER
        }
    }

    fun splitPosAndMeaning(rawExplain: String): Pair<String, String> {
        val trimmed = rawExplain.trim()
        if (trimmed.isEmpty()) return "" to ""
        val match = posPrefixRegex.find(trimmed)
        val pos = match?.groupValues?.getOrNull(1)?.trim().orEmpty()
        val rawBody = (match?.groupValues?.getOrNull(2) ?: trimmed).trim()
        val parts = rawBody.split('；', ';')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .take(3)
        val concise = if (parts.isNotEmpty()) parts.joinToString("；") else rawBody
        return pos to concise
    }

    fun parseAiVisionJson(rawContent: String): List<ExtractedWordCandidate> {
        val cleaned = stripCodeFences(rawContent).trim()
        if (cleaned.isBlank()) return emptyList()

        val jsonSnippet = extractJsonContainer(cleaned) ?: cleaned
        val element = runCatching { json.parseToJsonElement(jsonSnippet) }.getOrNull() ?: return emptyList()

        val array = when (element) {
            is JsonArray -> element
            is JsonObject -> {
                (element["words"] as? JsonArray)
                    ?: (element["items"] as? JsonArray)
                    ?: (element["data"] as? JsonArray)
                    ?: (element["results"] as? JsonArray)
            }
            else -> null
        } ?: return emptyList()

        val seen = mutableSetOf<String>()
        val result = mutableListOf<ExtractedWordCandidate>()
        for (node in array) {
            val obj = node as? JsonObject ?: continue
            val word = obj.str("word")?.trim()?.replace(Regex("\\s+"), " ").orEmpty()
            if (word.isBlank() || word.length < 2) continue
            val key = word.lowercase()
            if (!seen.add(key)) continue
            val rawTag = obj.str("sourceTag") ?: obj.str("source") ?: "AI 识别"
            val category = normalizeSourceCategory(rawTag)
            result.add(
                ExtractedWordCandidate(
                    word = word,
                    phonetic = obj.str("phonetic").orEmpty().trim(),
                    partOfSpeech = (obj.str("partOfSpeech") ?: obj.str("pos")).orEmpty().trim(),
                    meaning = obj.str("meaning").orEmpty().trim(),
                    exampleEn = obj.str("exampleEn").orEmpty().trim(),
                    exampleZh = obj.str("exampleZh").orEmpty().trim(),
                    sourceCategory = category,
                    sourceTag = if (category != ScanSourceCategory.OTHER) category.label else rawTag,
                    selected = true
                )
            )
        }
        return result
    }

    fun isRedInkRgb(r: Int, g: Int, b: Int): Boolean {
        val maxOther = maxOf(g, b)
        if (r < 75 || (r - maxOther) < 28) return false

        val rf = r / 255f
        val gf = g / 255f
        val bf = b / 255f
        val maxC = maxOf(rf, gf, bf)
        val minC = minOf(rf, gf, bf)
        val delta = maxC - minC
        if (maxC <= 0.001f || delta <= 0.001f) return false

        val saturation = delta / maxC
        if (saturation < 0.22f) return false

        val hue = when {
            maxC == rf -> 60f * (((gf - bf) / delta) % 6f)
            maxC == gf -> 60f * (((bf - rf) / delta) + 2f)
            else -> 60f * (((rf - gf) / delta) + 4f)
        }.let { if (it < 0f) it + 360f else it }

        return hue <= 24f || hue >= 330f
    }

    fun isDarkPrintRgb(r: Int, g: Int, b: Int): Boolean {
        val maxC = maxOf(r, g, b)
        val minC = minOf(r, g, b)
        return r < 115 && g < 115 && b < 115 && (maxC - minC) < 35
    }

    fun cleanToken(raw: String): String {
        return raw.trim().trim { !it.isLetter() && it != '\'' && it != '-' }
    }

    fun isCandidateEnglishWord(token: String): Boolean {
        val cleaned = cleanToken(token)
        if (!wordRegex.matches(cleaned)) return false
        val lower = cleaned.lowercase()
        if (lower in stopWords) return false
        return true
    }

    fun candidateLemmaStems(word: String): List<String> {
        val lower = word.trim().lowercase()
        return buildList {
            if (lower.endsWith("ies") && lower.length > 4) add(lower.dropLast(3) + "y")
            if (lower.endsWith("es") && lower.length > 3) add(lower.dropLast(2))
            if (lower.endsWith("s") && lower.length > 3) add(lower.dropLast(1))
            if (lower.endsWith("ied") && lower.length > 4) add(lower.dropLast(3) + "y")
            if (lower.endsWith("ed") && lower.length > 3) {
                add(lower.dropLast(2))
                add(lower.dropLast(1))
                if (lower.length > 5 && lower[lower.length - 3] == lower[lower.length - 4]) {
                    add(lower.dropLast(3))
                }
            }
            if (lower.endsWith("ing") && lower.length > 4) {
                val base = lower.dropLast(3)
                add(base)
                add(base + "e")
                if (base.length > 2 && base.last() == base[base.length - 2]) {
                    add(base.dropLast(1))
                }
            }
            if (lower.endsWith("ly") && lower.length > 4) add(lower.dropLast(2))
        }.distinct()
    }

    fun enrichWithLocalDictionary(
        candidates: List<ExtractedWordCandidate>,
        dictionary: List<WordEntity>,
        wordbookNameMap: Map<Long, String> = emptyMap()
    ): List<ExtractedWordCandidate> {
        if (dictionary.isEmpty() || candidates.isEmpty()) return candidates
        val dictMap = HashMap<String, WordEntity>(dictionary.size)
        for (entry in dictionary) {
            val k = entry.word.trim().lowercase()
            if (k.isNotEmpty() && !dictMap.containsKey(k)) {
                dictMap[k] = entry
            }
        }
        return candidates.map { item ->
            val matched = findInDictionary(item.word, dictMap) ?: return@map item
            item.copy(
                phonetic = item.phonetic.ifBlank { matched.phonetic },
                partOfSpeech = item.partOfSpeech.ifBlank { matched.partOfSpeech },
                meaning = item.meaning.ifBlank { matched.meaning },
                exampleEn = item.exampleEn.ifBlank { matched.exampleEn },
                exampleZh = item.exampleZh.ifBlank { matched.exampleZh },
                matchedWordId = matched.id,
                matchedWordbookName = wordbookNameMap[matched.wordbookId].orEmpty()
            )
        }
    }

    private fun findInDictionary(word: String, dict: Map<String, WordEntity>): WordEntity? {
        val lower = word.trim().lowercase()
        dict[lower]?.let { return it }
        for (stem in candidateLemmaStems(lower)) {
            dict[stem]?.let { return it }
        }
        return null
    }

    private fun stripCodeFences(text: String): String {
        val regex = Regex("```(?:json)?\\s*([\\s\\S]*?)\\s*```", RegexOption.IGNORE_CASE)
        val match = regex.find(text)
        return match?.groupValues?.getOrNull(1) ?: text
    }

    private fun extractJsonContainer(text: String): String? {
        val arrStart = text.indexOf('[')
        val arrEnd = text.lastIndexOf(']')
        val objStart = text.indexOf('{')
        val objEnd = text.lastIndexOf('}')

        val hasArr = arrStart >= 0 && arrEnd > arrStart
        val hasObj = objStart >= 0 && objEnd > objStart

        return when {
            hasObj && (!hasArr || objStart < arrStart) -> text.substring(objStart, objEnd + 1)
            hasArr -> text.substring(arrStart, arrEnd + 1)
            else -> null
        }
    }

    private fun JsonObject.str(key: String): String? {
        val p = this[key] as? JsonPrimitive ?: return null
        return p.contentOrNull?.takeIf { it.isNotBlank() && it != "null" }
    }
}
