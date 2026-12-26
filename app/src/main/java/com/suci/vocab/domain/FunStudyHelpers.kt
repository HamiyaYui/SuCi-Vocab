package com.suci.vocab.domain

import kotlin.random.Random

data class MatchPairItem(
    val wordId: Long,
    val word: String,
    val phonetic: String,
    val partOfSpeech: String,
    val meaning: String
)

data class MatchRound(
    val leftItems: List<MatchPairItem>,
    val rightItems: List<MatchPairItem>
)

data class LetterTile(
    val id: Int,
    val char: Char
)

object FunStudyHelpers {

    fun buildMatchRound(
        items: List<MatchPairItem>,
        random: Random = Random.Default
    ): MatchRound {
        if (items.size <= 1) {
            return MatchRound(leftItems = items, rightItems = items)
        }
        var shuffled = items.shuffled(random)
        if (shuffled.map { it.wordId } == items.map { it.wordId }) {
            // Rotate by 1 to avoid identical alignment after shuffle
            shuffled = shuffled.drop(1) + shuffled.first()
        }
        return MatchRound(leftItems = items, rightItems = shuffled)
    }

    fun extractTargetLetters(word: String): List<Char> {
        return word.trim()
            .filter { !it.isWhitespace() && it != '-' && it != '\'' }
            .map { it.lowercaseChar() }
    }

    fun createScrambledTiles(
        word: String,
        random: Random = Random.Default
    ): List<LetterTile> {
        val letters = extractTargetLetters(word)
        if (letters.isEmpty()) return emptyList()
        val original = letters.mapIndexed { idx, ch -> LetterTile(id = idx, char = ch) }
        if (letters.size <= 2 || letters.toSet().size <= 1) {
            return original.shuffled(random)
        }
        var shuffled = original.shuffled(random)
        if (shuffled.map { it.char } == letters) {
            shuffled = original.shuffled(random)
            if (shuffled.map { it.char } == letters) {
                shuffled = shuffled.drop(1) + shuffled.first()
            }
        }
        return shuffled
    }

    fun formatConciseMeaning(pos: String, meaning: String): String {
        val cleanMeaning = meaning.trim().ifBlank { "暂无释义" }
        val cleanPos = pos.trim()
        return if (cleanPos.isNotEmpty()) "$cleanPos $cleanMeaning" else cleanMeaning
    }
}
