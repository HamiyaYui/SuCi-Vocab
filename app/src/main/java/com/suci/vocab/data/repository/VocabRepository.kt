package com.suci.vocab.data.repository

import android.content.Context
import androidx.room.withTransaction
import com.suci.vocab.data.db.StudyLogEntity
import com.suci.vocab.data.db.SuCiDatabase
import com.suci.vocab.data.db.WordEntity
import com.suci.vocab.data.db.WordProgressEntity
import com.suci.vocab.data.db.WordWithProgress
import com.suci.vocab.data.db.WordbookCategory
import com.suci.vocab.data.db.WordbookEntity
import com.suci.vocab.data.db.WordbookSummary
import com.suci.vocab.data.prefs.ThemeMode
import com.suci.vocab.data.prefs.TtsAccent
import com.suci.vocab.data.prefs.UserPreferences
import com.suci.vocab.data.prefs.UserSettings
import com.suci.vocab.domain.RecallRating
import com.suci.vocab.domain.ReviewOutcome
import com.suci.vocab.domain.SessionType
import com.suci.vocab.domain.SpacedRepetitionEngine
import com.suci.vocab.domain.importer.AnkiApkgParser
import com.suci.vocab.domain.importer.CsvTsvParser
import com.suci.vocab.domain.importer.DuplicateStrategy
import com.suci.vocab.domain.importer.ImportFormat
import com.suci.vocab.domain.importer.ImportedWordCandidate
import com.suci.vocab.domain.importer.ParsedImportResult
import com.suci.vocab.domain.importer.UniversalWordbookImporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter

data class ImportCommitSummary(
    val targetWordbookId: Long,
    val addedCount: Int,
    val updatedCount: Int,
    val skippedCount: Int
)

