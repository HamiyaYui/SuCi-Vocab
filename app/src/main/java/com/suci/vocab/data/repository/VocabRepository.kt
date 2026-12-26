package com.suci.vocab.data.repository

import android.content.Context
import androidx.room.withTransaction
import com.suci.vocab.data.db.ProfileSummary
import com.suci.vocab.data.db.StudyLogEntity
import com.suci.vocab.data.db.SuCiDatabase
import com.suci.vocab.data.db.UserProfileEntity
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
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter

data class ImportCommitSummary(
    val targetWordbookId: Long,
    val addedCount: Int,
    val updatedCount: Int,
    val skippedCount: Int
)

data class PhotoScanCommitItem(
    val candidate: ImportedWordCandidate,
    val matchedWordId: Long? = null
)

data class PhotoScanCommitSummary(
    val targetWordbookId: Long?,
    val matchedExistingCount: Int,
    val addedCount: Int,
    val updatedCount: Int,
    val skippedCount: Int
)

@OptIn(ExperimentalCoroutinesApi::class)
class VocabRepository(
    private val context: Context,
    private val database: SuCiDatabase,
    private val prefs: UserPreferences
) {
    private val dateFormatter = DateTimeFormatter.ISO_LOCAL_DATE

    val settingsFlow: Flow<UserSettings> = prefs.settingsFlow

    private val activeProfileIdFlow: Flow<Long> = prefs.settingsFlow
        .map { it.activeProfileId }
        .distinctUntilChanged()

    // ----- Multi-user / Student Profiles -----

    fun observeProfileSummaries(): Flow<List<ProfileSummary>> =
        database.profileDao().observeSummaries()

    fun observeActiveProfile(): Flow<UserProfileEntity?> =
        activeProfileIdFlow.flatMapLatest { pid ->
            database.profileDao().observeById(pid).map { entity ->
                entity ?: database.profileDao().getAll().firstOrNull()
            }
        }

    suspend fun resolveActiveProfileId(): Long = withContext(Dispatchers.IO) {
        val currentId = prefs.settingsFlow.first().activeProfileId
        val existing = database.profileDao().getById(currentId)
        if (existing != null) {
            existing.id
        } else {
            val fallback = database.profileDao().getAll().firstOrNull()
                ?: database.profileDao().insert(
                    UserProfileEntity(
                        id = 1L,
                        name = "默认用户",
                        note = "",
                        activeWordbookId = -1L,
                        createdAt = System.currentTimeMillis()
                    )
                ).let { newId -> UserProfileEntity(id = newId, name = "默认用户") }
            prefs.setActiveProfileId(fallback.id)
            prefs.setActiveWordbookId(fallback.activeWordbookId)
            fallback.id
        }
    }

    suspend fun switchProfile(profileId: Long): UserProfileEntity? = withContext(Dispatchers.IO) {
        val target = database.profileDao().getById(profileId) ?: return@withContext null
        prefs.setActiveProfileId(target.id)
        prefs.setActiveWordbookId(target.activeWordbookId)
        target
    }

    suspend fun createProfile(
        name: String,
        note: String = "",
        switchImmediately: Boolean = true
    ): UserProfileEntity = withContext(Dispatchers.IO) {
        val currentBookId = prefs.settingsFlow.first().activeWordbookId
        val profile = UserProfileEntity(
            name = name.trim().ifEmpty { "新学生" },
            note = note.trim(),
            activeWordbookId = currentBookId,
            createdAt = System.currentTimeMillis()
        )
        val newId = database.profileDao().insert(profile)
        val created = profile.copy(id = newId)
        if (switchImmediately) {
            prefs.setActiveProfileId(created.id)
            prefs.setActiveWordbookId(created.activeWordbookId)
        }
        created
    }

    suspend fun updateProfile(profileId: Long, name: String, note: String) = withContext(Dispatchers.IO) {
        val current = database.profileDao().getById(profileId) ?: return@withContext
        val cleanName = name.trim().ifEmpty { current.name }
        database.profileDao().update(current.copy(name = cleanName, note = note.trim()))
    }

    suspend fun resetProfileProgress(profileId: Long) = withContext(Dispatchers.IO) {
        database.withTransaction {
            database.profileDao().deleteProgressForProfile(profileId)
            database.profileDao().deleteLogsForProfile(profileId)
        }
    }

    suspend fun deleteProfile(profileId: Long): Boolean = withContext(Dispatchers.IO) {
        if (database.profileDao().count() <= 1) {
            return@withContext false
        }
        val activeId = prefs.settingsFlow.first().activeProfileId
        database.profileDao().deleteById(profileId)
        if (activeId == profileId) {
            val fallback = database.profileDao().getAll().firstOrNull()
            if (fallback != null) {
                prefs.setActiveProfileId(fallback.id)
                prefs.setActiveWordbookId(fallback.activeWordbookId)
            }
        }
        true
    }

    // ----- Reactive Queries (scoped to active profile) -----

    fun observeWordbookSummaries(): Flow<List<WordbookSummary>> =
        activeProfileIdFlow.flatMapLatest { pid ->
            database.wordbookDao().observeSummaries(pid, System.currentTimeMillis())
        }

    fun observeWordsInWordbook(wordbookId: Long): Flow<List<WordWithProgress>> =
        activeProfileIdFlow.flatMapLatest { pid ->
            database.wordDao().observeWordsInWordbook(wordbookId, pid)
        }

    fun observeAllMistakes(): Flow<List<WordWithProgress>> =
        activeProfileIdFlow.flatMapLatest { pid ->
            database.progressDao().observeAllMistakes(pid)
        }

    fun observeMistakeCount(): Flow<Int> =
        activeProfileIdFlow.flatMapLatest { pid ->
            database.progressDao().observeMistakeCount(pid)
        }

    fun observeTodayLog(): Flow<StudyLogEntity?> =
        activeProfileIdFlow.flatMapLatest { pid ->
            database.studyLogDao().observeByDate(pid, todayKey())
        }

    fun observeLast7DaysLogs(): Flow<List<StudyLogEntity>> {
        val since = LocalDate.now().minusDays(6).format(dateFormatter)
        return activeProfileIdFlow.flatMapLatest { pid ->
            database.studyLogDao().observeSince(pid, since)
        }
    }

    suspend fun getAllWordbooks(): List<WordbookEntity> = database.wordbookDao().getAll()

    suspend fun getWordsForSession(
        sessionType: SessionType,
        wordbookId: Long?,
        onlyHighFrequencyMistakes: Boolean = false
    ): List<WordWithProgress> = withContext(Dispatchers.IO) {
        val pid = resolveActiveProfileId()
        val settings = prefs.settingsFlow.first()
        val now = System.currentTimeMillis()
        val todayLog = database.studyLogDao().getByDate(pid, todayKey())
        val learnedNewToday = todayLog?.newWordsCount ?: 0
        val remainingNewToday = (settings.dailyNewTarget - learnedNewToday).coerceAtLeast(0)

        when (sessionType) {
            SessionType.NEW_LEARN -> {
                val targetBookId = wordbookId ?: return@withContext emptyList()
                val newLimit = if (remainingNewToday > 0) remainingNewToday else settings.dailyNewTarget
                database.wordDao().getNewWords(targetBookId, pid, newLimit)
            }
            SessionType.MIXED_REVIEW -> {
                val targetBookId = wordbookId ?: return@withContext emptyList()
                val due = database.wordDao().getDueReviewWords(targetBookId, pid, now, settings.dailyReviewLimit)
                if (due.isNotEmpty()) {
                    due.shuffled()
                } else {
                    database.wordDao().getLearnedWordsForExtraReview(targetBookId, pid, settings.dailyNewTarget).shuffled()
                }
            }
            SessionType.MISTAKE_DRILL -> {
                database.progressDao().getMistakeWords(
                    profileId = pid,
                    wordbookId = wordbookId,
                    minMistakes = if (onlyHighFrequencyMistakes) 3 else 1
                ).shuffled()
            }
            SessionType.WORDBOOK_PRACTICE -> {
                val targetBookId = wordbookId ?: return@withContext emptyList()
                database.wordDao().getWordsInWordbook(targetBookId, pid).shuffled()
            }
        }
    }

    suspend fun getWordsForMatchGame(
        wordbookId: Long?,
        onlyMistakes: Boolean
    ): List<WordWithProgress> = withContext(Dispatchers.IO) {
        val pid = resolveActiveProfileId()
        if (onlyMistakes) {
            database.progressDao().getMistakeWords(profileId = pid, wordbookId = wordbookId, minMistakes = 1).shuffled()
        } else {
            val targetId = wordbookId ?: database.wordbookDao().getAll().firstOrNull()?.id
                ?: return@withContext emptyList()
            database.wordDao().getWordsInWordbook(targetId, pid).shuffled()
        }
    }

    suspend fun recordNewLearn(
        wordWithProgress: WordWithProgress,
        markAsDifficult: Boolean
    ): ReviewOutcome = withContext(Dispatchers.IO) {
        val pid = resolveActiveProfileId()
        val current = database.progressDao().getByWordId(pid, wordWithProgress.word.id)
            ?: wordWithProgress.toProgressEntity(pid)
        val outcome = SpacedRepetitionEngine.evaluateNewLearn(
            current = current,
            markAsDifficult = markAsDifficult
        )
        database.withTransaction {
            database.progressDao().upsert(outcome.updatedProgress.copy(profileId = pid))
            val key = todayKey()
            val log = database.studyLogDao().getByDate(pid, key) ?: StudyLogEntity(profileId = pid, dateKey = key)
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
        val pid = resolveActiveProfileId()
        val settings = prefs.settingsFlow.first()
        val current = database.progressDao().getByWordId(pid, wordWithProgress.word.id)
            ?: wordWithProgress.toProgressEntity(pid)
        val outcome = SpacedRepetitionEngine.evaluate(
            current = current,
            rating = rating,
            isMistakeDrill = isMistakeDrill,
            graduationStreak = settings.mistakeGraduationStreak
        )

        database.withTransaction {
            database.progressDao().upsert(outcome.updatedProgress.copy(profileId = pid))
            val key = todayKey()
            val log = database.studyLogDao().getByDate(pid, key) ?: StudyLogEntity(profileId = pid, dateKey = key)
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
        val pid = resolveActiveProfileId()
        database.progressDao().markGraduated(pid, wordId)
    }

    suspend fun toggleMistakeMembership(word: WordWithProgress, addToMistake: Boolean) =
        withContext(Dispatchers.IO) {
            val pid = resolveActiveProfileId()
            val current = database.progressDao().getByWordId(pid, word.word.id)
                ?: word.toProgressEntity(pid)
            val updated = if (addToMistake) {
                current.copy(
                    profileId = pid,
                    isInMistakeBook = true,
                    mistakeCount = (current.mistakeCount + 1).coerceAtLeast(1),
                    consecutiveCorrectInMistake = 0,
                    lastMistakeAt = System.currentTimeMillis()
                )
            } else {
                current.copy(
                    profileId = pid,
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
        database.wordDao().insert(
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
    }

    suspend fun deleteWordbook(wordbookId: Long) = withContext(Dispatchers.IO) {
        database.withTransaction {
            database.wordbookDao().deleteById(wordbookId)
            database.profileDao().clearActiveWordbookForBook(wordbookId)
        }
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
                database.wordDao().insertAll(toInsert)
            }

            ImportCommitSummary(
                targetWordbookId = targetId,
                addedCount = toInsert.size,
                updatedCount = updatedCount,
                skippedCount = skippedCount
            )
        }
    }

    suspend fun getAllWordsForLocalDictionary(): List<WordEntity> = withContext(Dispatchers.IO) {
        database.wordDao().getAllWordsForLookup()
    }

    suspend fun commitPhotoScanWords(
        items: List<PhotoScanCommitItem>,
        newWordbookName: String,
        category: WordbookCategory,
        mergeIntoWordbookId: Long?,
        smartMatchExistingCards: Boolean,
        addToMistakeBook: Boolean
    ): PhotoScanCommitSummary = withContext(Dispatchers.IO) {
        val cleanedItems = items
            .map { entry ->
                val c = entry.candidate
                entry.copy(
                    candidate = c.copy(
                        word = c.word.trim(),
                        phonetic = c.phonetic.trim(),
                        partOfSpeech = c.partOfSpeech.trim(),
                        meaning = c.meaning.trim(),
                        exampleEn = c.exampleEn.trim(),
                        exampleZh = c.exampleZh.trim()
                    )
                )
            }
            .filter { it.candidate.word.isNotEmpty() }

        val pid = resolveActiveProfileId()
        val now = System.currentTimeMillis()

        database.withTransaction {
            val allWordsMap = if (smartMatchExistingCards) {
                database.wordDao().getAllWordsForLookup().associateBy { it.id }
            } else {
                emptyMap()
            }
            val allWordsByLower = if (smartMatchExistingCards) {
                val map = HashMap<String, WordEntity>(allWordsMap.size)
                for (w in allWordsMap.values) {
                    val k = w.word.trim().lowercase()
                    if (k.isNotEmpty() && !map.containsKey(k)) map[k] = w
                }
                map
            } else {
                emptyMap()
            }

            var targetBookId: Long? = mergeIntoWordbookId
            val existingInTarget = if (targetBookId != null) {
                database.wordDao().getEntitiesInWordbook(targetBookId)
                    .associateBy { it.word.lowercase() }
                    .toMutableMap()
            } else {
                mutableMapOf()
            }

            val seen = mutableSetOf<String>()
            val affectedWordIds = mutableListOf<Long>()
            var matchedExistingCount = 0
            var addedCount = 0
            var updatedCount = 0
            var skippedCount = 0

            for (entry in cleanedItems) {
                val item = entry.candidate
                val key = item.word.lowercase()
                if (!seen.add(key)) {
                    skippedCount++
                    continue
                }

                // 1) Smart match existing card across ALL wordbooks first
                if (smartMatchExistingCards) {
                    val matched = entry.matchedWordId?.let { allWordsMap[it] } ?: allWordsByLower[key]
                    if (matched != null) {
                        val hasNewInfo = (item.meaning.isNotBlank() && matched.meaning.isBlank()) ||
                            (item.phonetic.isNotBlank() && matched.phonetic.isBlank()) ||
                            (item.partOfSpeech.isNotBlank() && matched.partOfSpeech.isBlank()) ||
                            (item.exampleEn.isNotBlank() && matched.exampleEn.isBlank())
                        if (hasNewInfo) {
                            database.wordDao().update(
                                matched.copy(
                                    phonetic = matched.phonetic.ifBlank { item.phonetic },
                                    partOfSpeech = matched.partOfSpeech.ifBlank { item.partOfSpeech },
                                    meaning = matched.meaning.ifBlank { item.meaning },
                                    exampleEn = matched.exampleEn.ifBlank { item.exampleEn },
                                    exampleZh = matched.exampleZh.ifBlank { item.exampleZh }
                                )
                            )
                            updatedCount++
                        }
                        affectedWordIds.add(matched.id)
                        matchedExistingCount++
                        continue
                    }
                }

                // 2) Ensure target wordbook exists only when we actually need to create a new card
                val ensuredBookId = targetBookId ?: database.wordbookDao().insert(
                    WordbookEntity(
                        builtinKey = null,
                        name = newWordbookName.trim().ifEmpty { "拍照提词" },
                        category = category.name,
                        description = "拍照识图提取",
                        isBuiltIn = false,
                        createdAt = now
                    )
                ).also { targetBookId = it }

                val existing = existingInTarget[key]
                if (existing != null) {
                    val hasNewInfo = (item.meaning.isNotBlank() && existing.meaning.isBlank()) ||
                        (item.phonetic.isNotBlank() && existing.phonetic.isBlank()) ||
                        (item.partOfSpeech.isNotBlank() && existing.partOfSpeech.isBlank()) ||
                        (item.exampleEn.isNotBlank() && existing.exampleEn.isBlank())
                    if (hasNewInfo) {
                        database.wordDao().update(
                            existing.copy(
                                phonetic = existing.phonetic.ifBlank { item.phonetic },
                                partOfSpeech = existing.partOfSpeech.ifBlank { item.partOfSpeech },
                                meaning = existing.meaning.ifBlank { item.meaning },
                                exampleEn = existing.exampleEn.ifBlank { item.exampleEn },
                                exampleZh = existing.exampleZh.ifBlank { item.exampleZh }
                            )
                        )
                        updatedCount++
                    } else {
                        skippedCount++
                    }
                    affectedWordIds.add(existing.id)
                } else {
                    val newEntity = WordEntity(
                        wordbookId = ensuredBookId,
                        word = item.word,
                        phonetic = item.phonetic,
                        partOfSpeech = item.partOfSpeech,
                        meaning = item.meaning,
                        exampleEn = item.exampleEn,
                        exampleZh = item.exampleZh
                    )
                    val newId = database.wordDao().insert(newEntity)
                    existingInTarget[key] = newEntity.copy(id = newId)
                    affectedWordIds.add(newId)
                    addedCount++
                }
            }

            if (addToMistakeBook) {
                for (wid in affectedWordIds.distinct()) {
                    val cur = database.progressDao().getByWordId(pid, wid)
                        ?: WordProgressEntity(profileId = pid, wordId = wid)
                    val updatedStatus = if (cur.status == com.suci.vocab.data.db.MasteryStatus.NEW.name) {
                        com.suci.vocab.data.db.MasteryStatus.LEARNING.name
                    } else {
                        cur.status
                    }
                    database.progressDao().upsert(
                        cur.copy(
                            profileId = pid,
                            status = updatedStatus,
                            nextReviewAt = 0L,
                            lastReviewedAt = now,
                            mistakeCount = (cur.mistakeCount + 1).coerceAtLeast(1),
                            consecutiveCorrectInMistake = 0,
                            isInMistakeBook = true,
                            lastMistakeAt = now
                        )
                    )
                }
            }

            PhotoScanCommitSummary(
                targetWordbookId = targetBookId,
                matchedExistingCount = matchedExistingCount,
                addedCount = addedCount,
                updatedCount = updatedCount,
                skippedCount = skippedCount
            )
        }
    }

    suspend fun exportWordbookToCsv(wordbookId: Long): String = withContext(Dispatchers.IO) {
        val pid = resolveActiveProfileId()
        val words = database.wordDao().getWordsInWordbook(wordbookId, pid)
        buildCsv(words)
    }

    suspend fun exportMistakesToCsv(): String = withContext(Dispatchers.IO) {
        val pid = resolveActiveProfileId()
        val mistakes = database.progressDao().getMistakeWords(profileId = pid, wordbookId = null, minMistakes = 1)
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

    suspend fun setActiveWordbookId(id: Long) = withContext(Dispatchers.IO) {
        val pid = resolveActiveProfileId()
        database.profileDao().updateActiveWordbookId(pid, id)
        prefs.setActiveWordbookId(id)
    }

    suspend fun setDailyNewTarget(target: Int) = prefs.setDailyNewTarget(target)
    suspend fun setMistakeGraduationStreak(streak: Int) = prefs.setMistakeGraduationStreak(streak)
    suspend fun setDefaultStudyMode(mode: String) = prefs.setDefaultStudyMode(mode)
    suspend fun setAutoPronounce(enabled: Boolean) = prefs.setAutoPronounce(enabled)
    suspend fun setPreferOnlineAudio(enabled: Boolean) = prefs.setPreferOnlineAudio(enabled)
    suspend fun setTtsAccent(accent: TtsAccent) = prefs.setTtsAccent(accent)
    suspend fun setThemeMode(mode: ThemeMode) = prefs.setThemeMode(mode)
    suspend fun setShowPhoneticOnFront(show: Boolean) = prefs.setShowPhoneticOnFront(show)
    suspend fun saveAiVisionConfig(preset: String, baseUrl: String, model: String, apiKey: String) =
        prefs.saveAiVisionConfig(preset, baseUrl, model, apiKey)

    private fun todayKey(): String = LocalDate.now().format(dateFormatter)
}
