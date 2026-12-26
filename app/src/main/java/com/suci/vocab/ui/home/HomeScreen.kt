package com.suci.vocab.ui.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Book
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.suci.vocab.data.db.StudyLogEntity
import com.suci.vocab.data.db.WordbookSummary
import com.suci.vocab.data.prefs.UserSettings
import com.suci.vocab.data.repository.VocabRepository
import com.suci.vocab.domain.SessionType
import com.suci.vocab.domain.StudyMode
import com.suci.vocab.ui.StudyLaunchRequest
import com.suci.vocab.ui.adaptive.LocalWindowLayoutClass
import com.suci.vocab.ui.adaptive.WindowLayoutClass
import com.suci.vocab.ui.components.CalmProgressBar
import com.suci.vocab.ui.components.ProfileSwitcherDialog
import com.suci.vocab.ui.components.ProfileSwitcherPill
import com.suci.vocab.ui.components.SoftTag
import com.suci.vocab.ui.components.SuCiCard
import com.suci.vocab.ui.theme.LocalSuCiColors
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

@Composable
fun HomeScreen(
    repository: VocabRepository,
    settings: UserSettings,
    onStartStudy: (StudyLaunchRequest) -> Unit,
    onOpenImport: () -> Unit,
    onOpenPhotoScan: () -> Unit,
    onOpenMistakes: () -> Unit,
    onOpenWordbooks: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val activeProfile by repository.observeActiveProfile().collectAsState(initial = null)
    val wordbooks by repository.observeWordbookSummaries().collectAsState(initial = emptyList())
    val todayLog by repository.observeTodayLog().collectAsState(initial = null)
    val logs7Days by repository.observeLast7DaysLogs().collectAsState(initial = emptyList())
    val totalMistakes by repository.observeMistakeCount().collectAsState(initial = 0)
    val scope = rememberCoroutineScope()
    val layoutClass = LocalWindowLayoutClass.current

    var showProfileDialog by remember { mutableStateOf(false) }
    val activeBookId = activeProfile?.activeWordbookId?.takeIf { it > 0 } ?: settings.activeWordbookId
    val activeBook = wordbooks.firstOrNull { it.id == activeBookId } ?: wordbooks.firstOrNull()
    val defaultReviewMode = StudyMode.fromCode(settings.defaultStudyMode)

    val horizontalPadding by animateDpAsState(
        targetValue = if (layoutClass == WindowLayoutClass.EXPANDED) 36.dp else 20.dp,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "home_padding"
    )
    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = horizontalPadding, vertical = 20.dp)
    ) {
        // Header row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "素词",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    ProfileSwitcherPill(
                        profileName = activeProfile?.name ?: "默认用户",
                        onClick = { showProfileDialog = true }
                    )
                }
                Text(
                    text = todayGreeting(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(
                    onClick = onOpenPhotoScan,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CameraAlt,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("拍照提词")
                }
                TextButton(
                    onClick = onOpenImport,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.FileUpload,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("导入")
                }
            }
        }

        Spacer(Modifier.height(20.dp))

        AnimatedContent(
            targetState = layoutClass == WindowLayoutClass.EXPANDED,
            transitionSpec = {
                fadeIn(tween(260))
                    .togetherWith(fadeOut(tween(180)))
                    .using(SizeTransform(clip = false))
            },
            label = "home_reflow"
        ) { isExpanded ->
        if (isExpanded) {
            // Balanced 2-column tablet dashboard
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(24.dp),
                verticalAlignment = Alignment.Top
            ) {
                Column(
                    modifier = Modifier.weight(1.15f),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    ActiveWordbookSwitcher(
                        wordbooks = wordbooks,
                        activeBook = activeBook,
                        onSelect = { id -> scope.launch { repository.setActiveWordbookId(id) } }
                    )
                    TodayPlanCard(
                        activeBook = activeBook,
                        todayLog = todayLog,
                        dailyNewTarget = settings.dailyNewTarget,
                        defaultReviewMode = defaultReviewMode,
                        totalMistakes = totalMistakes,
                        onStartNewLearn = {
                            activeBook?.let { book ->
                                onStartStudy(
                                    StudyLaunchRequest(
                                        sessionType = SessionType.NEW_LEARN,
                                        wordbookId = book.id,
                                        initialMode = StudyMode.FLASHCARD,
                                        title = "${book.name} · 新学"
                                    )
                                )
                            }
                        },
                        onStartMixedReview = {
                            activeBook?.let { book ->
                                onStartStudy(
                                    StudyLaunchRequest(
                                        sessionType = SessionType.MIXED_REVIEW,
                                        wordbookId = book.id,
                                        initialMode = defaultReviewMode,
                                        title = "混合复习巩固"
                                    )
                                )
                            }
                        },
                        onStartMistakes = {
                            onStartStudy(
                                StudyLaunchRequest(
                                    sessionType = SessionType.MISTAKE_DRILL,
                                    wordbookId = null,
                                    initialMode = StudyMode.MIXED,
                                    title = "错题重练"
                                )
                            )
                        }
                    )
                }

                Column(
                    modifier = Modifier.weight(0.85f),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    WeeklyRhythmCard(logs7Days = logs7Days)
                    QuickStageOverviewCard(
                        wordbooks = wordbooks,
                        activeBookId = activeBook?.id,
                        onPickWordbook = { id -> scope.launch { repository.setActiveWordbookId(id) } },
                        onOpenWordbooks = onOpenWordbooks
                    )
                }
            }
        } else {
            // Clean vertical layout for phone & medium widths
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                ActiveWordbookSwitcher(
                    wordbooks = wordbooks,
                    activeBook = activeBook,
                    onSelect = { id -> scope.launch { repository.setActiveWordbookId(id) } }
                )
                TodayPlanCard(
                    activeBook = activeBook,
                    todayLog = todayLog,
                    dailyNewTarget = settings.dailyNewTarget,
                    defaultReviewMode = defaultReviewMode,
                    totalMistakes = totalMistakes,
                    onStartNewLearn = {
                        activeBook?.let { book ->
                            onStartStudy(
                                StudyLaunchRequest(
                                    sessionType = SessionType.NEW_LEARN,
                                    wordbookId = book.id,
                                    initialMode = StudyMode.FLASHCARD,
                                    title = "${book.name} · 新学"
                                )
                            )
                        }
                    },
                    onStartMixedReview = {
                        activeBook?.let { book ->
                            onStartStudy(
                                StudyLaunchRequest(
                                    sessionType = SessionType.MIXED_REVIEW,
                                    wordbookId = book.id,
                                    initialMode = defaultReviewMode,
                                    title = "混合复习巩固"
                                )
                            )
                        }
                    },
                    onStartMistakes = {
                        onStartStudy(
                            StudyLaunchRequest(
                                sessionType = SessionType.MISTAKE_DRILL,
                                wordbookId = null,
                                initialMode = StudyMode.MIXED,
                                title = "错题重练"
                            )
                        )
                    }
                )
                WeeklyRhythmCard(logs7Days = logs7Days)
                QuickStageOverviewCard(
                    wordbooks = wordbooks,
                    activeBookId = activeBook?.id,
                    onPickWordbook = { id -> scope.launch { repository.setActiveWordbookId(id) } },
                    onOpenWordbooks = onOpenWordbooks
                )
            }
        }
        }

        Spacer(Modifier.height(16.dp))
    }

    if (showProfileDialog) {
        ProfileSwitcherDialog(
            repository = repository,
            activeProfileId = activeProfile?.id ?: settings.activeProfileId,
            onDismiss = { showProfileDialog = false },
            onShowMessage = onShowMessage
        )
    }
}

