package com.suci.vocab.ui.match

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.suci.vocab.audio.WordTtsManager
import com.suci.vocab.data.db.WordWithProgress
import com.suci.vocab.data.prefs.UserSettings
import com.suci.vocab.data.repository.VocabRepository
import com.suci.vocab.domain.FunStudyHelpers
import com.suci.vocab.domain.MatchPairItem
import com.suci.vocab.domain.RecallRating
import com.suci.vocab.ui.adaptive.LocalWindowLayoutClass
import com.suci.vocab.ui.adaptive.WindowLayoutClass
import com.suci.vocab.ui.components.EmptyStateView
import com.suci.vocab.ui.components.SoftTag
import com.suci.vocab.ui.components.SuCiCard
import com.suci.vocab.ui.theme.LocalSuCiColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun MatchGameScreen(
    repository: VocabRepository,
    ttsManager: WordTtsManager,
    settings: UserSettings,
    onShowMessage: (String) -> Unit
) {
    val activeProfile by repository.observeActiveProfile().collectAsState(initial = null)
    val wordbooks by repository.observeWordbookSummaries().collectAsState(initial = emptyList())
    val layoutClass = LocalWindowLayoutClass.current
    val scope = rememberCoroutineScope()

    var selectedBookId by remember(settings.activeWordbookId) {
        mutableStateOf(settings.activeWordbookId.takeIf { it > 0 })
    }
    var onlyMistakes by remember { mutableStateOf(false) }
    var pairCount by remember { mutableIntStateOf(5) }

    var loading by remember { mutableStateOf(true) }
    var poolWords by remember { mutableStateOf<List<WordWithProgress>>(emptyList()) }
    var roundCursor by remember { mutableIntStateOf(0) }
    var roundSeq by remember { mutableIntStateOf(0) }
    var completedRounds by remember { mutableIntStateOf(0) }
    var totalMatchedWords by remember { mutableIntStateOf(0) }
    var combo by remember { mutableIntStateOf(0) }

    val effectiveBookId = selectedBookId
        ?: wordbooks.firstOrNull { it.id == settings.activeWordbookId }?.id
        ?: wordbooks.firstOrNull()?.id

    fun reloadPool() {
        scope.launch {
            loading = true
            poolWords = repository.getWordsForMatchGame(
                wordbookId = if (onlyMistakes) selectedBookId else effectiveBookId,
                onlyMistakes = onlyMistakes
            )
            roundCursor = 0
            roundSeq += 1
            loading = false
        }
    }

    LaunchedEffect(activeProfile?.id, effectiveBookId, onlyMistakes) {
        combo = 0
        if (onlyMistakes || effectiveBookId != null) {
            reloadPool()
        } else {
            loading = false
        }
    }

    val currentRoundWords = remember(poolWords, roundCursor, pairCount, roundSeq) {
        if (poolWords.isEmpty()) emptyList()
        else {
            val safeSize = pairCount.coerceAtMost(poolWords.size)
            val slice = mutableListOf<WordWithProgress>()
            for (i in 0 until safeSize) {
                slice.add(poolWords[(roundCursor + i) % poolWords.size])
            }
            slice
        }
    }

    fun advanceNextRound() {
        if (poolWords.isEmpty()) return
        val nextCursor = roundCursor + pairCount
        if (nextCursor >= poolWords.size) {
            poolWords = poolWords.shuffled()
            roundCursor = 0
        } else {
            roundCursor = nextCursor
        }
        roundSeq += 1
    }

    AnimatedContent(
        targetState = layoutClass == WindowLayoutClass.EXPANDED,
        transitionSpec = {
            fadeIn(tween(240))
                .togetherWith(fadeOut(tween(170)))
                .using(SizeTransform(clip = false))
        },
        label = "match_reflow"
    ) { isExpanded ->
        if (isExpanded) {
            Row(modifier = Modifier.fillMaxSize()) {
                Column(
                    modifier = Modifier
                        .width(320.dp)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    MatchHeader()
                    MatchStatsCard(
                        completedRounds = completedRounds,
                        totalMatchedWords = totalMatchedWords,
                        combo = combo,
                        onShuffleNext = { advanceNextRound() },
                        canShuffle = currentRoundWords.isNotEmpty()
                    )
                    MatchFiltersCard(
                        wordbooks = wordbooks.map { it.id to it.name },
                        selectedBookId = effectiveBookId,
                        onlyMistakes = onlyMistakes,
                        pairCount = pairCount,
                        onSelectBook = {
                            selectedBookId = it
                            onlyMistakes = false
                        },
                        onToggleMistakes = { onlyMistakes = !onlyMistakes },
                        onSelectPairCount = { pairCount = it }
                    )
                }
                VerticalDivider(color = LocalSuCiColors.current.cardBorder)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .padding(horizontal = 28.dp, vertical = 20.dp),
                    contentAlignment = Alignment.TopCenter
                ) {
                    MatchBoardArea(
                        loading = loading,
                        onlyMistakes = onlyMistakes,
                        roundKey = "$roundSeq:$effectiveBookId:$onlyMistakes:$pairCount",
                        words = currentRoundWords,
                        isTabletWide = true,
                        autoPronounce = settings.autoPronounce,
                        onPronounce = { w -> ttsManager.speak(w) { msg -> onShowMessage(msg) } },
                        onMatched = { card, isFirstTryClean ->
                            totalMatchedWords += 1
                            combo += 1
                            if (isFirstTryClean) {
                                scope.launch {
                                    repository.recordReview(card, RecallRating.KNOWN, isMistakeDrill = onlyMistakes)
                                }
                            }
                        },
                        onMismatch = { card ->
                            combo = 0
                            scope.launch {
                                repository.recordReview(card, RecallRating.FORGOT, isMistakeDrill = onlyMistakes)
                            }
                        },
                        onRoundComplete = {
                            completedRounds += 1
                            advanceNextRound()
                        },
                        onSwitchToAllBooks = { onlyMistakes = false }
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MatchHeader()
                    OutlinedButton(
                        onClick = { advanceNextRound() },
                        enabled = currentRoundWords.isNotEmpty(),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("换一组")
                    }
                }

                // Compact source + size chips
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = onlyMistakes,
                        onClick = { onlyMistakes = !onlyMistakes },
                        label = { Text("仅练错题") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = LocalSuCiColors.current.mistakeContainer,
                            selectedLabelColor = LocalSuCiColors.current.mistake
                        )
                    )
                    wordbooks.forEach { wb ->
                        FilterChip(
                            selected = !onlyMistakes && effectiveBookId == wb.id,
                            onClick = {
                                selectedBookId = wb.id
                                onlyMistakes = false
                            },
                            label = { Text(wb.categoryEnum.label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(4, 5, 6).forEach { count ->
                            FilterChip(
                                selected = pairCount == count,
                                onClick = { pairCount = count },
                                label = { Text("${count}词") }
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (combo >= 2) {
                            SoftTag(
                                text = "连击 $combo",
                                containerColor = LocalSuCiColors.current.fuzzyContainer,
                                contentColor = LocalSuCiColors.current.fuzzy
                            )
                        }
                        SoftTag(text = "完成 ${completedRounds} 局")
                    }
                }

                MatchBoardArea(
                    loading = loading,
                    onlyMistakes = onlyMistakes,
                    roundKey = "$roundSeq:$effectiveBookId:$onlyMistakes:$pairCount",
                    words = currentRoundWords,
                    isTabletWide = false,
                    autoPronounce = settings.autoPronounce,
                    onPronounce = { w -> ttsManager.speak(w) { msg -> onShowMessage(msg) } },
                    onMatched = { card, isFirstTryClean ->
                        totalMatchedWords += 1
                        combo += 1
                        if (isFirstTryClean) {
                            scope.launch {
                                repository.recordReview(card, RecallRating.KNOWN, isMistakeDrill = onlyMistakes)
                            }
                        }
                    },
                    onMismatch = { card ->
                        combo = 0
                        scope.launch {
                            repository.recordReview(card, RecallRating.FORGOT, isMistakeDrill = onlyMistakes)
                        }
                    },
                    onRoundComplete = {
                        completedRounds += 1
                        advanceNextRound()
                    },
                    onSwitchToAllBooks = { onlyMistakes = false }
                )

                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun MatchHeader() {
    Column {
        Text(
            text = "连连看",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground
        )
        Text(
            text = "左侧英文与右侧释义点选配对",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun MatchStatsCard(
    completedRounds: Int,
    totalMatchedWords: Int,
    combo: Int,
    onShuffleNext: () -> Unit,
    canShuffle: Boolean
) {
    SuCiCard(modifier = Modifier.fillMaxWidth(), contentPadding = 18.dp) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(completedRounds.toString(), style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
                Text("完成局数", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Column {
                Text(totalMatchedWords.toString(), style = MaterialTheme.typography.headlineMedium, color = LocalSuCiColors.current.known)
                Text("连对词数", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Column {
                Text(combo.toString(), style = MaterialTheme.typography.headlineMedium, color = LocalSuCiColors.current.fuzzy)
                Text("当前连击", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(14.dp))
        Button(
            onClick = onShuffleNext,
            enabled = canShuffle,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp)
        ) {
            Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("换一组新词")
        }
    }
}

@Composable
private fun MatchFiltersCard(
    wordbooks: List<Pair<Long, String>>,
    selectedBookId: Long?,
    onlyMistakes: Boolean,
    pairCount: Int,
    onSelectBook: (Long) -> Unit,
    onToggleMistakes: () -> Unit,
    onSelectPairCount: (Int) -> Unit
) {
    SuCiCard(modifier = Modifier.fillMaxWidth(), contentPadding = 18.dp) {
        Text("每组词数", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(4, 5, 6).forEach { count ->
                FilterChip(
                    selected = pairCount == count,
                    onClick = { onSelectPairCount(count) },
                    label = { Text("${count} 词") }
                )
            }
        }

        Spacer(Modifier.height(14.dp))
        Text("词源范围", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            FilterChip(
                selected = onlyMistakes,
                onClick = onToggleMistakes,
                label = { Text("仅练错题本中的词") },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = LocalSuCiColors.current.mistakeContainer,
                    selectedLabelColor = LocalSuCiColors.current.mistake
                )
            )
            wordbooks.forEach { (id, name) ->
                FilterChip(
                    selected = !onlyMistakes && selectedBookId == id,
                    onClick = { onSelectBook(id) },
                    label = { Text(name) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                )
            }
        }
    }
}

@Composable
private fun MatchBoardArea(
    loading: Boolean,
    onlyMistakes: Boolean,
    roundKey: String,
    words: List<WordWithProgress>,
    isTabletWide: Boolean,
    autoPronounce: Boolean,
    onPronounce: (String) -> Unit,
    onMatched: (WordWithProgress, Boolean) -> Unit,
    onMismatch: (WordWithProgress) -> Unit,
    onRoundComplete: () -> Unit,
    onSwitchToAllBooks: () -> Unit
) {
    when {
        loading -> {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(260.dp),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(modifier = Modifier.size(30.dp), strokeWidth = 2.5.dp)
            }
        }

        words.isEmpty() -> {
            EmptyStateView(
                icon = Icons.Outlined.Extension,
                title = if (onlyMistakes) "错题本目前是空的" else "暂无可供连线的词条",
                subtitle = if (onlyMistakes) "先切换到普通词库玩几局，连错的词会自动出现在这里。" else "请先在词库中导入或选择一本词库。",
                actionLabel = if (onlyMistakes) "切换为词库练习" else null,
                onAction = if (onlyMistakes) onSwitchToAllBooks else null
            )
        }

        else -> {
            AnimatedContent(
                targetState = roundKey,
                transitionSpec = {
                    fadeIn(tween(240))
                        .togetherWith(fadeOut(tween(180)))
                        .using(SizeTransform(clip = false))
                },
                label = "match_round"
            ) { key ->
                MatchBoardInteractive(
                    roundKey = key,
                    words = words,
                    isTabletWide = isTabletWide,
                    autoPronounce = autoPronounce,
                    onPronounce = onPronounce,
                    onMatched = onMatched,
                    onMismatch = onMismatch,
                    onRoundComplete = onRoundComplete
                )
            }
        }
    }
}

@Composable
private fun MatchBoardInteractive(
    roundKey: String,
    words: List<WordWithProgress>,
    isTabletWide: Boolean,
    autoPronounce: Boolean,
    onPronounce: (String) -> Unit,
    onMatched: (WordWithProgress, Boolean) -> Unit,
    onMismatch: (WordWithProgress) -> Unit,
    onRoundComplete: () -> Unit
) {
    val semantic = LocalSuCiColors.current
    val cardById = remember(roundKey) { words.associateBy { it.word.id } }
    val matchRound = remember(roundKey) {
        val items = words.map {
            val w = it.word
            MatchPairItem(w.id, w.word, w.phonetic, w.partOfSpeech, w.meaning)
        }
        FunStudyHelpers.buildMatchRound(items)
    }

    var selectedLeftId by remember(roundKey) { mutableStateOf<Long?>(null) }
    var selectedRightId by remember(roundKey) { mutableStateOf<Long?>(null) }
    val matchedIds = remember(roundKey) { mutableStateListOf<Long>() }
    val missedIds = remember(roundKey) { mutableStateListOf<Long>() }
    var wrongPair by remember(roundKey) { mutableStateOf<Pair<Long, Long>?>(null) }

    var boardOriginInRoot by remember(roundKey) { mutableStateOf(Offset.Zero) }
    val leftAnchors = remember(roundKey) { mutableStateMapOf<Long, Offset>() }
    val rightAnchors = remember(roundKey) { mutableStateMapOf<Long, Offset>() }

    LaunchedEffect(wrongPair) {
        if (wrongPair != null) {
            delay(500)
            wrongPair = null
            selectedLeftId = null
            selectedRightId = null
        }
    }

    LaunchedEffect(matchedIds.size, matchRound.leftItems.size) {
        if (matchRound.leftItems.isNotEmpty() && matchedIds.size >= matchRound.leftItems.size) {
            delay(520)
            onRoundComplete()
        }
    }

    fun tryMatch(leftId: Long, rightId: Long) {
        if (wrongPair != null) return
        val card = cardById[leftId]
        if (leftId == rightId) {
            if (leftId !in matchedIds) {
                matchedIds.add(leftId)
                if (card != null) {
                    onMatched(card, leftId !in missedIds)
                }
            }
            selectedLeftId = null
            selectedRightId = null
        } else {
            wrongPair = leftId to rightId
            if (card != null && leftId !in missedIds) {
                missedIds.add(leftId)
                onMismatch(card)
            }
        }
    }

    Column(
        modifier = Modifier
            .widthIn(max = 760.dp)
            .fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "本组进度 ${matchedIds.size} / ${matchRound.leftItems.size}",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "连错词自动收录错题本",
                style = MaterialTheme.typography.bodySmall,
                color = semantic.mutedText
            )
        }

        Spacer(Modifier.height(14.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .onGloballyPositioned { coords ->
                    boardOriginInRoot = coords.positionInRoot()
                }
        ) {
            Canvas(modifier = Modifier.matchParentSize()) {
                val strokeWidth = 3.dp.toPx()

                matchedIds.forEach { id ->
                    val start = leftAnchors[id]
                    val end = rightAnchors[id]
                    if (start != null && end != null) {
                        val s = start - boardOriginInRoot
                        val e = end - boardOriginInRoot
                        val midX = (s.x + e.x) / 2f
                        val path = Path().apply {
                            moveTo(s.x, s.y)
                            cubicTo(midX, s.y, midX, e.y, e.x, e.y)
                        }
                        drawPath(
                            path = path,
                            color = semantic.known.copy(alpha = 0.65f),
                            style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                        )
                        drawCircle(semantic.known, radius = 4.dp.toPx(), center = s)
                        drawCircle(semantic.known, radius = 4.dp.toPx(), center = e)
                    }
                }

                wrongPair?.let { (leftId, rightId) ->
                    val start = leftAnchors[leftId]
                    val end = rightAnchors[rightId]
                    if (start != null && end != null) {
                        val s = start - boardOriginInRoot
                        val e = end - boardOriginInRoot
                        val midX = (s.x + e.x) / 2f
                        val path = Path().apply {
                            moveTo(s.x, s.y)
                            cubicTo(midX, s.y, midX, e.y, e.x, e.y)
                        }
                        drawPath(
                            path = path,
                            color = semantic.mistake.copy(alpha = 0.8f),
                            style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                        )
                        drawCircle(semantic.mistake, radius = 4.dp.toPx(), center = s)
                        drawCircle(semantic.mistake, radius = 4.dp.toPx(), center = e)
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    matchRound.leftItems.forEach { item ->
                        val isMatched = item.wordId in matchedIds
                        val isSelected = selectedLeftId == item.wordId
                        val isWrong = wrongPair?.first == item.wordId

                        val bg = when {
                            isMatched -> semantic.knownContainer
                            isWrong -> semantic.mistakeContainer
                            isSelected -> MaterialTheme.colorScheme.primaryContainer
                            else -> MaterialTheme.colorScheme.surface
                        }
                        val border = when {
                            isMatched -> semantic.known.copy(alpha = 0.7f)
                            isWrong -> semantic.mistake
                            isSelected -> MaterialTheme.colorScheme.primary
                            else -> semantic.cardBorder
                        }

                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .onGloballyPositioned { coords ->
                                    val pos = coords.positionInRoot()
                                    leftAnchors[item.wordId] = Offset(
                                        x = pos.x + coords.size.width.toFloat(),
                                        y = pos.y + coords.size.height / 2f
                                    )
                                }
                                .clip(RoundedCornerShape(14.dp))
                                .clickable(enabled = !isMatched && wrongPair == null) {
                                    if (autoPronounce) onPronounce(item.word)
                                    if (selectedRightId != null) {
                                        tryMatch(item.wordId, selectedRightId!!)
                                    } else {
                                        selectedLeftId = if (isSelected) null else item.wordId
                                    }
                                },
                            shape = RoundedCornerShape(14.dp),
                            color = bg,
                            border = BorderStroke(if (isSelected) 1.5.dp else 1.dp, border)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.word,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = when {
                                            isMatched -> semantic.known
                                            isWrong -> semantic.mistake
                                            else -> MaterialTheme.colorScheme.onSurface
                                        }
                                    )
                                    if (item.phonetic.isNotBlank()) {
                                        Text(
                                            text = item.phonetic,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { onPronounce(item.word) },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        Icons.Outlined.VolumeUp,
                                        contentDescription = "发音",
                                        modifier = Modifier.size(16.dp),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.width(if (isTabletWide) 56.dp else 32.dp))

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    matchRound.rightItems.forEach { item ->
                        val isMatched = item.wordId in matchedIds
                        val isSelected = selectedRightId == item.wordId
                        val isWrong = wrongPair?.second == item.wordId

                        val bg = when {
                            isMatched -> semantic.knownContainer
                            isWrong -> semantic.mistakeContainer
                            isSelected -> MaterialTheme.colorScheme.primaryContainer
                            else -> MaterialTheme.colorScheme.surface
                        }
                        val border = when {
                            isMatched -> semantic.known.copy(alpha = 0.7f)
                            isWrong -> semantic.mistake
                            isSelected -> MaterialTheme.colorScheme.primary
                            else -> semantic.cardBorder
                        }

                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .onGloballyPositioned { coords ->
                                    val pos = coords.positionInRoot()
                                    rightAnchors[item.wordId] = Offset(
                                        x = pos.x,
                                        y = pos.y + coords.size.height / 2f
                                    )
                                }
                                .clip(RoundedCornerShape(14.dp))
                                .clickable(enabled = !isMatched && wrongPair == null) {
                                    if (selectedLeftId != null) {
                                        tryMatch(selectedLeftId!!, item.wordId)
                                    } else {
                                        selectedRightId = if (isSelected) null else item.wordId
                                    }
                                },
                            shape = RoundedCornerShape(14.dp),
                            color = bg,
                            border = BorderStroke(if (isSelected) 1.5.dp else 1.dp, border)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 16.dp),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                Text(
                                    text = FunStudyHelpers.formatConciseMeaning(item.partOfSpeech, item.meaning),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = when {
                                        isMatched -> semantic.known
                                        isWrong -> semantic.mistake
                                        else -> MaterialTheme.colorScheme.onSurface
                                    },
                                    maxLines = 2
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))
        Text(
            text = "完成一组后自动切换下一组 · 也可随时点击「换一组」",
            style = MaterialTheme.typography.bodySmall,
            color = semantic.mutedText,
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center
        )
    }
}
