package com.suci.vocab

import com.suci.vocab.data.db.BuiltInWordbookAsset
import kotlinx.serialization.json.Json
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class BuiltInWordbooksAssetTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun allFourBuiltInWordbooksAreValidAuthenticAndRich() {
        val files = listOf("junior_high.json", "senior_high.json", "cet4.json", "cet6.json")
        files.forEach { fileName ->
            val file = File("src/main/assets/wordbooks/$fileName")
            assertTrue("Missing asset: ${file.absolutePath}", file.exists())
            val asset = json.decodeFromString<BuiltInWordbookAsset>(file.readText(Charsets.UTF_8))

            assertTrue("$fileName should have >= 100 words, got ${asset.words.size}", asset.words.size >= 100)

            val uniqueWords = asset.words.map { it.word.trim().lowercase() }.toSet()
            assertTrue(
                "$fileName has duplicate words: ${asset.words.size} total vs ${uniqueWords.size} unique",
                uniqueWords.size == asset.words.size
            )

            asset.words.forEach { item ->
                assertTrue("$fileName blank word", item.word.isNotBlank())
                assertTrue("$fileName blank phonetic for ${item.word}", item.phonetic.isNotBlank())
                assertTrue("$fileName blank meaning for ${item.word}", item.meaning.isNotBlank())
                assertTrue("$fileName blank exampleEn for ${item.word}", item.exampleEn.isNotBlank())
                assertTrue("$fileName blank exampleZh for ${item.word}", item.exampleZh.isNotBlank())
            }
        }
    }
}
