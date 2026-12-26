package com.suci.vocab

import com.suci.vocab.data.db.MasteryStatus
import com.suci.vocab.data.db.WordEntity
import com.suci.vocab.data.db.WordProgressEntity
import com.suci.vocab.data.db.WordWithProgress
import com.suci.vocab.domain.RecallRating
import com.suci.vocab.domain.SpacedRepetitionEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MultiProfileIsolationTest {
    private val baseTime = 1_700_000_000_000L

    @Test
    fun spacedRepetitionPreservesProfileIdAcrossStudents() {
        val studentA = WordProgressEntity(profileId = 1L, wordId = 100L, status = MasteryStatus.NEW.name)
        val studentB = WordProgressEntity(profileId = 2L, wordId = 100L, status = MasteryStatus.NEW.name)

        val outcomeA = SpacedRepetitionEngine.evaluate(studentA, RecallRating.FORGOT, nowMillis = baseTime)
        val outcomeB = SpacedRepetitionEngine.evaluate(studentB, RecallRating.KNOWN, nowMillis = baseTime)

        assertEquals(1L, outcomeA.updatedProgress.profileId)
        assertTrue(outcomeA.updatedProgress.isInMistakeBook)
        assertEquals(1, outcomeA.updatedProgress.mistakeCount)

        assertEquals(2L, outcomeB.updatedProgress.profileId)
        assertFalse(outcomeB.updatedProgress.isInMistakeBook)
        assertEquals(MasteryStatus.REVIEW.name, outcomeB.updatedProgress.status)
    }

    @Test
    fun wordWithProgressConvertsToScopedProgressEntity() {
        val item = WordWithProgress(
            word = WordEntity(id = 42L, wordbookId = 1L, word = "serene", meaning = "宁静的"),
            status = MasteryStatus.LEARNING.name,
            easeFactor = 2.4,
            intervalDays = 1,
            repetitions = 1,
            nextReviewAt = 0L,
            lastReviewedAt = baseTime,
            mistakeCount = 2,
            consecutiveCorrectInMistake = 1,
            isInMistakeBook = true,
            lastMistakeAt = baseTime,
            wordbookName = "四级核心词"
        )

        val scopedA = item.toProgressEntity(profileId = 1L)
        val scopedB = item.toProgressEntity(profileId = 9L)

        assertEquals(1L, scopedA.profileId)
        assertEquals(42L, scopedA.wordId)
        assertEquals(9L, scopedB.profileId)
        assertEquals(42L, scopedB.wordId)
        assertEquals(2, scopedB.mistakeCount)
        assertTrue(scopedB.isInMistakeBook)
    }
}
