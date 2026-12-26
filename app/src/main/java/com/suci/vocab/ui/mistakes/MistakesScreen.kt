package com.suci.vocab.ui.mistakes

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.suci.vocab.audio.WordTtsManager
import com.suci.vocab.data.db.WordWithProgress
import com.suci.vocab.data.prefs.UserSettings
import com.suci.vocab.data.repository.VocabRepository
import com.suci.vocab.domain.SessionType
import com.suci.vocab.domain.StudyMode
import com.suci.vocab.ui.StudyLaunchRequest
import com.suci.vocab.ui.adaptive.LocalWindowLayoutClass
import com.suci.vocab.ui.adaptive.WindowLayoutClass
import com.suci.vocab.ui.components.EmptyStateView
import com.suci.vocab.ui.components.MistakeDots
import com.suci.vocab.ui.components.ProfileSwitcherDialog
import com.suci.vocab.ui.components.ProfileSwitcherPill
import com.suci.vocab.ui.components.SoftTag
import com.suci.vocab.ui.components.SuCiCard
import com.suci.vocab.ui.theme.LocalSuCiColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class MistakeSort(val label: String) {
    MOST_FREQUENT("错误次数最多"),
    RECENT("最近出错")
}

@Composable
fun MistakesScreen(
    repository: VocabRepository,
    ttsManager: WordTtsManager,
    settings: UserSettings,
    onStartStudy: (StudyLaunchRequest) -> Unit,
    onOpenPhotoScan: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val activeProfile by repository.observeActiveProfile().collectAsState(initial = null)
    val allMistakes by repository.observeAllMistakes().collectAsState(initial = emptyList())
    val wordbooks by repository.observeWordbookSummaries().collectAsState(initial = emptyList())
    val layoutClass = LocalWindowLayoutClass.current
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    var showProfileDialog by remember { mutableStateOf(false) }
    var selectedBookId by remember { mutableStateOf<Long?>(null) }
    var onlyHighFrequency by remember { mutableStateOf(false) }
    var sortMode by remember { mutableStateOf(MistakeSort.MOST_FREQUENT) }
    var drillMode by remember(settings.defaultStudyMode) {
        mutableStateOf(StudyMode.fromCode(settings.defaultStudyMode))
    }
    var expandedId by remember { mutableStateOf<Long?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val ok = runCatching {
                    val csv = repository.exportMistakesToCsv()
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(csv.toByteArray(Charsets.UTF_8))
                        }
                    }
                }.isSuccess
                onShowMessage(if (ok) "错题本已导出为 CSV" else "导出失败，请重试")
            }
        }
    }

    val stubbornCount = remember(allMistakes) { allMistakes.count { it.mistakeCount >= 3 } }

    val filteredMistakes = remember(allMistakes, selectedBookId, onlyHighFrequency, sortMode) {
        allMistakes
            .filter { item ->
                (selectedBookId == null || item.word.wordbookId == selectedBookId) &&
                    (!onlyHighFrequency || item.mistakeCount >= 3)
            }
            .let { list ->
                when (sortMode) {
                    MistakeSort.MOST_FREQUENT -> list.sortedWith(
                        compareByDescending<WordWithProgress> { it.mistakeCount }
                            .thenByDescending { it.lastMistakeAt ?: 0L }
                    )
                    MistakeSort.RECENT -> list.sortedByDescending { it.lastMistakeAt ?: 0L }
                }
            }
    }

    val launchDrill = {
        onStartStudy(
            StudyLaunchRequest(
                sessionType = SessionType.MISTAKE_DRILL,
                wordbookId = selectedBookId,
                initialMode = drillMode,
                onlyHighFrequencyMistakes = onlyHighFrequency,
                title = if (onlyHighFrequency) "高频错题重练" else "错题重练"
            )
        )
    }

    val profileDisplayName = activeProfile?.name ?: "默认用户"
    val launchExport = {
        val safeName = profileDisplayName.replace(Regex("[\\\\/:*?\"<>|]"), "_")
        exportLauncher.launch("素词错题本-$safeName.csv")
    }

    AnimatedContent(
        targetState = layoutClass == WindowLayoutClass.EXPANDED,
        transitionSpec = {
            fadeIn(tween(260))
                .togetherWith(fadeOut(tween(180)))
                .using(SizeTransform(clip = false))
        },
        label = "mistakes_reflow"
    ) { isExpanded ->
    if (isExpanded) {
        Row(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .width(360.dp)
                    .fillMaxHeight()
                    .padding(horizontal = 20.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                MistakesHeader(
                    profileName = profileDisplayName,
                    hasMistakes = allMistakes.isNotEmpty(),
                    onSwitchProfile = { showProfileDialog = true },
                    onPhotoScan = onOpenPhotoScan,
                    onExport = launchExport
                )
                MistakesSummaryCard(
                    totalCount = allMistakes.size,
                    stubbornCount = stubbornCount,
                    graduationStreak = settings.mistakeGraduationStreak,
                    drillMode = drillMode,
                    onSelectDrillMode = { drillMode = it },
                    filteredCount = filteredMistakes.size,
                    onStartDrill = launchDrill
                )
                MistakesFilterControls(
                    wordbooks = wordbooks.map { it.id to it.name },
                    selectedBookId = selectedBookId,
                    onSelectBook = { selectedBookId = it },
                    onlyHighFrequency = onlyHighFrequency,
                    onToggleHighFreq = { onlyHighFrequency = it },
                    sortMode = sortMode,
                    onSelectSort = { sortMode = it }
                )
            }
            VerticalDivider(color = LocalSuCiColors.current.cardBorder)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(horizontal = 24.dp, vertical = 20.dp)
            ) {
                MistakeListSection(
                    items = filteredMistakes,
                    graduationStreak = settings.mistakeGraduationStreak,
                    expandedId = expandedId,
                    onToggleExpand = { id -> expandedId = if (expandedId == id) null else id },
                    onSpeak = { ttsManager.speak(it) { msg -> onShowMessage(msg) } },
                    onMarkGraduated = { item ->
                        scope.launch {
                            repository.markMistakeGraduated(item.word.id)
                            onShowMessage("已将「${item.word.word}」移出错题本")
                        }
                    }
                )
            }
        }
    } else {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 20.dp)
        ) {
            MistakesHeader(
                profileName = profileDisplayName,
                hasMistakes = allMistakes.isNotEmpty(),
                onSwitchProfile = { showProfileDialog = true },
                onPhotoScan = onOpenPhotoScan,
                onExport = launchExport
            )
            Spacer(Modifier.height(14.dp))
            MistakesSummaryCard(
                totalCount = allMistakes.size,
                stubbornCount = stubbornCount,
                graduationStreak = settings.mistakeGraduationStreak,
                drillMode = drillMode,
                onSelectDrillMode = { drillMode = it },
                filteredCount = filteredMistakes.size,
                onStartDrill = launchDrill
            )
            Spacer(Modifier.height(12.dp))
            MistakesFilterControls(
                wordbooks = wordbooks.map { it.id to it.name },
                selectedBookId = selectedBookId,
                onSelectBook = { selectedBookId = it },
                onlyHighFrequency = onlyHighFrequency,
                onToggleHighFreq = { onlyHighFrequency = it },
                sortMode = sortMode,
                onSelectSort = { sortMode = it }
            )
            Spacer(Modifier.height(12.dp))
            MistakeListSection(
                items = filteredMistakes,
                graduationStreak = settings.mistakeGraduationStreak,
                expandedId = expandedId,
                onToggleExpand = { id -> expandedId = if (expandedId == id) null else id },
                onSpeak = { ttsManager.speak(it) { msg -> onShowMessage(msg) } },
                onMarkGraduated = { item ->
                    scope.launch {
                        repository.markMistakeGraduated(item.word.id)
                        onShowMessage("已将「${item.word.word}」移出错题本")
                    }
                }
            )
        }
    }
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
private fun MistakesHeader(
    profileName: String,
    hasMistakes: Boolean,
    onSwitchProfile: () -> Unit,
    onPhotoScan: () -> Unit,
    onExport: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "错题本",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
            ProfileSwitcherPill(
                profileName = profileName,
                onClick = onSwitchProfile
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(
                onClick = onPhotoScan,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Icon(Icons.Outlined.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("拍照录词")
            }
            if (hasMistakes) {
                TextButton(
                    onClick = onExport,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Icon(Icons.Outlined.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("导出")
                }
            }
        }
    }
}

@Composable
private fun MistakesSummaryCard(
    totalCount: Int,
    stubbornCount: Int,
    graduationStreak: Int,
    drillMode: StudyMode,
    onSelectDrillMode: (StudyMode) -> Unit,
    filteredCount: Int,
    onStartDrill: () -> Unit
) {
    val semantic = LocalSuCiColors.current
    SuCiCard(modifier = Modifier.fillMaxWidth(), contentPadding = 20.dp) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = totalCount.toString(),
                    style = MaterialTheme.typography.headlineLarge,
                    color = if (totalCount > 0) semantic.mistake else MaterialTheme.colorScheme.onSurface
                )
                Text("待攻克错题", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Column {
                Text(
                    text = stubbornCount.toString(),
                    style = MaterialTheme.typography.headlineLarge,
                    color = if (stubbornCount > 0) semantic.fuzzy else MaterialTheme.colorScheme.onSurface
                )
                Text("高频错题 (≥3次)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = "连续答对 $graduationStreak 次后自动移出错题本，答错会在本轮立即重排巩固。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(14.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            StudyMode.entries.forEach { mode ->
                val selected = mode == drillMode
                Surface(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onSelectDrillMode(mode) },
                    shape = RoundedCornerShape(10.dp),
                    color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                ) {
                    Text(
                        text = "${mode.label}重练",
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        Button(
            onClick = onStartDrill,
            enabled = filteredCount > 0,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
        ) {
            Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("开始错题重练（$filteredCount 词）")
        }
    }
}

@Composable
private fun MistakesFilterControls(
    wordbooks: List<Pair<Long, String>>,
    selectedBookId: Long?,
    onSelectBook: (Long?) -> Unit,
    onlyHighFrequency: Boolean,
    onToggleHighFreq: (Boolean) -> Unit,
    sortMode: MistakeSort,
    onSelectSort: (MistakeSort) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = onlyHighFrequency,
                onClick = { onToggleHighFreq(!onlyHighFrequency) },
                label = { Text("仅看高频 (≥3次)") },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = LocalSuCiColors.current.fuzzyContainer,
                    selectedLabelColor = LocalSuCiColors.current.fuzzy
                )
            )
            MistakeSort.entries.forEach { sort ->
                FilterChip(
                    selected = sortMode == sort,
                    onClick = { onSelectSort(sort) },
                    label = { Text(sort.label) }
                )
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = selectedBookId == null,
                onClick = { onSelectBook(null) },
                label = { Text("全部词库") },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
            )
            wordbooks.forEach { (id, name) ->
                FilterChip(
                    selected = selectedBookId == id,
                    onClick = { onSelectBook(if (selectedBookId == id) null else id) },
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
private fun MistakeListSection(
    items: List<WordWithProgress>,
    graduationStreak: Int,
    expandedId: Long?,
    onToggleExpand: (Long) -> Unit,
    onSpeak: (String) -> Unit,
    onMarkGraduated: (WordWithProgress) -> Unit
) {
    val semantic = LocalSuCiColors.current
    if (items.isEmpty()) {
        EmptyStateView(
            icon = Icons.Outlined.CheckCircle,
            title = "错题本干干净净",
            subtitle = "学习过程中标记「不认识」或「模糊」，以及测验/拼写答错的单词会自动收录到这里，方便反复巩固。"
        )
        return
    }
    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        items(items, key = { it.word.id }) { item ->
            val expanded = expandedId == item.word.id
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { onToggleExpand(item.word.id) },
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, semantic.cardBorder)
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = item.word.word,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                SoftTag(
                                    text = "错 ${item.mistakeCount} 次",
                                    containerColor = semantic.mistakeContainer,
                                    contentColor = semantic.mistake
                                )
                            }
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = buildString {
                                    if (item.word.partOfSpeech.isNotBlank()) append(item.word.partOfSpeech).append(" ")
                                    append(item.word.meaning)
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { onSpeak(item.word.word) }) {
                            Icon(
                                Icons.Outlined.VolumeUp,
                                contentDescription = "发音",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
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
                                completed = item.consecutiveCorrectInMistake,
                                target = graduationStreak
                            )
                        }
                        Text(
                            text = item.wordbookName,
                            style = MaterialTheme.typography.labelSmall,
                            color = semantic.mutedText
                        )
                    }

                    if (expanded) {
                        Spacer(Modifier.height(10.dp))
                        if (item.word.exampleEn.isNotBlank()) {
                            Text(
                                text = item.word.exampleEn,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            if (item.word.exampleZh.isNotBlank()) {
                                Text(
                                    text = item.word.exampleZh,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                        }
                        TextButton(
                            onClick = { onMarkGraduated(item) },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text("标记已掌握并移出", color = semantic.known)
                        }
                    }
                }
            }
        }
    }
}
