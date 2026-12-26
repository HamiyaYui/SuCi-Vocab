package com.suci.vocab

import com.suci.vocab.domain.FunStudyHelpers
import com.suci.vocab.domain.MatchPairItem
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
    fun formatConciseMeaningIncludesPosWhenPresent() {
        assertEquals("adj. 宁静的", FunStudyHelpers.formatConciseMeaning("adj.", "宁静的"))
        assertEquals("放弃", FunStudyHelpers.formatConciseMeaning("", "放弃"))
        assertTrue(FunStudyHelpers.formatConciseMeaning("", "").isNotBlank())
    }
}
