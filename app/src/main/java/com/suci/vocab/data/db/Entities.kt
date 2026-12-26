package com.suci.vocab.data.db

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

enum class WordbookCategory(val label: String) {
    JUNIOR_HIGH("初中"),
    SENIOR_HIGH("高中"),
    CET4("四级"),
    CET6("六级"),
    CUSTOM("自定义");

    companion object {
        fun fromCode(code: String): WordbookCategory {
            return entries.firstOrNull { it.name.equals(code, ignoreCase = true) } ?: CUSTOM
        }
    }
}

enum class MasteryStatus(val label: String) {
    NEW("未学"),
    LEARNING("学习中"),
    REVIEW("复习中"),
    MASTERED("已掌握");

    companion object {
        fun fromCode(code: String?): MasteryStatus {
            return entries.firstOrNull { it.name.equals(code, ignoreCase = true) } ?: NEW
        }
    }
}

@Entity(
    tableName = "wordbooks",
    indices = [Index(value = ["builtinKey"], unique = true)]
)
data class WordbookEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val builtinKey: String? = null,
    val name: String,
    val category: String = WordbookCategory.CUSTOM.name,
    val description: String = "",
    val isBuiltIn: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "words",
    foreignKeys = [
        ForeignKey(
            entity = WordbookEntity::class,
            parentColumns = ["id"],
            childColumns = ["wordbookId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["wordbookId"]),
        Index(value = ["wordbookId", "word"])
    ]
)
data class WordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val wordbookId: Long,
    val word: String,
    val phonetic: String = "",
    val partOfSpeech: String = "",
    val meaning: String,
    val exampleEn: String = "",
    val exampleZh: String = "",
    val note: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "word_progress",
    foreignKeys = [
        ForeignKey(
            entity = WordEntity::class,
            parentColumns = ["id"],
            childColumns = ["wordId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["status"]),
        Index(value = ["isInMistakeBook"]),
        Index(value = ["nextReviewAt"])
    ]
)
data class WordProgressEntity(
    @PrimaryKey val wordId: Long,
    val status: String = MasteryStatus.NEW.name,
    val easeFactor: Double = 2.5,
    val intervalDays: Int = 0,
    val repetitions: Int = 0,
    val nextReviewAt: Long = 0L,
    val lastReviewedAt: Long? = null,
    val mistakeCount: Int = 0,
    val consecutiveCorrectInMistake: Int = 0,
    val isInMistakeBook: Boolean = false,
    val lastMistakeAt: Long? = null
)

@Entity(tableName = "study_logs")
data class StudyLogEntity(
    @PrimaryKey val dateKey: String,
    val newWordsCount: Int = 0,
    val reviewedWordsCount: Int = 0,
    val mistakeReviewedCount: Int = 0
)

data class WordWithProgress(
    @Embedded val word: WordEntity,
    val status: String,
    val easeFactor: Double,
    val intervalDays: Int,
    val repetitions: Int,
    val nextReviewAt: Long,
    val lastReviewedAt: Long?,
    val mistakeCount: Int,
    val consecutiveCorrectInMistake: Int,
    val isInMistakeBook: Boolean,
    val lastMistakeAt: Long?,
    val wordbookName: String
) {
    val masteryStatus: MasteryStatus
        get() = MasteryStatus.fromCode(status)

    fun toProgressEntity(): WordProgressEntity = WordProgressEntity(
        wordId = word.id,
        status = status,
        easeFactor = easeFactor,
        intervalDays = intervalDays,
        repetitions = repetitions,
        nextReviewAt = nextReviewAt,
        lastReviewedAt = lastReviewedAt,
        mistakeCount = mistakeCount,
        consecutiveCorrectInMistake = consecutiveCorrectInMistake,
        isInMistakeBook = isInMistakeBook,
        lastMistakeAt = lastMistakeAt
    )
}

data class WordbookSummary(
    val id: Long,
    val builtinKey: String?,
    val name: String,
    val category: String,
    val description: String,
    val isBuiltIn: Boolean,
    val createdAt: Long,
    val totalWords: Int,
    val masteredWords: Int,
    val learningWords: Int,
    val dueWords: Int,
    val mistakeWords: Int
) {
    val categoryEnum: WordbookCategory
        get() = WordbookCategory.fromCode(category)

    val masteryFraction: Float
        get() = if (totalWords <= 0) 0f else masteredWords.toFloat() / totalWords.toFloat()

    val newWords: Int
        get() = (totalWords - masteredWords - learningWords).coerceAtLeast(0)
}
