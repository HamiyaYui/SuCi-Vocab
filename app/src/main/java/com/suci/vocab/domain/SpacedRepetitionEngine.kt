package com.suci.vocab.domain

import com.suci.vocab.data.db.MasteryStatus
import com.suci.vocab.data.db.WordProgressEntity
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class ReviewOutcome(
    val updatedProgress: WordProgressEntity,
    val requeueInSession: Boolean,
    val requeueDelay: Int,
    val wasNewWord: Boolean,
    val graduatedFromMistakeBook: Boolean
)

object SpacedRepetitionEngine {
    const val DAY_MILLIS: Long = 24L * 60L * 60L * 1000L

    /**
     * Records first exposure in 新学模式 (direct meaning + example card).
     * Sets nextReviewAt = 0L so the word is immediately ready for 复习巩固 (mixed consolidation).
     */
    fun evaluateNewLearn(
        current: WordProgressEntity,
        markAsDifficult: Boolean = false,
        nowMillis: Long = System.currentTimeMillis()
    ): ReviewOutcome {
        val wasNew = current.status == MasteryStatus.NEW.name
        val updated = current.copy(
            status = MasteryStatus.LEARNING.name,
            intervalDays = 0,
            repetitions = 0,
            nextReviewAt = 0L,
            lastReviewedAt = nowMillis,
            mistakeCount = if (markAsDifficult) current.mistakeCount + 1 else current.mistakeCount,
            consecutiveCorrectInMistake = if (markAsDifficult) 0 else current.consecutiveCorrectInMistake,
            isInMistakeBook = if (markAsDifficult) true else current.isInMistakeBook,
            lastMistakeAt = if (markAsDifficult) nowMillis else current.lastMistakeAt
        )
        return ReviewOutcome(
            updatedProgress = updated,
            requeueInSession = false,
            requeueDelay = 0,
            wasNewWord = wasNew,
            graduatedFromMistakeBook = false
        )
    }

    fun evaluate(
        current: WordProgressEntity,
        rating: RecallRating,
        isMistakeDrill: Boolean = false,
        graduationStreak: Int = 3,
        nowMillis: Long = System.currentTimeMillis()
    ): ReviewOutcome {
        val safeGraduation = graduationStreak.coerceIn(1, 10)
        val wasNew = current.status == MasteryStatus.NEW.name

        return when (rating) {
            RecallRating.FORGOT -> {
                val updated = current.copy(
                    status = MasteryStatus.LEARNING.name,
                    easeFactor = max(1.3, current.easeFactor - 0.20),
                    intervalDays = 0,
                    repetitions = 0,
                    nextReviewAt = 0L,
                    lastReviewedAt = nowMillis,
                    mistakeCount = current.mistakeCount + 1,
                    consecutiveCorrectInMistake = 0,
                    isInMistakeBook = true,
                    lastMistakeAt = nowMillis
                )
                ReviewOutcome(
                    updatedProgress = updated,
                    requeueInSession = true,
                    requeueDelay = 2,
                    wasNewWord = wasNew,
                    graduatedFromMistakeBook = false
                )
            }

            RecallRating.FUZZY -> {
                val updated = current.copy(
                    status = MasteryStatus.LEARNING.name,
                    easeFactor = max(1.3, current.easeFactor - 0.15),
                    intervalDays = 1,
                    repetitions = max(1, current.repetitions),
                    nextReviewAt = nowMillis + DAY_MILLIS,
                    lastReviewedAt = nowMillis,
                    mistakeCount = current.mistakeCount + 1,
                    consecutiveCorrectInMistake = 0,
                    isInMistakeBook = true,
                    lastMistakeAt = nowMillis
                )
                ReviewOutcome(
                    updatedProgress = updated,
                    requeueInSession = true,
                    requeueDelay = 4,
                    wasNewWord = wasNew,
                    graduatedFromMistakeBook = false
                )
            }

            RecallRating.KNOWN -> {
                val nextInterval = when (current.repetitions) {
                    0 -> 1
                    1 -> 3
                    2 -> 7
                    else -> min(180, max(1, (current.intervalDays * current.easeFactor).roundToInt()))
                }
                val nextReps = current.repetitions + 1
                val nextEase = min(2.8, current.easeFactor + 0.05)
                val nextStatus = if (nextInterval >= 14 && nextReps >= 4) {
                    MasteryStatus.MASTERED.name
                } else {
                    MasteryStatus.REVIEW.name
                }

                var stillInMistakeBook = current.isInMistakeBook
                var nextStreak = current.consecutiveCorrectInMistake
                var graduated = false

                if (current.isInMistakeBook) {
                    nextStreak += 1
                    if (nextStreak >= safeGraduation) {
                        stillInMistakeBook = false
                        nextStreak = 0
                        graduated = true
                    }
                } else if (isMistakeDrill) {
                    nextStreak = 0
                }

                val updated = current.copy(
                    status = nextStatus,
                    easeFactor = nextEase,
                    intervalDays = nextInterval,
                    repetitions = nextReps,
                    nextReviewAt = nowMillis + nextInterval * DAY_MILLIS,
                    lastReviewedAt = nowMillis,
                    consecutiveCorrectInMistake = nextStreak,
                    isInMistakeBook = stillInMistakeBook
                )
                ReviewOutcome(
                    updatedProgress = updated,
                    requeueInSession = false,
                    requeueDelay = 0,
                    wasNewWord = wasNew,
                    graduatedFromMistakeBook = graduated
                )
            }
        }
    }
}
