package com.suci.vocab.ui.study

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.suci.vocab.audio.WordTtsManager
import com.suci.vocab.data.db.WordEntity
import com.suci.vocab.data.db.WordWithProgress
import com.suci.vocab.data.prefs.UserSettings
import com.suci.vocab.data.repository.VocabRepository
import com.suci.vocab.domain.FunStudyHelpers
import com.suci.vocab.domain.LetterTile
import com.suci.vocab.domain.RecallRating
import com.suci.vocab.domain.SessionType
import com.suci.vocab.domain.StudyMode
import com.suci.vocab.ui.StudyLaunchRequest
import com.suci.vocab.ui.adaptive.LocalWindowLayoutClass
import com.suci.vocab.ui.adaptive.WindowLayoutClass
import com.suci.vocab.ui.components.CalmProgressBar
import com.suci.vocab.ui.components.EmptyStateView
import com.suci.vocab.ui.components.MistakeDots
import com.suci.vocab.ui.components.SoftTag
import com.suci.vocab.ui.components.SuCiCard
import com.suci.vocab.ui.theme.LocalSuCiColors
import kotlinx.coroutines.launch

private data class SessionCard(
    val data: WordWithProgress,
    val isRequeued: Boolean = false
)

@Composable
fun StudyScreen(
    repository: VocabRepository,
    ttsManager: WordTtsManager,
    settings: UserSettings,
    request: StudyLaunchRequest,
    onExit: () -> Unit,
    onLaunchMixedReview: (() -> Unit)? = null,
    onShowMessage: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    val layoutClass = LocalWindowLayoutClass.current
    val semantic = LocalSuCiColors.current
    val activeProfile by repository.observeActiveProfile().collectAsState(initial = null)
    val isNewLearnMode = request.sessionType == SessionType.NEW_LEARN
    val isMistakeDrill = request.sessionType == SessionType.MISTAKE_DRILL

    var loading by remember { mutableStateOf(true) }
    val queue = remember { mutableStateListOf<SessionCard>() }
    var currentIndex by remember { mutableIntStateOf(0) }
    var uniqueInitialCount by remember { mutableIntStateOf(0) }
    var currentMode by remember { mutableStateOf(request.initialMode) }

    // Per-card mixed-mode rotation memory
    val attemptCountByWordId = remember { mutableStateMapOf<Long, Int>() }
    val lastModeByWordId = remember { mutableStateMapOf<Long, StudyMode>() }
    val resolvedModeByIndex = remember { mutableStateMapOf<Int, StudyMode>() }

    // Per-card interactive state
    var revealed by remember { mutableStateOf(false) }
    var quizOptions by remember { mutableStateOf<List<String>>(emptyList()) }
    var selectedQuizOption by remember { mutableStateOf<String?>(null) }
    var spellingInput by remember { mutableStateOf("") }
    var spellingChecked by remember { mutableStateOf(false) }
    var spellingCorrect by remember { mutableStateOf(false) }
    var hintLength by remember { mutableIntStateOf(0) }

    // Session summary metrics
    var totalAnswers by remember { mutableIntStateOf(0) }
    var correctAnswers by remember { mutableIntStateOf(0) }
    var requeuedCount by remember { mutableIntStateOf(0) }
    var graduatedCount by remember { mutableIntStateOf(0) }

    var showNoteEditor by remember { mutableStateOf(false) }
    var noteDraft by remember { mutableStateOf("") }

    BackHandler(enabled = showNoteEditor) {
        showNoteEditor = false
    }

    LaunchedEffect(request) {
        loading = true
        val words = repository.getWordsForSession(
            sessionType = request.sessionType,
            wordbookId = request.wordbookId,
            onlyHighFrequencyMistakes = request.onlyHighFrequencyMistakes
        )
        queue.clear()
        queue.addAll(words.map { SessionCard(it) })
        attemptCountByWordId.clear()
        lastModeByWordId.clear()
        resolvedModeByIndex.clear()
        uniqueInitialCount = words.size
        currentIndex = 0
        loading = false
    }

    val currentCard = queue.getOrNull(currentIndex)
    val isCompleted = !loading && uniqueInitialCount > 0 && currentCard == null

    val activeExerciseMode: StudyMode = when {
        isNewLearnMode -> StudyMode.FLASHCARD
        currentMode != StudyMode.MIXED -> currentMode
        currentCard == null -> StudyMode.QUIZ
        else -> {
            resolvedModeByIndex[currentIndex] ?: run {
                val wordId = currentCard.data.word.id
                val attempts = attemptCountByWordId[wordId] ?: 0
                val prev = lastModeByWordId[wordId]
                FunStudyHelpers.pickMixedExerciseMode(
                    wordId = wordId,
                    repetitions = currentCard.data.repetitions,
                    attemptIndex = attempts,
                    previousMode = prev
                )
            }
        }
    }

    LaunchedEffect(currentIndex, currentCard?.data?.word?.id, currentMode, isNewLearnMode) {
        revealed = false
        selectedQuizOption = null
        spellingInput = ""
        spellingChecked = false
        spellingCorrect = false
        hintLength = 0
        showNoteEditor = false
        noteDraft = currentCard?.data?.word?.note.orEmpty()

        val card = currentCard ?: return@LaunchedEffect

        val resolved: StudyMode = if (!isNewLearnMode && currentMode == StudyMode.MIXED) {
            resolvedModeByIndex.getOrPut(currentIndex) {
                val wordId = card.data.word.id
                val attempts = attemptCountByWordId[wordId] ?: 0
                val prev = lastModeByWordId[wordId]
                val picked = FunStudyHelpers.pickMixedExerciseMode(
                    wordId = wordId,
                    repetitions = card.data.repetitions,
                    attemptIndex = attempts,
                    previousMode = prev
                )
                attemptCountByWordId[wordId] = attempts + 1
                lastModeByWordId[wordId] = picked
                picked
            }
        } else if (isNewLearnMode) {
            StudyMode.FLASHCARD
        } else {
            currentMode
        }

        if (settings.autoPronounce && (isNewLearnMode || (resolved != StudyMode.SPELLING && resolved != StudyMode.SCRAMBLE))) {
            ttsManager.speak(card.data.word.word)
        }

        if (!isNewLearnMode && resolved == StudyMode.QUIZ) {
            val distractors = repository.getDistractorMeanings(
                wordId = card.data.word.id,
                correctMeaning = card.data.word.meaning,
                count = 3
            )
            val options = (distractors + card.data.word.meaning.ifBlank { "暂无释义" }).distinct().shuffled()
            quizOptions = options
        }
    }

    fun submitNewLearn(markAsDifficult: Boolean) {
        val card = currentCard ?: return
        scope.launch {
            repository.recordNewLearn(card.data, markAsDifficult = markAsDifficult)
            totalAnswers += 1
            if (!markAsDifficult) {
                correctAnswers += 1
            } else {
                onShowMessage("已标为重点，将在「复习巩固」和错题本中优先出现")
            }
            currentIndex += 1
        }
    }

    fun submitRating(rating: RecallRating) {
        val card = currentCard ?: return
        scope.launch {
            val outcome = repository.recordReview(
                wordWithProgress = card.data,
                rating = rating,
                isMistakeDrill = isMistakeDrill
            )
            totalAnswers += 1
            if (rating == RecallRating.KNOWN) {
                correctAnswers += 1
            }
            if (outcome.graduatedFromMistakeBook) {
                graduatedCount += 1
                onShowMessage("已攻克「${card.data.word.word}」，移出错题本")
            }

            if (outcome.requeueInSession) {
                val updatedWord = card.data.copy(
                    status = outcome.updatedProgress.status,
                    easeFactor = outcome.updatedProgress.easeFactor,
                    intervalDays = outcome.updatedProgress.intervalDays,
                    repetitions = outcome.updatedProgress.repetitions,
                    nextReviewAt = outcome.updatedProgress.nextReviewAt,
                    lastReviewedAt = outcome.updatedProgress.lastReviewedAt,
                    mistakeCount = outcome.updatedProgress.mistakeCount,
                    consecutiveCorrectInMistake = outcome.updatedProgress.consecutiveCorrectInMistake,
                    isInMistakeBook = outcome.updatedProgress.isInMistakeBook,
                    lastMistakeAt = outcome.updatedProgress.lastMistakeAt
                )
                val insertAt = (currentIndex + 1 + outcome.requeueDelay).coerceAtMost(queue.size)
                queue.add(insertAt, SessionCard(updatedWord, isRequeued = true))
                requeuedCount += 1
            }
            currentIndex += 1
        }
    }

    val horizontalPadding by animateDpAsState(
        targetValue = if (layoutClass == WindowLayoutClass.EXPANDED) 36.dp else 18.dp,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "study_padding"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = horizontalPadding, vertical = 14.dp)
    ) {
        // Top bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(onClick = onExit) {
                Icon(Icons.Outlined.Close, contentDescription = "退出学习")
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                val displayDone = currentIndex.coerceAtMost(queue.size)
                val studentPrefix = activeProfile?.name?.let { "$it · " }.orEmpty()
                Text(
                    text = if (isCompleted) "$studentPrefix${request.title} · 已完成" else "$studentPrefix${request.title} · $displayDone / ${queue.size}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
                Spacer(Modifier.height(6.dp))
                CalmProgressBar(
                    progress = if (queue.isEmpty()) 0f else displayDone.toFloat() / queue.size.toFloat(),
                    height = 5.dp
                )
            }

            if (isNewLearnMode) {
                SoftTag(
                    text = "新学",
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
            } else {
                var modeMenuExpanded by remember { mutableStateOf(false) }
                Box {
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { modeMenuExpanded = true },
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 7.dp, bottom = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = currentMode.label,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Icon(
                                Icons.Outlined.KeyboardArrowDown,
                                contentDescription = "切换题型",
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    DropdownMenu(
                        expanded = modeMenuExpanded,
                        onDismissRequest = { modeMenuExpanded = false }
                    ) {
                        StudyMode.entries.forEach { mode ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = mode.label,
                                        fontWeight = if (mode == currentMode) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (mode == currentMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                    )
                                },
                                onClick = {
                                    modeMenuExpanded = false
                                    resolvedModeByIndex.remove(currentIndex)
                                    currentMode = mode
                                }
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        when {
            loading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(30.dp),
                        strokeWidth = 2.5.dp
                    )
                }
            }

            uniqueInitialCount == 0 -> {
                EmptyStateView(
                    icon = Icons.Outlined.CheckCircle,
                    title = when {
                        isMistakeDrill -> "当前没有待重练的错题"
                        request.sessionType == SessionType.MIXED_REVIEW -> "还没有已学单词"
                        isNewLearnMode -> "当前词库已全部学完"
                        else -> "暂无可学习的单词"
                    },
                    subtitle = when {
                        isMistakeDrill -> "巩固时答错或新学时标为重点的词会自动汇集到这里。"
                        request.sessionType == SessionType.MIXED_REVIEW -> "先去「新学模式」认识第一组新词，再来混合复习巩固吧。"
                        isNewLearnMode -> "可以切换词库、导入新词表，或进入「复习巩固」强化记忆。"
                        else -> "可以先去词库中导入词表或切换其他词库。"
                    },
                    actionLabel = "返回",
                    onAction = onExit
                )
            }

            isCompleted -> {
                SessionSummaryCard(
                    isNewLearnMode = isNewLearnMode,
                    uniqueCount = uniqueInitialCount,
                    totalAnswers = totalAnswers,
                    correctAnswers = correctAnswers,
                    requeuedCount = requeuedCount,
                    graduatedCount = graduatedCount,
                    onLaunchMixedReview = if (isNewLearnMode) onLaunchMixedReview else null,
                    onDone = onExit
                )
            }

            currentCard != null -> {
                val wordItem = currentCard.data
                val word = wordItem.word

                AnimatedContent(
                    targetState = layoutClass == WindowLayoutClass.EXPANDED,
                    transitionSpec = {
                        fadeIn(tween(260))
                            .togetherWith(fadeOut(tween(180)))
                            .using(SizeTransform(clip = false))
                    },
                    label = "study_reflow"
                ) { isExpanded ->
                    if (isExpanded) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(top = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(24.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1.35f)
                                    .fillMaxHeight()
                                    .verticalScroll(rememberScrollState()),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                AnimatedCardSlot(
                                    currentIndex = currentIndex,
                                    queue = queue,
                                    fallbackCard = currentCard
                                ) { animatedIdx, renderedCard ->
                                    val rw = renderedCard.data.word
                                    StudyCardSurface(
                                        card = renderedCard,
                                        isNewLearnMode = isNewLearnMode,
                                        isMixedMode = currentMode == StudyMode.MIXED,
                                        effectiveMode = activeExerciseMode,
                                        settings = settings,
                                        revealed = if (animatedIdx == currentIndex) revealed else false,
                                        quizOptions = quizOptions,
                                        selectedQuizOption = if (animatedIdx == currentIndex) selectedQuizOption else null,
                                        spellingInput = if (animatedIdx == currentIndex) spellingInput else "",
                                        spellingChecked = if (animatedIdx == currentIndex) spellingChecked else false,
                                        spellingCorrect = if (animatedIdx == currentIndex) spellingCorrect else false,
                                        hintLength = if (animatedIdx == currentIndex) hintLength else 0,
                                        onPronounce = { ttsManager.speak(rw.word) { msg -> onShowMessage(msg) } },
                                        onReveal = { revealed = true },
                                        onPickQuiz = { picked ->
                                            if (selectedQuizOption == null) {
                                                selectedQuizOption = picked
                                                ttsManager.speak(rw.word)
                                            }
                                        },
                                        onSpellingChange = { spellingInput = it },
                                        onHint = {
                                            if (hintLength < rw.word.length) {
                                                hintLength += 1
                                                spellingInput = rw.word.take(hintLength)
                                            }
                                        },
                                        onCheckSpelling = {
                                            val isRight = spellingInput.trim().equals(rw.word.trim(), ignoreCase = true)
                                            spellingCorrect = isRight
                                            spellingChecked = true
                                            ttsManager.speak(rw.word)
                                        },
                                        onNewLearnNext = { difficult -> submitNewLearn(difficult) },
                                        onRating = { submitRating(it) }
                                    )
                                }
                            }

                            // Right side context & personal note panel on tablets
                            Column(
                                modifier = Modifier.weight(0.65f),
                                verticalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                SuCiCard(modifier = Modifier.fillMaxWidth()) {
                                    Text(
                                        text = if (isNewLearnMode) "新学进度" else "本轮节奏",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Spacer(Modifier.height(12.dp))
                                    Text(
                                        text = if (isNewLearnMode) {
                                            "已认识 $totalAnswers / $uniqueInitialCount 词，学完后可一键进入混合复习巩固"
                                        } else {
                                            "已完成 $totalAnswers 次作答 · 正确 $correctAnswers 次"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (!isNewLearnMode && requeuedCount > 0) {
                                        Spacer(Modifier.height(6.dp))
                                        Text(
                                            text = "已换题型重排巩固 $requeuedCount 次",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = semantic.fuzzy
                                        )
                                    }
                                    if (wordItem.mistakeCount > 0 || wordItem.isInMistakeBook) {
                                        Spacer(Modifier.height(12.dp))
                                        HorizontalDivider(color = semantic.cardBorder)
                                        Spacer(Modifier.height(12.dp))
                                        Text(
                                            text = "累计出错 ${wordItem.mistakeCount} 次",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = semantic.mistake,
                                            fontWeight = FontWeight.Medium
                                        )
                                        if (wordItem.isInMistakeBook) {
                                            Spacer(Modifier.height(6.dp))
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Text(
                                                    text = "攻克进度",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                                MistakeDots(
                                                    completed = wordItem.consecutiveCorrectInMistake,
                                                    target = settings.mistakeGraduationStreak
                                                )
                                            }
                                        }
                                    }
                                }

                                SuCiCard(modifier = Modifier.fillMaxWidth()) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            Icons.Outlined.EditNote,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Text(
                                            text = "个人助记备注",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                    Spacer(Modifier.height(10.dp))
                                    OutlinedTextField(
                                        value = noteDraft,
                                        onValueChange = { noteDraft = it },
                                        modifier = Modifier.fillMaxWidth(),
                                        placeholder = { Text("写下词根联想或易混词对比…", style = MaterialTheme.typography.bodySmall) },
                                        minLines = 3,
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    Spacer(Modifier.height(10.dp))
                                    Button(
                                        onClick = {
                                            scope.launch {
                                                repository.updateWordNote(word.id, noteDraft)
                                                queue[currentIndex] = currentCard.copy(
                                                    data = wordItem.copy(word = word.copy(note = noteDraft.trim()))
                                                )
                                                onShowMessage("备注已保存")
                                            }
                                        },
                                        modifier = Modifier.align(Alignment.End),
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Text("保存备注")
                                    }
                                }
                            }
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState()),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(modifier = Modifier.widthIn(max = 600.dp).fillMaxWidth()) {
                                AnimatedCardSlot(
                                    currentIndex = currentIndex,
                                    queue = queue,
                                    fallbackCard = currentCard
                                ) { animatedIdx, renderedCard ->
                                    val rw = renderedCard.data.word
                                    StudyCardSurface(
                                        card = renderedCard,
                                        isNewLearnMode = isNewLearnMode,
                                        isMixedMode = currentMode == StudyMode.MIXED,
                                        effectiveMode = activeExerciseMode,
                                        settings = settings,
                                        revealed = if (animatedIdx == currentIndex) revealed else false,
                                        quizOptions = quizOptions,
                                        selectedQuizOption = if (animatedIdx == currentIndex) selectedQuizOption else null,
                                        spellingInput = if (animatedIdx == currentIndex) spellingInput else "",
                                        spellingChecked = if (animatedIdx == currentIndex) spellingChecked else false,
                                        spellingCorrect = if (animatedIdx == currentIndex) spellingCorrect else false,
                                        hintLength = if (animatedIdx == currentIndex) hintLength else 0,
                                        onPronounce = { ttsManager.speak(rw.word) { msg -> onShowMessage(msg) } },
                                        onReveal = { revealed = true },
                                        onPickQuiz = { picked ->
                                            if (selectedQuizOption == null) {
                                                selectedQuizOption = picked
                                                ttsManager.speak(rw.word)
                                            }
                                        },
                                        onSpellingChange = { spellingInput = it },
                                        onHint = {
                                            if (hintLength < rw.word.length) {
                                                hintLength += 1
                                                spellingInput = rw.word.take(hintLength)
                                            }
                                        },
                                        onCheckSpelling = {
                                            val isRight = spellingInput.trim().equals(rw.word.trim(), ignoreCase = true)
                                            spellingCorrect = isRight
                                            spellingChecked = true
                                            ttsManager.speak(rw.word)
                                        },
                                        onNewLearnNext = { difficult -> submitNewLearn(difficult) },
                                        onRating = { submitRating(it) }
                                    )
                                }
                            }

                            Spacer(Modifier.height(12.dp))
                            TextButton(onClick = { showNoteEditor = !showNoteEditor }) {
                                Icon(Icons.Outlined.EditNote, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(if (showNoteEditor) "收起备注" else "添加助记备注")
                            }
                            AnimatedVisibility(visible = showNoteEditor) {
                                SuCiCard(
                                    modifier = Modifier
                                        .widthIn(max = 600.dp)
                                        .fillMaxWidth()
                                        .padding(bottom = 16.dp),
                                    contentPadding = 16.dp
                                ) {
                                    OutlinedTextField(
                                        value = noteDraft,
                                        onValueChange = { noteDraft = it },
                                        modifier = Modifier.fillMaxWidth(),
                                        placeholder = { Text("词根联想、易混词对比…") },
                                        minLines = 2,
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    Spacer(Modifier.height(8.dp))
                                    Button(
                                        onClick = {
                                            scope.launch {
                                                repository.updateWordNote(word.id, noteDraft)
                                                queue[currentIndex] = currentCard.copy(
                                                    data = wordItem.copy(word = word.copy(note = noteDraft.trim()))
                                                )
                                                showNoteEditor = false
                                                onShowMessage("备注已保存")
                                            }
                                        },
                                        modifier = Modifier.align(Alignment.End),
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Text("保存")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AnimatedCardSlot(
    currentIndex: Int,
    queue: List<SessionCard>,
    fallbackCard: SessionCard,
    content: @Composable (animatedIdx: Int, card: SessionCard) -> Unit
) {
    AnimatedContent(
        targetState = currentIndex,
        transitionSpec = {
            (fadeIn(tween(220)) + slideInHorizontally(tween(240)) { it / 8 })
                .togetherWith(fadeOut(tween(150)) + slideOutHorizontally(tween(180)) { -it / 8 })
                .using(SizeTransform(clip = false))
        },
        label = "study_card_slot"
    ) { animatedIdx ->
        content(animatedIdx, queue.getOrNull(animatedIdx) ?: fallbackCard)
    }
}

@Composable
private fun StudyCardSurface(
    card: SessionCard,
    isNewLearnMode: Boolean,
    isMixedMode: Boolean,
    effectiveMode: StudyMode,
    settings: UserSettings,
    revealed: Boolean,
    quizOptions: List<String>,
    selectedQuizOption: String?,
    spellingInput: String,
    spellingChecked: Boolean,
    spellingCorrect: Boolean,
    hintLength: Int,
    onPronounce: () -> Unit,
    onReveal: () -> Unit,
    onPickQuiz: (String) -> Unit,
    onSpellingChange: (String) -> Unit,
    onHint: () -> Unit,
    onCheckSpelling: () -> Unit,
    onNewLearnNext: (markAsDifficult: Boolean) -> Unit,
    onRating: (RecallRating) -> Unit
) {
    val semantic = LocalSuCiColors.current
    val wordItem = card.data
    val word = wordItem.word

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Subtle status badges
        if (!isNewLearnMode && (isMixedMode || card.isRequeued || wordItem.isInMistakeBook)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isMixedMode) {
                    SoftTag(
                        text = "混合巩固 · ${effectiveMode.label}",
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                if (card.isRequeued) {
                    SoftTag(
                        text = "换题型巩固",
                        containerColor = semantic.fuzzyContainer,
                        contentColor = semantic.fuzzy
                    )
                }
                if (wordItem.isInMistakeBook) {
                    SoftTag(
                        text = "错 ${wordItem.mistakeCount} 次",
                        containerColor = semantic.mistakeContainer,
                        contentColor = semantic.mistake
                    )
                    Spacer(Modifier.weight(1f))
                    MistakeDots(
                        completed = wordItem.consecutiveCorrectInMistake,
                        target = settings.mistakeGraduationStreak
                    )
                }
            }
        }

        // Direct New Learn Card (meaning & examples shown immediately)
        if (isNewLearnMode) {
            SuCiCard(modifier = Modifier.fillMaxWidth(), contentPadding = 26.dp) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    SoftTag(
                        text = "先认识这个词",
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = word.word,
                        style = MaterialTheme.typography.displaySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center
                    )
                    if (word.phonetic.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = word.phonetic,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    PronouncePillButton(onPronounce = onPronounce)
                    Spacer(Modifier.height(22.dp))
                    HorizontalDivider(color = semantic.cardBorder)
                    Spacer(Modifier.height(20.dp))
                    WordMeaningSection(word = word)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = { onNewLearnNext(true) },
                    modifier = Modifier
                        .weight(0.42f)
                        .height(52.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = semantic.fuzzy)
                ) {
                    Text("有点难，加重点")
                }
                Button(
                    onClick = { onNewLearnNext(false) },
                    modifier = Modifier
                        .weight(0.58f)
                        .height(52.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("记住了，下一个", style = MaterialTheme.typography.titleMedium)
                }
            }
            return@Column
        }

        // Consolidation / Review / Mistake Drill exercises
        when (effectiveMode) {
            StudyMode.MIXED, StudyMode.FLASHCARD -> {
                SuCiCard(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = 28.dp,
                    onClick = if (!revealed) onReveal else null
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = word.word,
                            style = MaterialTheme.typography.displaySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center
                        )
                        if (settings.showPhoneticOnFront || revealed) {
                            if (word.phonetic.isNotBlank()) {
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = word.phonetic,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        PronouncePillButton(onPronounce = onPronounce)

                        AnimatedVisibility(visible = revealed, enter = fadeIn(), exit = fadeOut()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 26.dp),
                                horizontalAlignment = Alignment.Start
                            ) {
                                HorizontalDivider(color = semantic.cardBorder)
                                Spacer(Modifier.height(20.dp))
                                WordMeaningSection(word = word)
                            }
                        }

                        if (!revealed) {
                            Spacer(Modifier.height(44.dp))
                            Text(
                                text = "回想意思后轻点卡片核对",
                                style = MaterialTheme.typography.bodySmall,
                                color = semantic.mutedText
                            )
                        }
                    }
                }

                if (!revealed) {
                    Button(
                        onClick = onReveal,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text("显示释义", style = MaterialTheme.typography.titleMedium)
                    }
                } else {
                    RatingActionBar(onRating = onRating)
                }
            }

            StudyMode.QUIZ -> {
                SuCiCard(modifier = Modifier.fillMaxWidth(), contentPadding = 26.dp) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = word.word,
                            style = MaterialTheme.typography.headlineLarge,
                            textAlign = TextAlign.Center
                        )
                        if (word.phonetic.isNotBlank()) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = word.phonetic,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        IconButton(onClick = onPronounce) {
                            Icon(
                                Icons.Outlined.VolumeUp,
                                contentDescription = "朗读",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }

                val correctMeaning = word.meaning.ifBlank { "暂无释义" }
                quizOptions.forEach { option ->
                    val isPicked = selectedQuizOption == option
                    val isCorrect = option == correctMeaning
                    val bgColor = when {
                        selectedQuizOption == null -> MaterialTheme.colorScheme.surface
                        isCorrect -> semantic.knownContainer
                        isPicked -> semantic.mistakeContainer
                        else -> MaterialTheme.colorScheme.surface
                    }
                    val borderColor = when {
                        selectedQuizOption == null -> semantic.cardBorder
                        isCorrect -> semantic.known
                        isPicked -> semantic.mistake
                        else -> semantic.cardBorder
                    }
                    val textColor = when {
                        selectedQuizOption == null -> MaterialTheme.colorScheme.onSurface
                        isCorrect -> semantic.known
                        isPicked -> semantic.mistake
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }

                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable(enabled = selectedQuizOption == null) { onPickQuiz(option) },
                        shape = RoundedCornerShape(14.dp),
                        color = bgColor,
                        border = BorderStroke(1.dp, borderColor)
                    ) {
                        Text(
                            text = option,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
                            style = MaterialTheme.typography.bodyLarge,
                            color = textColor
                        )
                    }
                }

                if (selectedQuizOption != null) {
                    val isRight = selectedQuizOption == correctMeaning
                    if (word.exampleEn.isNotBlank()) {
                        SuCiCard(modifier = Modifier.fillMaxWidth(), contentPadding = 16.dp) {
                            Text(
                                text = word.exampleEn,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            if (word.exampleZh.isNotBlank()) {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = word.exampleZh,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    Button(
                        onClick = { onRating(if (isRight) RecallRating.KNOWN else RecallRating.FORGOT) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isRight) semantic.known else semantic.mistake
                        )
                    ) {
                        Text(if (isRight) "答对了，下一个" else "加入错题，换题型巩固")
                    }
                }
            }

            StudyMode.SPELLING -> {
                SuCiCard(modifier = Modifier.fillMaxWidth(), contentPadding = 26.dp) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        if (word.partOfSpeech.isNotBlank()) {
                            SoftTag(text = word.partOfSpeech)
                            Spacer(Modifier.height(10.dp))
                        }
                        Text(
                            text = word.meaning.ifBlank { "请根据发音拼写单词" },
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (word.phonetic.isNotBlank()) {
                            Spacer(Modifier.height(8.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = word.phonetic,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                IconButton(
                                    onClick = onPronounce,
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        Icons.Outlined.VolumeUp,
                                        contentDescription = "发音",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(18.dp))
                        OutlinedTextField(
                            value = spellingInput,
                            onValueChange = { if (!spellingChecked) onSpellingChange(it) },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            label = { Text("输入英文拼写") },
                            shape = RoundedCornerShape(14.dp),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = {
                                if (!spellingChecked && spellingInput.isNotBlank()) onCheckSpelling()
                            })
                        )

                        if (spellingChecked) {
                            Spacer(Modifier.height(16.dp))
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                                color = if (spellingCorrect) semantic.knownContainer else semantic.mistakeContainer
                            ) {
                                Column(modifier = Modifier.padding(14.dp)) {
                                    Text(
                                        text = if (spellingCorrect) "拼写正确" else "正确拼写：${word.word}",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (spellingCorrect) semantic.known else semantic.mistake
                                    )
                                    if (word.exampleEn.isNotBlank()) {
                                        Spacer(Modifier.height(8.dp))
                                        Text(
                                            text = word.exampleEn,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        if (word.exampleZh.isNotBlank()) {
                                            Text(
                                                text = word.exampleZh,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (!spellingChecked) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        OutlinedButton(
                            onClick = onHint,
                            modifier = Modifier
                                .weight(0.4f)
                                .height(50.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Outlined.Lightbulb, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("提示 (${hintLength}/${word.word.length})")
                        }
                        Button(
                            onClick = onCheckSpelling,
                            enabled = spellingInput.isNotBlank(),
                            modifier = Modifier
                                .weight(0.6f)
                                .height(50.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text("核对拼写")
                        }
                    }
                } else {
                    Button(
                        onClick = { onRating(if (spellingCorrect) RecallRating.KNOWN else RecallRating.FORGOT) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (spellingCorrect) semantic.known else semantic.mistake
                        )
                    ) {
                        Text(if (spellingCorrect) "掌握了，下一个" else "加入错题，换题型巩固")
                    }
                }
            }

            StudyMode.SCRAMBLE -> {
                ScrambleCardContent(
                    word = word,
                    onPronounce = onPronounce,
                    onRating = onRating
                )
            }
        }
    }
}

@Composable
private fun PronouncePillButton(onPronounce: () -> Unit) {
    Surface(
        modifier = Modifier
            .clip(CircleShape)
            .clickable(onClick = onPronounce),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primaryContainer
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                Icons.Outlined.VolumeUp,
                contentDescription = "发音",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = "发音",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScrambleCardContent(
    word: WordEntity,
    onPronounce: () -> Unit,
    onRating: (RecallRating) -> Unit
) {
    val semantic = LocalSuCiColors.current
    val targetLetters = remember(word.id, word.word) { FunStudyHelpers.extractTargetLetters(word.word) }
    val tilePool = remember(word.id, word.word) { FunStudyHelpers.createScrambledTiles(word.word) }
    val selectedTileIds = remember(word.id, word.word) { mutableStateListOf<Int>() }
    var checked by remember(word.id, word.word) { mutableStateOf(false) }
    var isCorrect by remember(word.id, word.word) { mutableStateOf(false) }

    val tileMap = remember(tilePool) { tilePool.associateBy { it.id } }

    fun evaluate() {
        val formed = selectedTileIds.mapNotNull { tileMap[it]?.char }
        isCorrect = formed == targetLetters
        checked = true
        onPronounce()
    }

    SuCiCard(modifier = Modifier.fillMaxWidth(), contentPadding = 24.dp) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SoftTag(
                        text = "字母重组",
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    if (word.partOfSpeech.isNotBlank()) {
                        SoftTag(text = word.partOfSpeech)
                    }
                }
                IconButton(onClick = onPronounce, modifier = Modifier.size(34.dp)) {
                    Icon(
                        Icons.Outlined.VolumeUp,
                        contentDescription = "发音",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            Text(
                text = word.meaning.ifBlank { "请根据发音拼出单词" },
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (word.phonetic.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = word.phonetic,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(Modifier.height(20.dp))

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                targetLetters.indices.forEach { slotIdx ->
                    val placedId = selectedTileIds.getOrNull(slotIdx)
                    val placedChar = placedId?.let { tileMap[it]?.char }
                    val slotColor = when {
                        checked && isCorrect -> semantic.knownContainer
                        checked && !isCorrect -> semantic.mistakeContainer
                        placedChar != null -> MaterialTheme.colorScheme.primaryContainer
                        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                    }
                    val slotBorder = when {
                        checked && isCorrect -> semantic.known
                        checked && !isCorrect -> semantic.mistake
                        placedChar != null -> MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
                        else -> semantic.cardBorder
                    }
                    Surface(
                        modifier = Modifier
                            .size(width = 40.dp, height = 44.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(enabled = !checked && placedId != null) {
                                if (placedId != null) selectedTileIds.remove(placedId)
                            },
                        shape = RoundedCornerShape(10.dp),
                        color = slotColor,
                        border = BorderStroke(1.dp, slotBorder)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = placedChar?.toString().orEmpty(),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = when {
                                    checked && isCorrect -> semantic.known
                                    checked && !isCorrect -> semantic.mistake
                                    else -> MaterialTheme.colorScheme.onPrimaryContainer
                                }
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(22.dp))
            HorizontalDivider(color = semantic.cardBorder.copy(alpha = 0.7f))
            Spacer(Modifier.height(16.dp))

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                tilePool.forEach { tile: LetterTile ->
                    val isUsed = tile.id in selectedTileIds
                    Surface(
                        modifier = Modifier
                            .size(width = 44.dp, height = 46.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(enabled = !checked && !isUsed && selectedTileIds.size < targetLetters.size) {
                                selectedTileIds.add(tile.id)
                            },
                        shape = RoundedCornerShape(12.dp),
                        color = if (isUsed) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                        else MaterialTheme.colorScheme.surface,
                        border = BorderStroke(
                            1.dp,
                            if (isUsed) semantic.cardBorder.copy(alpha = 0.35f) else MaterialTheme.colorScheme.outlineVariant
                        )
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = tile.char.toString(),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Medium,
                                color = if (isUsed) semantic.mutedText.copy(alpha = 0.45f)
                                else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            if (checked) {
                Spacer(Modifier.height(18.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = if (isCorrect) semantic.knownContainer else semantic.mistakeContainer
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = if (isCorrect) "拼词正确" else "正确拼写：${word.word}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isCorrect) semantic.known else semantic.mistake
                        )
                        if (word.exampleEn.isNotBlank()) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = word.exampleEn,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            if (word.exampleZh.isNotBlank()) {
                                Text(
                                    text = word.exampleZh,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (!checked) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = {
                    val nextSlot = selectedTileIds.size
                    if (nextSlot < targetLetters.size) {
                        val needed = targetLetters[nextSlot]
                        val candidate = tilePool.firstOrNull { it.char == needed && it.id !in selectedTileIds }
                        if (candidate != null) {
                            selectedTileIds.add(candidate.id)
                        }
                    }
                },
                modifier = Modifier
                    .weight(0.32f)
                    .height(48.dp),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text("提示")
            }
            OutlinedButton(
                onClick = { selectedTileIds.clear() },
                enabled = selectedTileIds.isNotEmpty(),
                modifier = Modifier
                    .weight(0.28f)
                    .height(48.dp),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text("清空")
            }
            Button(
                onClick = { evaluate() },
                enabled = selectedTileIds.size == targetLetters.size,
                modifier = Modifier
                    .weight(0.40f)
                    .height(48.dp),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text("核对")
            }
        }
    } else {
        Button(
            onClick = { onRating(if (isCorrect) RecallRating.KNOWN else RecallRating.FORGOT) },
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (isCorrect) semantic.known else semantic.mistake
            )
        ) {
            Text(if (isCorrect) "掌握了，下一个" else "加入错题，换题型巩固")
        }
    }
}

@Composable
private fun WordMeaningSection(word: WordEntity) {
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (word.partOfSpeech.isNotBlank()) {
                SoftTag(
                    text = word.partOfSpeech,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
            Text(
                text = word.meaning.ifBlank { "暂无释义" },
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        if (word.exampleEn.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = word.exampleEn,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (word.exampleZh.isNotBlank()) {
                Text(
                    text = word.exampleZh,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (word.note.isNotBlank()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
            ) {
                Text(
                    text = "备注：${word.note}",
                    modifier = Modifier.padding(12.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun RatingActionBar(onRating: (RecallRating) -> Unit) {
    val semantic = LocalSuCiColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Surface(
            modifier = Modifier
                .weight(1f)
                .height(54.dp)
                .clip(RoundedCornerShape(14.dp))
                .clickable { onRating(RecallRating.FORGOT) },
            shape = RoundedCornerShape(14.dp),
            color = semantic.mistakeContainer
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = "不认识",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium,
                    color = semantic.mistake
                )
            }
        }
        Surface(
            modifier = Modifier
                .weight(1f)
                .height(54.dp)
                .clip(RoundedCornerShape(14.dp))
                .clickable { onRating(RecallRating.FUZZY) },
            shape = RoundedCornerShape(14.dp),
            color = semantic.fuzzyContainer
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = "模糊",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium,
                    color = semantic.fuzzy
                )
            }
        }
        Surface(
            modifier = Modifier
                .weight(1f)
                .height(54.dp)
                .clip(RoundedCornerShape(14.dp))
                .clickable { onRating(RecallRating.KNOWN) },
            shape = RoundedCornerShape(14.dp),
            color = semantic.knownContainer
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = "认识",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium,
                    color = semantic.known
                )
            }
        }
    }
}

@Composable
private fun SessionSummaryCard(
    isNewLearnMode: Boolean,
    uniqueCount: Int,
    totalAnswers: Int,
    correctAnswers: Int,
    requeuedCount: Int,
    graduatedCount: Int,
    onLaunchMixedReview: (() -> Unit)?,
    onDone: () -> Unit
) {
    val semantic = LocalSuCiColors.current
    val accuracy = if (totalAnswers == 0) 100 else ((correctAnswers * 100f) / totalAnswers).toInt()

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        SuCiCard(
            modifier = Modifier
                .widthIn(max = 460.dp)
                .fillMaxWidth(),
            contentPadding = 28.dp
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(58.dp)
                        .clip(CircleShape)
                        .background(semantic.knownContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Outlined.CheckCircle,
                        contentDescription = null,
                        tint = semantic.known,
                        modifier = Modifier.size(30.dp)
                    )
                }
                Spacer(Modifier.height(16.dp))
                Text(
                    text = if (isNewLearnMode) "新词初学完成" else "本轮巩固完成",
                    style = MaterialTheme.typography.headlineMedium
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (isNewLearnMode) {
                        "建议趁热打铁，用选义 / 拼词 / 拼写混合巩固一遍"
                    } else {
                        "静心坚持，又向前迈出扎实一步"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(24.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    SummaryStat(if (isNewLearnMode) "新学单词" else "巩固词数", uniqueCount.toString())
                    if (!isNewLearnMode) {
                        SummaryStat("正确率", "$accuracy%")
                        SummaryStat("换题巩固", requeuedCount.toString())
                    } else {
                        val markedHard = (totalAnswers - correctAnswers).coerceAtLeast(0)
                        SummaryStat("标为重点", markedHard.toString())
                    }
                }
                if (graduatedCount > 0) {
                    Spacer(Modifier.height(14.dp))
                    SoftTag(
                        text = "本轮已攻克 $graduatedCount 个错题",
                        containerColor = semantic.knownContainer,
                        contentColor = semantic.known
                    )
                }
                Spacer(Modifier.height(26.dp))
                if (onLaunchMixedReview != null) {
                    Button(
                        onClick = onLaunchMixedReview,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text("立即进入混合复习巩固")
                    }
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = onDone,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text("先返回首页")
                    }
                } else {
                    Button(
                        onClick = onDone,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text("返回")
                    }
                }
            }
        }
    }
}

@Composable
private fun SummaryStat(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
