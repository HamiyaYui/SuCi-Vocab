package com.suci.vocab.domain.importer

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import java.io.ByteArrayInputStream
import java.io.File
import java.util.zip.ZipInputStream

object AnkiApkgParser {
    private val soundTagRegex = Regex("\\[sound:[^\\]]+\\]")
    private val brTagRegex = Regex("(?i)<br\\s*/?>")
    private val htmlTagRegex = Regex("<[^>]+>")
    private val whitespaceRegex = Regex("[ \\t\\x0B\\f]+")

    /**
     * Pure JVM helper so Anki field extraction and HTML cleanup are fully unit-testable.
     */
    fun parseAnkiFieldList(rawFlds: String): List<String> {
        return rawFlds.split('\u001F').map { cleanAnkiField(it) }
    }

    fun cleanAnkiField(raw: String): String {
        return raw
            .replace(soundTagRegex, "")
            .replace(brTagRegex, " ")
            .replace(htmlTagRegex, "")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace(whitespaceRegex, " ")
            .trim()
    }

    fun parseApkgBytes(context: Context, bytes: ByteArray): Pair<TabularPreview, List<String>> {
        val warnings = mutableListOf<String>()
        var dbBytes: ByteArray? = null
        var hasModernZstdDb = false

        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                val name = entry.name.lowercase()
                when {
                    name == "collection.anki21" -> {
                        dbBytes = zis.readBytes()
                    }
                    name == "collection.anki2" && dbBytes == null -> {
                        dbBytes = zis.readBytes()
                    }
                    name == "collection.anki21b" -> {
                        hasModernZstdDb = true
                    }
                }
                zis.closeEntry()
            }
        }

        val extracted = dbBytes
        if (extracted == null) {
            val msg = if (hasModernZstdDb) {
                "该 Anki 牌组使用了新版 zstd 压缩格式 (.anki21b)。请在 Anki 导出时勾选「兼容旧版 Anki (Support older Anki versions)」，或导出为 CSV/TXT 后导入。"
            } else {
                "未在 .apkg 文件中找到有效的 Anki 数据库 (collection.anki21 / collection.anki2)。"
            }
            return TabularPreview(emptyList(), emptyList(), ColumnMapping()) to listOf(msg)
        }

        val tempFile = File.createTempFile("suci_anki_", ".db", context.cacheDir)
        return try {
            tempFile.writeBytes(extracted)
            val rows = mutableListOf<List<String>>()
            SQLiteDatabase.openDatabase(tempFile.absolutePath, null, SQLiteDatabase.OPEN_READONLY).use { db ->
                db.rawQuery("SELECT flds FROM notes", null).use { cursor ->
                    while (cursor.moveToNext()) {
                        val rawFlds = cursor.getString(0).orEmpty()
                        val fields = parseAnkiFieldList(rawFlds)
                        if (fields.any { it.isNotBlank() }) {
                            rows.add(fields)
                        }
                    }
                }
            }
            if (rows.isEmpty()) {
                warnings.add("Anki 牌组中未读取到笔记卡片")
            } else {
                warnings.add("已从 Anki 牌组提取 ${rows.size} 条卡片，如有需要可在下方调整字段列映射。")
            }
            CsvTsvParser.buildTabularPreview(rows) to warnings
        } catch (e: Exception) {
            TabularPreview(emptyList(), emptyList(), ColumnMapping()) to listOf("读取 Anki 牌组失败：${e.message}")
        } finally {
            runCatching { tempFile.delete() }
        }
    }
}
