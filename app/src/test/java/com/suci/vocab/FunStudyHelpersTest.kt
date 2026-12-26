package com.suci.vocab

import com.suci.vocab.domain.FunStudyHelpers
import com.suci.vocab.domain.MatchPairItem
import com.suci.vocab.domain.StudyMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class FunStudyHelpersTest {

    @Test
    fun buildMatchRoundPreservesItemsAndAvoidsIdenticalOrder() {
        val items = listOf(
            MatchPairItem(1L, "abandon", "/əˈbændən/", "v.", "放弃"),
            MatchPairItem(2L, "resilient", "/rɪˈzɪliənt/", "adj.", "有韧性的"),
            MatchPairItem(3L, "serene", "/səˈriːn/", "adj.", "宁静的"),
            MatchPairItem(4L, "retain", "/rɪˈteɪn/", "v.", "保留")
        )

        val round = FunStudyHelpers.buildMatchRound(items, Random(42))
        assertEquals(items.map { it.wordId }, round.leftItems.map { it.wordId })
        assertEquals(items.map { it.wordId }.toSet(), round.rightItems.map { it.wordId }.toSet())
        assertNotEquals(round.leftItems.map { it.wordId }, round.rightItems.map { it.wordId })
    }

    @Test
    fun createScrambledTilesContainsExactLettersWithUniqueIds() {
        val target = FunStudyHelpers.extractTargetLetters("Serene")
        val tiles = FunStudyHelpers.createScrambledTiles("Serene", Random(7))

        assertEquals(listOf('s', 'e', 'r', 'e', 'n', 'e'), target)
        assertEquals(target.size, tiles.size)
        assertEquals(target.sorted(), tiles.map { it.char }.sorted())
        assertEquals(tiles.size, tiles.map { it.id }.toSet().size)
        assertNotEquals(target, tiles.map { it.char })
    }

    @Test
    fun pickMixedExerciseModeNeverReturnsMixedAndRotatesOnRetry() {
        val m1 = FunStudyHelpers.pickMixedExerciseMode(wordId = 7L, repetitions = 0, attemptIndex = 0)
        assertNotEquals(StudyMode.MIXED, m1)
        val m2 = FunStudyHelpers.pickMixedExerciseMode(wordId = 7L, repetitions = 0, attemptIndex = 1, previousMode = m1)
        assertNotEquals(StudyMode.MIXED, m2)
        assertNotEquals(m1, m2)

        val poolCovered = (0 until 4).map { idx ->
            FunStudyHelpers.pickMixedExerciseMode(wordId = 3L, repetitions = 1, attemptIndex = idx)
        }.toSet()
        assertEquals(
            setOf(StudyMode.QUIZ, StudyMode.SPELLING, StudyMode.SCRAMBLE, StudyMode.FLASHCARD),
            poolCovered
        )
    }

    @Test
    fun formatConciseMeaningIncludesPosWhenPresent() {
        assertEquals("adj. 宁静的", FunStudyHelpers.formatConciseMeaning("adj.", "宁静的"))
        assertEquals("放弃", FunStudyHelpers.formatConciseMeaning("", "放弃"))
        assertTrue(FunStudyHelpers.formatConciseMeaning("", "").isNotBlank())
    }
}