@Composable
private fun ActiveWordbookSwitcher(
    wordbooks: List<WordbookSummary>,
    activeBook: WordbookSummary?,
    onSelect: (Long) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }

    Box {
        SuCiCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = 16.dp,
            onClick = { if (wordbooks.isNotEmpty()) expanded = true }
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Book,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = activeBook?.name ?: "暂无词库",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        activeBook?.let {
                            SoftTag(text = it.categoryEnum.label)
                        }
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = if (activeBook != null) {
                            "共 ${activeBook.totalWords} 词 · 已掌握 ${activeBook.masteredWords} 词"
                        } else {
                            "点击切换或导入你的词库"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Icon(
                    imageVector = Icons.Outlined.KeyboardArrowDown,
                    contentDescription = "切换词库",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            wordbooks.forEach { book ->
                DropdownMenuItem(
                    text = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(book.name, fontWeight = if (book.id == activeBook?.id) FontWeight.SemiBold else FontWeight.Normal)
                            SoftTag(text = "${book.totalWords}词")
                        }
                    },
                    onClick = {
                        expanded = false
                        onSelect(book.id)
                    }
                )
            }
        }
    }
}

@Composable
private fun TodayPlanCard(
    activeBook: WordbookSummary?,
    todayLog: StudyLogEntity?,
    dailyNewTarget: Int,
    defaultReviewMode: StudyMode,
    totalMistakes: Int,
    onStartNewLearn: () -> Unit,
    onStartMixedReview: () -> Unit,
    onStartMistakes: () -> Unit
) {
    val semantic = LocalSuCiColors.current
    val learnedNewToday = todayLog?.newWordsCount ?: 0
    val reviewedToday = (todayLog?.reviewedWordsCount ?: 0) + (todayLog?.mistakeReviewedCount ?: 0)
    val remainingNew = (dailyNewTarget - learnedNewToday).coerceAtLeast(0)
        .coerceAtMost(activeBook?.newWords ?: 0)
    val dueCount = activeBook?.dueWords ?: 0
    val learnedTotalInBook = (activeBook?.masteredWords ?: 0) + (activeBook?.learningWords ?: 0)

    SuCiCard(modifier = Modifier.fillMaxWidth(), contentPadding = 22.dp) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "今日计划",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            SoftTag(
                text = "今日已学 ${learnedNewToday + reviewedToday} 词",
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }

        Spacer(Modifier.height(20.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            MetricBlock(value = remainingNew.toString(), label = "今日待新学")
            MetricBlock(value = dueCount.toString(), label = "待复习巩固")
            MetricBlock(
                value = totalMistakes.toString(),
                label = "错题待练",
                valueColor = if (totalMistakes > 0) semantic.mistake else MaterialTheme.colorScheme.onSurface
            )
        }

        Spacer(Modifier.height(20.dp))

        // Mastery progress bar
        val progress = activeBook?.masteryFraction ?: 0f
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "词库掌握度",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "${(progress * 100).toInt()}%",
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Spacer(Modifier.height(8.dp))
        CalmProgressBar(progress = progress)

        Spacer(Modifier.height(20.dp))

        // Stage 1: New Learn Mode (direct meaning + example card)
        Button(
            onClick = onStartNewLearn,
            enabled = activeBook != null && activeBook.newWords > 0,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
        ) {
            Text(
                text = if (remainingNew > 0) "新学模式 · 认识新词 ($remainingNew)" else "新学模式 · 再学一组",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium
            )
            Spacer(Modifier.width(6.dp))
            Icon(Icons.Outlined.ArrowForward, contentDescription = null, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = "卡片直接展示释义与双语例句，先建立初印象",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(Modifier.height(14.dp))

        // Stage 2: Mixed Consolidation / Review Mode
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .clickable(enabled = activeBook != null && learnedTotalInBook > 0, onClick = onStartMixedReview),
            shape = RoundedCornerShape(14.dp),
            color = if (learnedTotalInBook > 0) MaterialTheme.colorScheme.primaryContainer
            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
        ) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (dueCount > 0) "复习巩固 · ${defaultReviewMode.label} ($dueCount)" else "复习巩固 · ${defaultReviewMode.label}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (learnedTotalInBook > 0) MaterialTheme.colorScheme.onPrimaryContainer
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Icon(
                        Icons.Outlined.ArrowForward,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = if (learnedTotalInBook > 0) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(3.dp))
                Text(
                    text = if (learnedTotalInBook > 0) {
                        "刚学新词 + 到期旧词 · 选义 / 拼词 / 拼写 / 卡片混合强化"
                    } else {
                        "先在「新学模式」认识第一组新词，即可开启混合巩固"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (learnedTotalInBook > 0) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (totalMistakes > 0) {
            Spacer(Modifier.height(10.dp))
            OutlinedButton(
                onClick = onStartMistakes,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = semantic.mistake
                )
            ) {
                Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "错题重练（$totalMistakes 词待攻克）",
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
    }
}

@Composable
private fun MetricBlock(
    value: String,
    label: String,
    valueColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface
) {
    Column(horizontalAlignment = Alignment.Start) {
        Text(
            text = value,
            style = MaterialTheme.typography.headlineLarge,
            color = valueColor,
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

@Composable
private fun WeeklyRhythmCard(logs7Days: List<StudyLogEntity>) {
    val formatter = remember { DateTimeFormatter.ISO_LOCAL_DATE }
    val today = LocalDate.now()
    val logMap = remember(logs7Days) { logs7Days.associateBy { it.dateKey } }
    val days = remember(logMap, today) {
        (6 downTo 0).map { offset ->
            val date = today.minusDays(offset.toLong())
            val key = date.format(formatter)
            val entry = logMap[key]
            val total = (entry?.newWordsCount ?: 0) +
                (entry?.reviewedWordsCount ?: 0) +
                (entry?.mistakeReviewedCount ?: 0)
            val dayLabel = if (offset == 0) {
                "今"
            } else {
                date.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.CHINESE)
            }
            Triple(dayLabel, total, offset == 0)
        }
    }
    val maxTotal = (days.maxOfOrNull { it.second } ?: 1).coerceAtLeast(10)
    val weeklySum = days.sumOf { it.second }

    SuCiCard(modifier = Modifier.fillMaxWidth(), contentPadding = 20.dp) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "七日节奏",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "共 $weeklySum 词次",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.height(18.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(92.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom
        ) {
            days.forEach { (label, count, isToday) ->
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Bottom
                ) {
                    if (count > 0) {
                        Text(
                            text = count.toString(),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(4.dp))
                    }
                    val fraction = (count.toFloat() / maxTotal.toFloat()).coerceIn(0f, 1f)
                    val barHeight = if (count == 0) 6.dp else (14f + fraction * 48f).dp
                    Box(
                        modifier = Modifier
                            .width(18.dp)
                            .height(barHeight)
                            .clip(RoundedCornerShape(6.dp))
                            .background(
                                when {
                                    count == 0 -> MaterialTheme.colorScheme.surfaceVariant
                                    isToday -> MaterialTheme.colorScheme.primary
                                    else -> MaterialTheme.colorScheme.primary.copy(alpha = 0.42f)
                                }
                            )
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = if (isToday) FontWeight.SemiBold else FontWeight.Normal
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickStageOverviewCard(
    wordbooks: List<WordbookSummary>,
    activeBookId: Long?,
    onPickWordbook: (Long) -> Unit,
    onOpenWordbooks: () -> Unit
) {
    SuCiCard(modifier = Modifier.fillMaxWidth(), contentPadding = 20.dp) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "快速切换词库",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            TextButton(
                onClick = onOpenWordbooks,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
            ) {
                Text("全部管理", style = MaterialTheme.typography.labelMedium)
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            wordbooks.forEach { book ->
                val active = book.id == activeBookId
                Surface(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onPickWordbook(book.id) },
                    shape = RoundedCornerShape(12.dp),
                    color = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (active) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.outlineVariant
                                    )
                            )
                            Text(
                                text = book.categoryEnum.label,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "${book.masteredWords}/${book.totalWords}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

private fun todayGreeting(): String {
    val hour = java.time.LocalTime.now().hour
    return when {
        hour < 11 -> "晨光正好，安静记几个词"
        hour < 14 -> "午间小憩，轻松巩固记忆"
        hour < 19 -> "午后专注，稳步积累词汇"
        else -> "晚间静心，复习今天的错题"
    }
}
