package com.suci.vocab

import com.suci.vocab.data.db.MasteryStatus
import com.suci.vocab.data.db.WordProgressEntity
import com.suci.vocab.domain.RecallRating
import com.suci.vocab.domain.SpacedRepetitionEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpacedRepetitionEngineTest {
    private val baseTime = 1_700_000_000_000L

    @Test
    fun evaluateNewLearnMarksWordImmediatelyDueForConsolidation() {
        val fresh = WordProgressEntity(wordId = 10L, status = MasteryStatus.NEW.name)

        val normal = SpacedRepetitionEngine.evaluateNewLearn(fresh, markAsDifficult = false, nowMillis = baseTime)
        assertTrue(normal.wasNewWord)
        assertEquals(MasteryStatus.LEARNING.name, normal.updatedProgress.status)
        assertEquals(0L, normal.updatedProgress.nextReviewAt)
        assertFalse(normal.updatedProgress.isInMistakeBook)
        assertFalse(normal.requeueInSession)

        val difficult = SpacedRepetitionEngine.evaluateNewLearn(fresh, markAsDifficult = true, nowMillis = baseTime)
        assertEquals(MasteryStatus.LEARNING.name, difficult.updatedProgress.status)
        assertEquals(0L, difficult.updatedProgress.nextReviewAt)
        assertTrue(difficult.updatedProgress.isInMistakeBook)
        assertEquals(1, difficult.updatedProgress.mistakeCount)
    }

    @Test
    fun forgotAddsToMistakeBookResetsStreakAndRequeues() {
        val current = WordProgressEntity(
            wordId = 1L,
            status = MasteryStatus.REVIEW.name,
            easeFactor = 2.5,
            intervalDays = 7,
            repetitions = 3,
            mistakeCount = 1,
            consecutiveCorrectInMistake = 2,
            isInMistakeBook = true
        )

        val outcome = SpacedRepetitionEngine.evaluate(
            current = current,
            rating = RecallRating.FORGOT,
            isMistakeDrill = true,
            graduationStreak = 3,
            nowMillis = baseTime
        )

        assertTrue(outcome.requeueInSession)
        assertEquals(2, outcome.requeueDelay)
        assertEquals(MasteryStatus.LEARNING.name, outcome.updatedProgress.status)
        assertEquals(0, outcome.updatedProgress.intervalDays)
        assertEquals(0, outcome.updatedProgress.repetitions)
        assertEquals(2, outcome.updatedProgress.mistakeCount)
        assertEquals(0, outcome.updatedProgress.consecutiveCorrectInMistake)
        assertTrue(outcome.updatedProgress.isInMistakeBook)
        assertFalse(outcome.graduatedFromMistakeBook)
        assertEquals(0L, outcome.updatedProgress.nextReviewAt)
    }

    @Test
    fun fuzzySchedulesNextDayAddsToMistakesAndRequeues() {
        val current = WordProgressEntity(wordId = 2L, status = MasteryStatus.NEW.name)

        val outcome = SpacedRepetitionEngine.evaluate(
            current = current,
            rating = RecallRating.FUZZY,
            nowMillis = baseTime
        )

        assertTrue(outcome.requeueInSession)
        assertEquals(4, outcome.requeueDelay)
        assertTrue(outcome.wasNewWord)
        assertTrue(outcome.updatedProgress.isInMistakeBook)
        assertEquals(1, outcome.updatedProgress.mistakeCount)
        assertEquals(1, outcome.updatedProgress.intervalDays)
        assertEquals(baseTime + SpacedRepetitionEngine.DAY_MILLIS, outcome.updatedProgress.nextReviewAt)
    }

    @Test
    fun knownProgressesThroughIntervalsToMastered() {
        var progress = WordProgressEntity(wordId = 3L, status = MasteryStatus.NEW.name)

        val r1 = SpacedRepetitionEngine.evaluate(progress, RecallRating.KNOWN, nowMillis = baseTime)
        progress = r1.updatedProgress
        assertEquals(1, progress.intervalDays)
        assertEquals(1, progress.repetitions)
        assertEquals(MasteryStatus.REVIEW.name, progress.status)

        val r2 = SpacedRepetitionEngine.evaluate(progress, RecallRating.KNOWN, nowMillis = baseTime)
        progress = r2.updatedProgress
        assertEquals(3, progress.intervalDays)
        assertEquals(2, progress.repetitions)

        val r3 = SpacedRepetitionEngine.evaluate(progress, RecallRating.KNOWN, nowMillis = baseTime)
        progress = r3.updatedProgress
        assertEquals(7, progress.intervalDays)
        assertEquals(3, progress.repetitions)

        val r4 = SpacedRepetitionEngine.evaluate(progress, RecallRating.KNOWN, nowMillis = baseTime)
        progress = r4.updatedProgress
        assertTrue(progress.intervalDays >= 14)
        assertEquals(4, progress.repetitions)
        assertEquals(MasteryStatus.MASTERED.name, progress.status)
        assertFalse(r4.requeueInSession)
    }

    @Test
    fun mistakeGraduationRequiresExactConsecutiveKnownAnswers() {
        var progress = WordProgressEntity(
            wordId = 4L,
            status = MasteryStatus.LEARNING.name,
            mistakeCount = 3,
            consecutiveCorrectInMistake = 0,
            isInMistakeBook = true
        )

        val k1 = SpacedRepetitionEngine.evaluate(progress, RecallRating.KNOWN, isMistakeDrill = true, graduationStreak = 3, nowMillis = baseTime)
        progress = k1.updatedProgress
        assertTrue(progress.isInMistakeBook)
        assertEquals(1, progress.consecutiveCorrectInMistake)
        assertFalse(k1.graduatedFromMistakeBook)

        val k2 = SpacedRepetitionEngine.evaluate(progress, RecallRating.KNOWN, isMistakeDrill = true, graduationStreak = 3, nowMillis = baseTime)
        progress = k2.updatedProgress
        assertTrue(progress.isInMistakeBook)
        assertEquals(2, progress.consecutiveCorrectInMistake)
        assertFalse(k2.graduatedFromMistakeBook)

        val k3 = SpacedRepetitionEngine.evaluate(progress, RecallRating.KNOWN, isMistakeDrill = true, graduationStreak = 3, nowMillis = baseTime)
        progress = k3.updatedProgress
        assertFalse(progress.isInMistakeBook)
        assertEquals(0, progress.consecutiveCorrectInMistake)
        assertTrue(k3.graduatedFromMistakeBook)
    }
}
