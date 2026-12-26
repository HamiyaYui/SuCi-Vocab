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

    /**
     * Picks a concrete exercise mode for 智能混合 consolidation so every word
     * rotates across 选义 / 拼词 / 拼写 / 卡片自测, never repeating previousMode on retries.
     */
    fun pickMixedExerciseMode(
        wordId: Long,
        repetitions: Int,
        attemptIndex: Int,
        previousMode: StudyMode? = null
    ): StudyMode {
        val pool = if (repetitions <= 0) {
            listOf(StudyMode.QUIZ, StudyMode.SCRAMBLE, StudyMode.FLASHCARD, StudyMode.SPELLING)
        } else {
            listOf(StudyMode.QUIZ, StudyMode.SPELLING, StudyMode.SCRAMBLE, StudyMode.FLASHCARD)
        }
        val rawIndex = (wordId + attemptIndex).toInt()
        val startIndex = ((rawIndex % pool.size) + pool.size) % pool.size
        val picked = pool[startIndex]
        return if (picked == previousMode) {
            pool[(startIndex + 1) % pool.size]
        } else {
            picked
        }
    }

    fun formatConciseMeaning(pos: String, meaning: String): String {
        val cleanMeaning = meaning.trim().ifBlank { "暂无释义" }
        val cleanPos = pos.trim()
        return if (cleanPos.isNotEmpty()) "$cleanPos $cleanMeaning" else cleanMeaning
    }
}
