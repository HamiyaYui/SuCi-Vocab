package com.suci.vocab.data.db

import android.content.Context
import androidx.room.withTransaction
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class BuiltInWordbookAsset(
    val id: String,
    val name: String,
    val category: String,
    val description: String = "",
    val words: List<BuiltInWordItem>
)

@Serializable
data class BuiltInWordItem(
    val word: String,
    val phonetic: String = "",
    val pos: String = "",
    val meaning: String,
    val exampleEn: String = "",
    val exampleZh: String = ""
)

class WordbookSeeder(
    private val context: Context,
    private val database: SuCiDatabase
) {
    private val json = Json { ignoreUnknownKeys = true }

    private val assetFiles = listOf(
        "wordbooks/junior_high.json",
        "wordbooks/senior_high.json",
        "wordbooks/cet4.json",
        "wordbooks/cet6.json"
    )

    suspend fun seedIfNeeded() {
        val profileDao = database.profileDao()
        val wordbookDao = database.wordbookDao()
        val wordDao = database.wordDao()

        val now = System.currentTimeMillis()
        database.withTransaction {
            if (profileDao.count() == 0) {
                profileDao.insert(
                    UserProfileEntity(
                        id = 1L,
                        name = "默认用户",
                        note = "",
                        activeWordbookId = -1L,
                        createdAt = now
                    )
                )
            }
            assetFiles.forEachIndexed { index, path ->
                val raw = context.assets.open(path).bufferedReader(Charsets.UTF_8).use { it.readText() }
                val asset = json.decodeFromString<BuiltInWordbookAsset>(raw)
                if (wordbookDao.getByBuiltinKey(asset.id) != null) {
                    return@forEachIndexed
                }
                val bookId = wordbookDao.insert(
                    WordbookEntity(
                        builtinKey = asset.id,
                        name = asset.name,
                        category = asset.category,
                        description = asset.description,
                        isBuiltIn = true,
                        createdAt = now + index
                    )
                )
                val wordEntities = asset.words.mapIndexed { wIndex, item ->
                    WordEntity(
                        wordbookId = bookId,
                        word = item.word.trim(),
                        phonetic = item.phonetic.trim(),
                        partOfSpeech = item.pos.trim(),
                        meaning = item.meaning.trim(),
                        exampleEn = item.exampleEn.trim(),
                        exampleZh = item.exampleZh.trim(),
                        createdAt = now + wIndex
                    )
                }
                wordDao.insertAll(wordEntities)
            }
        }
    }
}