class VocabRepository(
    private val context: Context,
    private val database: SuCiDatabase,
    private val prefs: UserPreferences
) {
    private val dateFormatter = DateTimeFormatter.ISO_LOCAL_DATE

    val settingsFlow: Flow<UserSettings> = prefs.settingsFlow

    fun observeWordbookSummaries(): Flow<List<WordbookSummary>> =
        database.wordbookDao().observeSummaries(System.currentTimeMillis())

    fun observeWordsInWordbook(wordbookId: Long): Flow<List<WordWithProgress>> =
        database.wordDao().observeWordsInWordbook(wordbookId)

    fun observeAllMistakes(): Flow<List<WordWithProgress>> =
        database.progressDao().observeAllMistakes()

    fun observeMistakeCount(): Flow<Int> =
        database.progressDao().observeMistakeCount()

    fun observeTodayLog(): Flow<StudyLogEntity?> =
        database.studyLogDao().observeByDate(todayKey())

    fun observeLast7DaysLogs(): Flow<List<StudyLogEntity>> {
        val since = LocalDate.now().minusDays(6).format(dateFormatter)
        return database.studyLogDao().observeSince(since)
    }

    suspend fun getAllWordbooks(): List<WordbookEntity> = database.wordbookDao().getAll()

    suspend fun getWordsForSession(
        sessionType: SessionType,
        wordbookId: Long?,
        onlyHighFrequencyMistakes: Boolean = false
    ): List<WordWithProgress> = withContext(Dispatchers.IO) {
        val settings = prefs.settingsFlow.first()
        val now = System.currentTimeMillis()
        val todayLog = database.studyLogDao().getByDate(todayKey())
        val learnedNewToday = todayLog?.newWordsCount ?: 0
        val remainingNewToday = (settings.dailyNewTarget - learnedNewToday).coerceAtLeast(0)

        when (sessionType) {
            SessionType.NEW_LEARN -> {
                val targetBookId = wordbookId ?: return@withContext emptyList()
                val newLimit = if (remainingNewToday > 0) remainingNewToday else settings.dailyNewTarget
                database.wordDao().getNewWords(targetBookId, newLimit)
            }
            SessionType.MIXED_REVIEW -> {
                val targetBookId = wordbookId ?: return@withContext emptyList()
                val due = database.wordDao().getDueReviewWords(targetBookId, now, settings.dailyReviewLimit)
                if (due.isNotEmpty()) {
                    due.shuffled()
                } else {
                    database.wordDao().getLearnedWordsForExtraReview(targetBookId, settings.dailyNewTarget).shuffled()
                }
            }
            SessionType.MISTAKE_DRILL -> {
                database.progressDao().getMistakeWords(
                    wordbookId = wordbookId,
                    minMistakes = if (onlyHighFrequencyMistakes) 3 else 1
                ).shuffled()
            }
            SessionType.WORDBOOK_PRACTICE -> {
                val targetBookId = wordbookId ?: return@withContext emptyList()
                database.wordDao().getWordsInWordbook(targetBookId).shuffled()
            }
        }
    }

    suspend fun getWordsForMatchGame(
        wordbookId: Long?,
        onlyMistakes: Boolean
    ): List<WordWithProgress> = withContext(Dispatchers.IO) {
        if (onlyMistakes) {
            database.progressDao().getMistakeWords(wordbookId = wordbookId, minMistakes = 1).shuffled()
        } else {
            val targetId = wordbookId ?: database.wordbookDao().getAll().firstOrNull()?.id
                ?: return@withContext emptyList()
            database.wordDao().getWordsInWordbook(targetId).shuffled()
        }
    }

    suspend fun recordNewLearn(
        wordWithProgress: WordWithProgress,
        markAsDifficult: Boolean
    ): ReviewOutcome = withContext(Dispatchers.IO) {
        val current = database.progressDao().getByWordId(wordWithProgress.word.id)
            ?: wordWithProgress.toProgressEntity()
        val outcome = SpacedRepetitionEngine.evaluateNewLearn(
            current = current,
            markAsDifficult = markAsDifficult
        )
        database.withTransaction {
            database.progressDao().upsert(outcome.updatedProgress)
            val key = todayKey()
            val log = database.studyLogDao().getByDate(key) ?: StudyLogEntity(dateKey = key)
            val updatedLog = if (outcome.wasNewWord) {
                log.copy(newWordsCount = log.newWordsCount + 1)
            } else {
                log
            }
            database.studyLogDao().upsert(updatedLog)
        }
        outcome
    }

    suspend fun getDistractorMeanings(wordId: Long, correctMeaning: String, count: Int = 3): List<String> =
        withContext(Dispatchers.IO) {
            database.wordDao().getRandomDistractorMeanings(wordId, correctMeaning, count)
        }

    suspend fun recordReview(
        wordWithProgress: WordWithProgress,
        rating: RecallRating,
        isMistakeDrill: Boolean
    ): ReviewOutcome = withContext(Dispatchers.IO) {
        val settings = prefs.settingsFlow.first()
        val current = database.progressDao().getByWordId(wordWithProgress.word.id)
            ?: wordWithProgress.toProgressEntity()
        val outcome = SpacedRepetitionEngine.evaluate(
            current = current,
            rating = rating,
            isMistakeDrill = isMistakeDrill,
            graduationStreak = settings.mistakeGraduationStreak
        )

        database.withTransaction {
            database.progressDao().upsert(outcome.updatedProgress)
            val key = todayKey()
            val log = database.studyLogDao().getByDate(key) ?: StudyLogEntity(dateKey = key)
            val updatedLog = when {
                isMistakeDrill -> log.copy(mistakeReviewedCount = log.mistakeReviewedCount + 1)
                outcome.wasNewWord -> log.copy(newWordsCount = log.newWordsCount + 1)
                else -> log.copy(reviewedWordsCount = log.reviewedWordsCount + 1)
            }
            database.studyLogDao().upsert(updatedLog)
        }
        outcome
    }

    suspend fun markMistakeGraduated(wordId: Long) = withContext(Dispatchers.IO) {
        database.progressDao().markGraduated(wordId)
    }

    suspend fun toggleMistakeMembership(word: WordWithProgress, addToMistake: Boolean) =
        withContext(Dispatchers.IO) {
            val current = database.progressDao().getByWordId(word.word.id) ?: word.toProgressEntity()
            val updated = if (addToMistake) {
                current.copy(
                    isInMistakeBook = true,
                    mistakeCount = (current.mistakeCount + 1).coerceAtLeast(1),
                    consecutiveCorrectInMistake = 0,
                    lastMistakeAt = System.currentTimeMillis()
                )
            } else {
                current.copy(
                    isInMistakeBook = false,
                    consecutiveCorrectInMistake = 0
                )
            }
            database.progressDao().upsert(updated)
        }

    suspend fun updateWordNote(wordId: Long, note: String) = withContext(Dispatchers.IO) {
        database.wordDao().updateNote(wordId, note.trim())
    }

    suspend fun deleteWord(wordId: Long) = withContext(Dispatchers.IO) {
        database.wordDao().deleteById(wordId)
    }

    suspend fun addManualWord(
        wordbookId: Long,
        word: String,
        phonetic: String,
        pos: String,
        meaning: String,
        exampleEn: String,
        exampleZh: String
    ) = withContext(Dispatchers.IO) {
        database.withTransaction {
            val id = database.wordDao().insert(
                WordEntity(
                    wordbookId = wordbookId,
                    word = word.trim(),
                    phonetic = phonetic.trim(),
                    partOfSpeech = pos.trim(),
                    meaning = meaning.trim(),
                    exampleEn = exampleEn.trim(),
                    exampleZh = exampleZh.trim()
                )
            )
            database.progressDao().upsert(WordProgressEntity(wordId = id))
        }
    }

    suspend fun deleteWordbook(wordbookId: Long) = withContext(Dispatchers.IO) {
        database.wordbookDao().deleteById(wordbookId)
        val settings = prefs.settingsFlow.first()
        if (settings.activeWordbookId == wordbookId) {
            prefs.setActiveWordbookId(-1L)
        }
    }

    suspend fun parseImportBytes(fileName: String, bytes: ByteArray): ParsedImportResult =
        withContext(Dispatchers.IO) {
            val ext = fileName.substringAfterLast('.', "").lowercase()
            if (ext == "apkg") {
                val (preview, warnings) = AnkiApkgParser.parseApkgBytes(context, bytes)
                val candidates = CsvTsvParser.applyColumnMapping(preview, preview.suggestedMapping)
                ParsedImportResult(
                    format = ImportFormat.ANKI_APKG,
                    detectedCharset = "SQLite / APKG",
                    candidates = candidates,
                    tabularPreview = preview,
                    suggestedBookName = fileName.substringBeforeLast('.').trim().takeIf { it.isNotEmpty() },
                    warnings = warnings
                )
            } else {
                UniversalWordbookImporter.parseBytes(fileName, bytes)
            }
        }

    suspend fun parsePastedImport(text: String): ParsedImportResult =
        withContext(Dispatchers.IO) {
            UniversalWordbookImporter.parsePastedText(text)
        }

    suspend fun commitImport(
        candidates: List<ImportedWordCandidate>,
        newWordbookName: String,
        category: WordbookCategory,
        mergeIntoWordbookId: Long?,
        duplicateStrategy: DuplicateStrategy
    ): ImportCommitSummary = withContext(Dispatchers.IO) {
        val cleaned = candidates
            .map {
                it.copy(
                    word = it.word.trim(),
                    phonetic = it.phonetic.trim(),
                    partOfSpeech = it.partOfSpeech.trim(),
                    meaning = it.meaning.trim(),
                    exampleEn = it.exampleEn.trim(),
                    exampleZh = it.exampleZh.trim()
                )
            }
            .filter { it.word.isNotEmpty() }

        database.withTransaction {
            val targetId = mergeIntoWordbookId ?: database.wordbookDao().insert(
                WordbookEntity(
                    builtinKey = null,
                    name = newWordbookName.trim().ifEmpty { "自定义词库" },
                    category = category.name,
                    description = "用户导入词库（共 ${cleaned.size} 词）",
                    isBuiltIn = false,
                    createdAt = System.currentTimeMillis()
                )
            )

            val existingMap = database.wordDao()
                .getEntitiesInWordbook(targetId)
                .associateBy { it.word.lowercase() }
                .toMutableMap()

            val toInsert = mutableListOf<WordEntity>()
            var updatedCount = 0
            var skippedCount = 0

            val seenInBatch = mutableSetOf<String>()
            cleaned.forEach { item ->
                val key = item.word.lowercase()
                if (!seenInBatch.add(key)) {
                    skippedCount++
                    return@forEach
                }
                val existing = existingMap[key]
                if (existing != null) {
                    if (duplicateStrategy == DuplicateStrategy.OVERWRITE) {
                        database.wordDao().update(
                            existing.copy(
                                phonetic = item.phonetic.ifEmpty { existing.phonetic },
                                partOfSpeech = item.partOfSpeech.ifEmpty { existing.partOfSpeech },
                                meaning = item.meaning.ifEmpty { existing.meaning },
                                exampleEn = item.exampleEn.ifEmpty { existing.exampleEn },
                                exampleZh = item.exampleZh.ifEmpty { existing.exampleZh }
                            )
                        )
                        updatedCount++
                    } else {
                        skippedCount++
                    }
                } else {
                    toInsert.add(
                        WordEntity(
                            wordbookId = targetId,
                            word = item.word,
                            phonetic = item.phonetic,
                            partOfSpeech = item.partOfSpeech,
                            meaning = item.meaning,
                            exampleEn = item.exampleEn,
                            exampleZh = item.exampleZh
                        )
                    )
                }
            }

            if (toInsert.isNotEmpty()) {
                val ids = database.wordDao().insertAll(toInsert)
                database.progressDao().insertAllIgnore(ids.map { WordProgressEntity(wordId = it) })
            }

            ImportCommitSummary(
                targetWordbookId = targetId,
                addedCount = toInsert.size,
                updatedCount = updatedCount,
                skippedCount = skippedCount
            )
        }
    }

    suspend fun exportWordbookToCsv(wordbookId: Long): String = withContext(Dispatchers.IO) {
        val words = database.wordDao().getWordsInWordbook(wordbookId)
        buildCsv(words)
    }

    suspend fun exportMistakesToCsv(): String = withContext(Dispatchers.IO) {
        val mistakes = database.progressDao().getMistakeWords(wordbookId = null, minMistakes = 1)
        buildCsv(mistakes, includeMistakeCount = true)
    }

    private fun buildCsv(words: List<WordWithProgress>, includeMistakeCount: Boolean = false): String {
        val sb = StringBuilder()
        sb.append('\uFEFF') // UTF-8 BOM for Excel friendliness
        if (includeMistakeCount) {
            sb.appendLine("单词,音标,词性,释义,例句,例句翻译,错误次数,所属词库")
        } else {
            sb.appendLine("单词,音标,词性,释义,例句,例句翻译")
        }
        words.forEach { item ->
            val w = item.word
            val base = listOf(
                w.word,
                w.phonetic,
                w.partOfSpeech,
                w.meaning,
                w.exampleEn,
                w.exampleZh
            )
            val cols = if (includeMistakeCount) {
                base + listOf(item.mistakeCount.toString(), item.wordbookName)
            } else {
                base
            }
            sb.appendLine(cols.joinToString(",") { CsvTsvParser.escapeCsvField(it) })
        }
        return sb.toString()
    }

    suspend fun setActiveWordbookId(id: Long) = prefs.setActiveWordbookId(id)
    suspend fun setDailyNewTarget(target: Int) = prefs.setDailyNewTarget(target)
    suspend fun setMistakeGraduationStreak(streak: Int) = prefs.setMistakeGraduationStreak(streak)
    suspend fun setDefaultStudyMode(mode: String) = prefs.setDefaultStudyMode(mode)
    suspend fun setAutoPronounce(enabled: Boolean) = prefs.setAutoPronounce(enabled)
    suspend fun setPreferOnlineAudio(enabled: Boolean) = prefs.setPreferOnlineAudio(enabled)
    suspend fun setTtsAccent(accent: TtsAccent) = prefs.setTtsAccent(accent)
    suspend fun setThemeMode(mode: ThemeMode) = prefs.setThemeMode(mode)
    suspend fun setShowPhoneticOnFront(show: Boolean) = prefs.setShowPhoneticOnFront(show)

    private fun todayKey(): String = LocalDate.now().format(dateFormatter)
}
