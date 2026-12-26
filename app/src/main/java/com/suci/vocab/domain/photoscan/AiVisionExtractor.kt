package com.suci.vocab.domain.photoscan

import android.graphics.Bitmap
import android.util.Base64
import com.suci.vocab.data.db.WordEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

object AiVisionExtractor {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private const val EXTRACTION_PROMPT = """你是一位经验丰富的中国英语老师。请仔细识别这张试卷/笔记照片中【学生需要巩固的重点生词与错词】：
1. 空白处用红笔或其他彩笔手写的英文单词、派生词与中文释义（如右侧、底部批注笔记）；
2. 正文或题目中被红笔/彩笔圈画、划下划线、打星号、或写有中文批注的重点英文生词；
3. 自动排除：人名地名（如 Tim Cook, Steve Jobs）、题号与选项字母（A/B/C/D）、普通打叉符号、常见基础停用词，以及背景桌面或书本封面文字。

请只返回一个严格的 JSON 数组，不要输出任何额外说明文字。每个元素格式如下：
[
  {
    "word": "英文原形或手写派生词",
    "phonetic": "/音标/",
    "partOfSpeech": "词性如 v./n./adj./prep.",
    "meaning": "简洁准确的中文释义（优先保留卷面手写释义）",
    "exampleEn": "一句简短地道的英文例句",
    "exampleZh": "例句中文翻译",
    "sourceTag": "必须严格从以下三选一：红笔手写、红笔画圈、红笔下划线"
  }
]"""

    suspend fun extractWords(
        bitmap: Bitmap,
        baseUrl: String,
        model: String,
        apiKey: String,
        localDictionary: List<WordEntity>,
        wordbookNameMap: Map<Long, String> = emptyMap()
    ): List<ExtractedWordCandidate> = withContext(Dispatchers.IO) {
        val cleanUrl = baseUrl.trim().trimEnd('/')
        val cleanModel = model.trim()
        val cleanKey = apiKey.trim()
        require(cleanUrl.isNotEmpty()) { "请先填写 API Base URL" }
        require(cleanModel.isNotEmpty()) { "请先填写视觉模型名称" }
        require(cleanKey.isNotEmpty()) { "请先填写 API Key" }

        val dataUrl = encodeBitmapAsDataUrl(bitmap, maxSide = 1600, quality = 82)
        val endpoint = "$cleanUrl/chat/completions"

        val requestPayload = buildJsonObject {
            put("model", cleanModel)
            put("temperature", 0.1)
            put("messages", buildJsonArray {
                add(buildJsonObject {
                    put("role", "user")
                    put("content", buildJsonArray {
                        add(buildJsonObject {
                            put("type", "text")
                            put("text", EXTRACTION_PROMPT)
                        })
                        add(buildJsonObject {
                            put("type", "image_url")
                            put("image_url", buildJsonObject {
                                put("url", dataUrl)
                            })
                        })
                    })
                })
            })
        }.toString()

        var conn: HttpURLConnection? = null
        try {
            conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15_000
                readTimeout = 55_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("Authorization", "Bearer $cleanKey")
            }
            conn.outputStream.use { out ->
                out.write(requestPayload.toByteArray(Charsets.UTF_8))
            }

            val status = conn.responseCode
            val stream = if (status in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()

            if (status !in 200..299) {
                val errMsg = extractApiErrorMessage(body)
                throw IllegalStateException("AI 识图请求失败（HTTP $status）：${errMsg.ifBlank { "请检查接口地址、模型名称和 API Key" }}")
            }

            val content = extractAssistantContent(body)
                ?: throw IllegalStateException("未能读取 AI 返回的识别结果")

            val parsed = PhotoScanParser.parseAiVisionJson(content)
            PhotoScanParser.enrichWithLocalDictionary(parsed, localDictionary, wordbookNameMap)
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    private fun encodeBitmapAsDataUrl(bitmap: Bitmap, maxSide: Int, quality: Int): String {
        val scaled = scaleDownIfNeeded(bitmap, maxSide)
        val baos = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, quality, baos)
        val b64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
        return "data:image/jpeg;base64,$b64"
    }

    private fun scaleDownIfNeeded(src: Bitmap, maxSide: Int): Bitmap {
        val longest = maxOf(src.width, src.height)
        if (longest <= maxSide) return src
        val ratio = maxSide.toFloat() / longest.toFloat()
        val w = (src.width * ratio).toInt().coerceAtLeast(1)
        val h = (src.height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(src, w, h, true)
    }

    private fun extractAssistantContent(rawResponse: String): String? {
        val root = runCatching { json.parseToJsonElement(rawResponse) as? JsonObject }.getOrNull() ?: return null
        val choices = root["choices"] as? JsonArray ?: return null
        val first = choices.firstOrNull() as? JsonObject ?: return null
        val message = first["message"] as? JsonObject ?: return null
        val contentEl = message["content"] ?: return null
        return when (contentEl) {
            is JsonPrimitive -> contentEl.contentOrNull
            is JsonArray -> contentEl.mapNotNull { node ->
                (node as? JsonObject)?.get("text")?.let { (it as? JsonPrimitive)?.contentOrNull }
            }.joinToString("\n")
            else -> null
        }
    }

    private fun extractApiErrorMessage(rawError: String): String {
        val root = runCatching { json.parseToJsonElement(rawError) as? JsonObject }.getOrNull()
        val errObj = root?.get("error") as? JsonObject
        val msg = (errObj?.get("message") as? JsonPrimitive)?.contentOrNull
            ?: (root?.get("message") as? JsonPrimitive)?.contentOrNull
        return msg?.take(120).orEmpty()
    }
}
