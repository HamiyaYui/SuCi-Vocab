package com.suci.vocab.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface WordbookDao {
    @Query(
        """
        SELECT 
            wb.id,
            wb.builtinKey,
            wb.name,
            wb.category,
            wb.description,
            wb.isBuiltIn,
            wb.createdAt,
            COUNT(w.id) AS totalWords,
            SUM(CASE WHEN COALESCE(p.status, 'NEW') = 'MASTERED' THEN 1 ELSE 0 END) AS masteredWords,
            SUM(CASE WHEN COALESCE(p.status, 'NEW') IN ('LEARNING', 'REVIEW') THEN 1 ELSE 0 END) AS learningWords,
            SUM(CASE WHEN COALESCE(p.status, 'NEW') != 'NEW' AND COALESCE(p.nextReviewAt, 0) <= :nowMillis THEN 1 ELSE 0 END) AS dueWords,
            SUM(CASE WHEN COALESCE(p.isInMistakeBook, 0) = 1 THEN 1 ELSE 0 END) AS mistakeWords
        FROM wordbooks wb
        LEFT JOIN words w ON w.wordbookId = wb.id
        LEFT JOIN word_progress p ON p.wordId = w.id
        GROUP BY wb.id
        ORDER BY wb.isBuiltIn DESC, wb.createdAt ASC
        """
    )
    fun observeSummaries(nowMillis: Long): Flow<List<WordbookSummary>>

    @Query("SELECT * FROM wordbooks ORDER BY isBuiltIn DESC, createdAt ASC")
    suspend fun getAll(): List<WordbookEntity>

    @Query("SELECT * FROM wordbooks WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): WordbookEntity?

    @Query("SELECT * FROM wordbooks WHERE builtinKey = :builtinKey LIMIT 1")
    suspend fun getByBuiltinKey(builtinKey: String): WordbookEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(wordbook: WordbookEntity): Long

    @Update
    suspend fun update(wordbook: WordbookEntity)

    @Query("DELETE FROM wordbooks WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface WordDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(word: WordEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(words: List<WordEntity>): List<Long>

    @Update
    suspend fun update(word: WordEntity)

    @Query("DELETE FROM words WHERE id = :wordId")
    suspend fun deleteById(wordId: Long)

    @Query("UPDATE words SET note = :note WHERE id = :wordId")
    suspend fun updateNote(wordId: Long, note: String)

    @Query("SELECT * FROM words WHERE wordbookId = :wordbookId")
    suspend fun getEntitiesInWordbook(wordbookId: Long): List<WordEntity>

    @Query(
        """
        SELECT 
            w.*,
            COALESCE(p.status, 'NEW') AS status,
            COALESCE(p.easeFactor, 2.5) AS easeFactor,
            COALESCE(p.intervalDays, 0) AS intervalDays,
            COALESCE(p.repetitions, 0) AS repetitions,
            COALESCE(p.nextReviewAt, 0) AS nextReviewAt,
            p.lastReviewedAt AS lastReviewedAt,
            COALESCE(p.mistakeCount, 0) AS mistakeCount,
            COALESCE(p.consecutiveCorrectInMistake, 0) AS consecutiveCorrectInMistake,
            COALESCE(p.isInMistakeBook, 0) AS isInMistakeBook,
            p.lastMistakeAt AS lastMistakeAt,
            wb.name AS wordbookName
        FROM words w
        INNER JOIN wordbooks wb ON wb.id = w.wordbookId
        LEFT JOIN word_progress p ON p.wordId = w.id
        WHERE w.wordbookId = :wordbookId
        ORDER BY w.word COLLATE NOCASE ASC
        """
    )
    fun observeWordsInWordbook(wordbookId: Long): Flow<List<WordWithProgress>>

    @Query(
        """
        SELECT 
            w.*,
            COALESCE(p.status, 'NEW') AS status,
            COALESCE(p.easeFactor, 2.5) AS easeFactor,
            COALESCE(p.intervalDays, 0) AS intervalDays,
            COALESCE(p.repetitions, 0) AS repetitions,
            COALESCE(p.nextReviewAt, 0) AS nextReviewAt,
            p.lastReviewedAt AS lastReviewedAt,
            COALESCE(p.mistakeCount, 0) AS mistakeCount,
            COALESCE(p.consecutiveCorrectInMistake, 0) AS consecutiveCorrectInMistake,
            COALESCE(p.isInMistakeBook, 0) AS isInMistakeBook,
            p.lastMistakeAt AS lastMistakeAt,
            wb.name AS wordbookName
        FROM words w
        INNER JOIN wordbooks wb ON wb.id = w.wordbookId
        LEFT JOIN word_progress p ON p.wordId = w.id
        WHERE w.wordbookId = :wordbookId
        ORDER BY w.id ASC
        """
    )
    suspend fun getWordsInWordbook(wordbookId: Long): List<WordWithProgress>

    @Query(
        """
        SELECT 
            w.*,
            COALESCE(p.status, 'NEW') AS status,
            COALESCE(p.easeFactor, 2.5) AS easeFactor,
            COALESCE(p.intervalDays, 0) AS intervalDays,
            COALESCE(p.repetitions, 0) AS repetitions,
            COALESCE(p.nextReviewAt, 0) AS nextReviewAt,
            p.lastReviewedAt AS lastReviewedAt,
            COALESCE(p.mistakeCount, 0) AS mistakeCount,
            COALESCE(p.consecutiveCorrectInMistake, 0) AS consecutiveCorrectInMistake,
            COALESCE(p.isInMistakeBook, 0) AS isInMistakeBook,
            p.lastMistakeAt AS lastMistakeAt,
            wb.name AS wordbookName
        FROM words w
        INNER JOIN wordbooks wb ON wb.id = w.wordbookId
        LEFT JOIN word_progress p ON p.wordId = w.id
        WHERE w.wordbookId = :wordbookId
          AND COALESCE(p.status, 'NEW') != 'NEW'
          AND COALESCE(p.nextReviewAt, 0) <= :nowMillis
        ORDER BY p.isInMistakeBook DESC, p.nextReviewAt ASC
        LIMIT :limit
        """
    )
    suspend fun getDueReviewWords(wordbookId: Long, nowMillis: Long, limit: Int): List<WordWithProgress>

    @Query(
        """
        SELECT 
            w.*,
            COALESCE(p.status, 'NEW') AS status,
            COALESCE(p.easeFactor, 2.5) AS easeFactor,
            COALESCE(p.intervalDays, 0) AS intervalDays,
            COALESCE(p.repetitions, 0) AS repetitions,
            COALESCE(p.nextReviewAt, 0) AS nextReviewAt,
            p.lastReviewedAt AS lastReviewedAt,
            COALESCE(p.mistakeCount, 0) AS mistakeCount,
            COALESCE(p.consecutiveCorrectInMistake, 0) AS consecutiveCorrectInMistake,
            COALESCE(p.isInMistakeBook, 0) AS isInMistakeBook,
            p.lastMistakeAt AS lastMistakeAt,
            wb.name AS wordbookName
        FROM words w
        INNER JOIN wordbooks wb ON wb.id = w.wordbookId
        LEFT JOIN word_progress p ON p.wordId = w.id
        WHERE w.wordbookId = :wordbookId
          AND COALESCE(p.status, 'NEW') = 'NEW'
        ORDER BY w.id ASC
        LIMIT :limit
        """
    )
    suspend fun getNewWords(wordbookId: Long, limit: Int): List<WordWithProgress>

    @Query(
        """
        SELECT 
            w.*,
            COALESCE(p.status, 'NEW') AS status,
            COALESCE(p.easeFactor, 2.5) AS easeFactor,
            COALESCE(p.intervalDays, 0) AS intervalDays,
            COALESCE(p.repetitions, 0) AS repetitions,
            COALESCE(p.nextReviewAt, 0) AS nextReviewAt,
            p.lastReviewedAt AS lastReviewedAt,
            COALESCE(p.mistakeCount, 0) AS mistakeCount,
            COALESCE(p.consecutiveCorrectInMistake, 0) AS consecutiveCorrectInMistake,
            COALESCE(p.isInMistakeBook, 0) AS isInMistakeBook,
            p.lastMistakeAt AS lastMistakeAt,
            wb.name AS wordbookName
        FROM words w
        INNER JOIN wordbooks wb ON wb.id = w.wordbookId
        LEFT JOIN word_progress p ON p.wordId = w.id
        WHERE w.wordbookId = :wordbookId
          AND COALESCE(p.status, 'NEW') != 'NEW'
        ORDER BY COALESCE(p.lastReviewedAt, 0) ASC
        LIMIT :limit
        """
    )
    suspend fun getLearnedWordsForExtraReview(wordbookId: Long, limit: Int): List<WordWithProgress>

    @Query(
        """
        SELECT DISTINCT meaning FROM words
        WHERE id != :excludeWordId AND meaning != :excludeMeaning AND LENGTH(TRIM(meaning)) > 0
        ORDER BY RANDOM()
        LIMIT :limit
        """
    )
    suspend fun getRandomDistractorMeanings(
        excludeWordId: Long,
        excludeMeaning: String,
        limit: Int
    ): List<String>

    @Query(
        """
        SELECT 
            w.*,
            COALESCE(p.status, 'NEW') AS status,
            COALESCE(p.easeFactor, 2.5) AS easeFactor,
            COALESCE(p.intervalDays, 0) AS intervalDays,
            COALESCE(p.repetitions, 0) AS repetitions,
            COALESCE(p.nextReviewAt, 0) AS nextReviewAt,
            p.lastReviewedAt AS lastReviewedAt,
            COALESCE(p.mistakeCount, 0) AS mistakeCount,
            COALESCE(p.consecutiveCorrectInMistake, 0) AS consecutiveCorrectInMistake,
            COALESCE(p.isInMistakeBook, 0) AS isInMistakeBook,
            p.lastMistakeAt AS lastMistakeAt,
            wb.name AS wordbookName
        FROM words w
        INNER JOIN wordbooks wb ON wb.id = w.wordbookId
        LEFT JOIN word_progress p ON p.wordId = w.id
        WHERE w.id = :wordId
        LIMIT 1
        """
    )
    suspend fun getWordWithProgressById(wordId: Long): WordWithProgress?
}

@Dao
interface ProgressDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(progress: WordProgressEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIgnore(progressList: List<WordProgressEntity>)

    @Query("SELECT * FROM word_progress WHERE wordId = :wordId LIMIT 1")
    suspend fun getByWordId(wordId: Long): WordProgressEntity?

    @Query(
        """
        SELECT 
            w.*,
            COALESCE(p.status, 'NEW') AS status,
            COALESCE(p.easeFactor, 2.5) AS easeFactor,
            COALESCE(p.intervalDays, 0) AS intervalDays,
            COALESCE(p.repetitions, 0) AS repetitions,
            COALESCE(p.nextReviewAt, 0) AS nextReviewAt,
            p.lastReviewedAt AS lastReviewedAt,
            COALESCE(p.mistakeCount, 0) AS mistakeCount,
            COALESCE(p.consecutiveCorrectInMistake, 0) AS consecutiveCorrectInMistake,
            COALESCE(p.isInMistakeBook, 0) AS isInMistakeBook,
            p.lastMistakeAt AS lastMistakeAt,
            wb.name AS wordbookName
        FROM words w
        INNER JOIN wordbooks wb ON wb.id = w.wordbookId
        INNER JOIN word_progress p ON p.wordId = w.id
        WHERE p.isInMistakeBook = 1
        ORDER BY p.mistakeCount DESC, COALESCE(p.lastMistakeAt, 0) DESC
        """
    )
    fun observeAllMistakes(): Flow<List<WordWithProgress>>

    @Query("SELECT COUNT(*) FROM word_progress WHERE isInMistakeBook = 1")
    fun observeMistakeCount(): Flow<Int>

    @Query(
        """
        SELECT 
            w.*,
            COALESCE(p.status, 'NEW') AS status,
            COALESCE(p.easeFactor, 2.5) AS easeFactor,
            COALESCE(p.intervalDays, 0) AS intervalDays,
            COALESCE(p.repetitions, 0) AS repetitions,
            COALESCE(p.nextReviewAt, 0) AS nextReviewAt,
            p.lastReviewedAt AS lastReviewedAt,
            COALESCE(p.mistakeCount, 0) AS mistakeCount,
            COALESCE(p.consecutiveCorrectInMistake, 0) AS consecutiveCorrectInMistake,
            COALESCE(p.isInMistakeBook, 0) AS isInMistakeBook,
            p.lastMistakeAt AS lastMistakeAt,
            wb.name AS wordbookName
        FROM words w
        INNER JOIN wordbooks wb ON wb.id = w.wordbookId
        INNER JOIN word_progress p ON p.wordId = w.id
        WHERE p.isInMistakeBook = 1
          AND (:wordbookId IS NULL OR w.wordbookId = :wordbookId)
          AND (:minMistakes <= 1 OR p.mistakeCount >= :minMistakes)
        ORDER BY p.mistakeCount DESC, COALESCE(p.lastMistakeAt, 0) DESC
        """
    )
    suspend fun getMistakeWords(wordbookId: Long?, minMistakes: Int): List<WordWithProgress>

    @Query(
        """
        UPDATE word_progress
        SET isInMistakeBook = 0,
            consecutiveCorrectInMistake = 0
        WHERE wordId = :wordId
        """
    )
    suspend fun markGraduated(wordId: Long)
}

@Dao
interface StudyLogDao {
    @Query("SELECT * FROM study_logs WHERE dateKey = :dateKey LIMIT 1")
    fun observeByDate(dateKey: String): Flow<StudyLogEntity?>

    @Query("SELECT * FROM study_logs WHERE dateKey = :dateKey LIMIT 1")
    suspend fun getByDate(dateKey: String): StudyLogEntity?

    @Query("SELECT * FROM study_logs WHERE dateKey >= :sinceDateKey ORDER BY dateKey ASC")
    fun observeSince(sinceDateKey: String): Flow<List<StudyLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(log: StudyLogEntity)
}
