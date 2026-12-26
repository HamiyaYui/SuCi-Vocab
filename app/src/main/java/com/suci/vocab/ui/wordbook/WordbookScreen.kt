package com.suci.vocab.ui.wordbook

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.suci.vocab.data.db.MasteryStatus
import com.suci.vocab.data.db.WordWithProgress
import com.suci.vocab.data.db.WordbookCategory
import com.suci.vocab.data.db.WordbookSummary
import com.suci.vocab.data.prefs.UserSettings
import com.suci.vocab.data.repository.VocabRepository
import com.suci.vocab.domain.SessionType
import com.suci.vocab.domain.StudyMode
import com.suci.vocab.ui.StudyLaunchRequest
import com.suci.vocab.ui.adaptive.LocalWindowLayoutClass
import com.suci.vocab.ui.adaptive.WindowLayoutClass
import com.suci.vocab.ui.components.CalmProgressBar
import com.suci.vocab.ui.components.EmptyStateView
import com.suci.vocab.ui.components.MasteryBadge
import com.suci.vocab.ui.components.SoftTag
import com.suci.vocab.ui.components.SuCiCard
import com.suci.vocab.ui.theme.LocalSuCiColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class WordListFilter(val label: String) {
    ALL("全部"),
    NEW("未学"),
    LEARNING("学习中"),
    MASTERED("已掌握"),
    MISTAKE("错题")
}

@Composable
fun WordbookScreen(
    repository: VocabRepository,
    ttsManager: WordTtsManager,
    settings: UserSettings,
    preselectedWordbookId: Long?,
    onClearPreselect: () -> Unit,
    onStartStudy: (StudyLaunchRequest) -> Unit,
    onOpenImport: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val wordbooks by repository.observeWordbookSummaries().collectAsState(initial = emptyList())
    val layoutClass = LocalWindowLayoutClass.current
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    var selectedCategory by remember { mutableStateOf<WordbookCategory?>(null) }
    var selectedBookId by rememberSaveable { mutableStateOf<Long?>(null) }
    var showDetailOnCompact by rememberSaveable { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<WordbookSummary?>(null) }
    var pendingExportBook by remember { mutableStateOf<WordbookSummary?>(null) }

    LaunchedEffect(preselectedWordbookId, wordbooks) {
        if (preselectedWordbookId != null && wordbooks.any { it.id == preselectedWordbookId }) {
            selectedBookId = preselectedWordbookId
            showDetailOnCompact = true
            onClearPreselect()
        } else if (selectedBookId == null && wordbooks.isNotEmpty() && layoutClass == WindowLayoutClass.EXPANDED) {
            selectedBookId = wordbooks.firstOrNull { it.id == settings.activeWordbookId }?.id ?: wordbooks.first().id
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri: Uri? ->
        val book = pendingExportBook
        pendingExportBook = null
        if (uri != null && book != null) {
            scope.launch {
                val ok = runCatching {
                    val csv = repository.exportWordbookToCsv(book.id)
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(csv.toByteArray(Charsets.UTF_8))
                        }
                    }
                }.isSuccess
                onShowMessage(if (ok) "已导出「${book.name}」为 CSV" else "导出失败，请重试")
            }
        }
    }

    val filteredBooks = remember(wordbooks, selectedCategory) {
        if (selectedCategory == null) wordbooks
        else wordbooks.filter { it.categoryEnum == selectedCategory }
    }

    val activeSelectedBook = wordbooks.firstOrNull { it.id == selectedBookId }

    BackHandler(
        enabled = layoutClass != WindowLayoutClass.EXPANDED &&
            showDetailOnCompact &&
            activeSelectedBook != null
    ) {
        showDetailOnCompact = false
    }

    val wordbookLayoutState = when {
        layoutClass == WindowLayoutClass.EXPANDED -> 2
        showDetailOnCompact && activeSelectedBook != null -> 1
        else -> 0
    }

    AnimatedContent(
        targetState = wordbookLayoutState,
        transitionSpec = {
            val isPush = targetState == 1 && initialState == 0
            val isPop = targetState == 0 && initialState == 1
            when {
                isPush -> (fadeIn(tween(220)) + slideInHorizontally(tween(240)) { it / 12 })
                    .togetherWith(fadeOut(tween(150)) + slideOutHorizontally(tween(180)) { -it / 16 })
                isPop -> (fadeIn(tween(220)) + slideInHorizontally(tween(240)) { -it / 16 })
                    .togetherWith(fadeOut(tween(150)) + slideOutHorizontally(tween(180)) { it / 12 })
                else -> fadeIn(tween(260)).togetherWith(fadeOut(tween(180)))
            }.using(SizeTransform(clip = false))
        },
        label = "wordbook_reflow"
    ) { layoutState ->
    if (layoutState == 2) {
        // Tablet Master-Detail split view
        Row(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .width(360.dp)
                    .fillMaxHeight()
                    .padding(horizontal = 20.dp, vertical = 20.dp)
            ) {
                WordbookListHeader(onOpenImport = onOpenImport)
                Spacer(Modifier.height(12.dp))
                CategoryFilterRow(selectedCategory = selectedCategory, onSelect = { selectedCategory = it })
                Spacer(Modifier.height(14.dp))
                WordbookListBody(
                    books = filteredBooks,
                    activeStudyBookId = settings.activeWordbookId,
                    highlightedBookId = selectedBookId,
                    onOpenBook = { selectedBookId = it.id },
                    onSetActive = {
                        scope.launch {
                            repository.setActiveWordbookId(it.id)
                            onShowMessage("已设为当前学习词库：${it.name}")
                        }
                    },
                    onPractice = {
                        onStartStudy(
                            StudyLaunchRequest(
                                sessionType = SessionType.WORDBOOK_PRACTICE,
                                wordbookId = it.id,
                                initialMode = StudyMode.fromCode(settings.defaultStudyMode),
                                title = it.name
                            )
                        )
                    },
                    onExport = {
                        pendingExportBook = it
                        exportLauncher.launch("${it.name}.csv")
                    },
                    onDelete = { deleteTarget = it }
                )
            }
            VerticalDivider(color = LocalSuCiColors.current.cardBorder)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            ) {
                if (activeSelectedBook != null) {
                    WordbookDetailPane(
                        book = activeSelectedBook,
                        repository = repository,
                        ttsManager = ttsManager,
                        isCurrentActive = activeSelectedBook.id == settings.activeWordbookId,
                        showBackButton = false,
                        onBack = {},
                        onSetActive = {
                            scope.launch {
                                repository.setActiveWordbookId(activeSelectedBook.id)
                                onShowMessage("已设为当前学习词库")
                            }
                        },
                        onPractice = {
                            onStartStudy(
                                StudyLaunchRequest(
                                    sessionType = SessionType.WORDBOOK_PRACTICE,
                                    wordbookId = activeSelectedBook.id,
                                    initialMode = StudyMode.fromCode(settings.defaultStudyMode),
                                    title = activeSelectedBook.name
                                )
                            )
                        },
                        onShowMessage = onShowMessage
                    )
                } else {
                    EmptyStateView(
                        icon = Icons.Outlined.AutoStories,
                        title = "请选择左侧词库",
                        subtitle = "可以浏览词条、编辑备注、手动添词或一键开始练习。"
                    )
                }
            }
        }
    } else if (layoutState == 1 && activeSelectedBook != null) {
        WordbookDetailPane(
            book = activeSelectedBook,
            repository = repository,
            ttsManager = ttsManager,
            isCurrentActive = activeSelectedBook.id == settings.activeWordbookId,
            showBackButton = true,
            onBack = { showDetailOnCompact = false },
            onSetActive = {
                scope.launch {
                    repository.setActiveWordbookId(activeSelectedBook.id)
                    onShowMessage("已设为当前学习词库")
                }
            },
            onPractice = {
                onStartStudy(
                    StudyLaunchRequest(
                        sessionType = SessionType.WORDBOOK_PRACTICE,
                        wordbookId = activeSelectedBook.id,
                        initialMode = StudyMode.fromCode(settings.defaultStudyMode),
                        title = activeSelectedBook.name
                    )
                )
            },
            onShowMessage = onShowMessage
        )
    } else {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 20.dp)
        ) {
            WordbookListHeader(onOpenImport = onOpenImport)
            Spacer(Modifier.height(12.dp))
            CategoryFilterRow(selectedCategory = selectedCategory, onSelect = { selectedCategory = it })
            Spacer(Modifier.height(14.dp))
            WordbookListBody(
                books = filteredBooks,
                activeStudyBookId = settings.activeWordbookId,
                highlightedBookId = null,
                onOpenBook = {
                    selectedBookId = it.id
                    showDetailOnCompact = true
                },
                onSetActive = {
                    scope.launch {
                        repository.setActiveWordbookId(it.id)
                        onShowMessage("已设为当前学习词库：${it.name}")
                    }
                },
                onPractice = {
                    onStartStudy(
                        StudyLaunchRequest(
                            sessionType = SessionType.WORDBOOK_PRACTICE,
                            wordbookId = it.id,
                            initialMode = StudyMode.fromCode(settings.defaultStudyMode),
                            title = it.name
                        )
                    )
                },
                onExport = {
                    pendingExportBook = it
                    exportLauncher.launch("${it.name}.csv")
                },
                onDelete = { deleteTarget = it }
            )
        }
    }
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("删除词库") },
            text = { Text("确定删除自定义词库「${target.name}」吗？其中的单词和学习记录将一并移除。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        scope.launch {
                            repository.deleteWordbook(target.id)
                            if (selectedBookId == target.id) {
                                selectedBookId = null
                                showDetailOnCompact = false
                            }
                            onShowMessage("已删除词库")
                        }
                        deleteTarget = null
                    }
                ) {
                    Text("删除", color = LocalSuCiColors.current.mistake)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("取消") }
            }
        )
    }
}

@Composable
private fun WordbookListHeader(onOpenImport: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = "词库",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground
        )
        Button(
            onClick = onOpenImport,
            shape = RoundedCornerShape(12.dp),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
        ) {
            Icon(Icons.Outlined.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("导入词库", style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun CategoryFilterRow(
    selectedCategory: WordbookCategory?,
    onSelect: (WordbookCategory?) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        FilterChip(
            selected = selectedCategory == null,
            onClick = { onSelect(null) },
            label = { Text("全部") },
            colors = FilterChipDefaults.filterChipColors(
                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
            )
        )
        WordbookCategory.entries.forEach { cat ->
            FilterChip(
                selected = selectedCategory == cat,
                onClick = { onSelect(if (selectedCategory == cat) null else cat) },
                label = { Text(cat.label) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
            )
        }
    }
}

@Composable
private fun WordbookListBody(
    books: List<WordbookSummary>,
    activeStudyBookId: Long,
    highlightedBookId: Long?,
    onOpenBook: (WordbookSummary) -> Unit,
    onSetActive: (WordbookSummary) -> Unit,
    onPractice: (WordbookSummary) -> Unit,
    onExport: (WordbookSummary) -> Unit,
    onDelete: (WordbookSummary) -> Unit
) {
    if (books.isEmpty()) {
        EmptyStateView(
            icon = Icons.Outlined.AutoStories,
            title = "该分类下暂无词库",
            subtitle = "点击右上角「导入词库」添加你自己的 CSV / TXT / JSON / Excel / Anki 词表。"
        )
        return
    }
    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        items(books, key = { it.id }) { book ->
            val isHighlighted = book.id == highlightedBookId
            val isStudyActive = book.id == activeStudyBookId
            SuCiCard(
                modifier = Modifier.fillMaxWidth(),
                borderColor = if (isHighlighted) MaterialTheme.colorScheme.primary else LocalSuCiColors.current.cardBorder,
                onClick = { onOpenBook(book) },
                contentPadding = 16.dp
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SoftTag(
                        text = book.categoryEnum.label,
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    if (isStudyActive) {
                        SoftTag(
                            text = "当前在学",
                            containerColor = LocalSuCiColors.current.knownContainer,
                            contentColor = LocalSuCiColors.current.known
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = "${book.totalWords} 词",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = book.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                if (book.description.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = book.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2
                    )
                }
                Spacer(Modifier.height(12.dp))
                CalmProgressBar(progress = book.masteryFraction, height = 5.dp)
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "掌握 ${book.masteredWords} · 错题 ${book.mistakeWords}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.weight(1f))
                    if (!isStudyActive) {
                        TextButton(
                            onClick = { onSetActive(book) },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text("设为在学", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    IconButton(
                        onClick = { onPractice(book) },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            Icons.Outlined.PlayArrow,
                            contentDescription = "练习",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    IconButton(
                        onClick = { onExport(book) },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            Icons.Outlined.FileDownload,
                            contentDescription = "导出CSV",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    if (!book.isBuiltIn) {
                        IconButton(
                            onClick = { onDelete(book) },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                Icons.Outlined.DeleteOutline,
                                contentDescription = "删除",
                                tint = LocalSuCiColors.current.mistake,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WordbookDetailPane(
    book: WordbookSummary,
    repository: VocabRepository,
    ttsManager: WordTtsManager,
    isCurrentActive: Boolean,
    showBackButton: Boolean,
    onBack: () -> Unit,
    onSetActive: () -> Unit,
    onPractice: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val words by repository.observeWordsInWordbook(book.id).collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()

    var searchQuery by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(WordListFilter.ALL) }
    var expandedWordId by remember { mutableStateOf<Long?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }

    val displayedWords = remember(words, searchQuery, filter) {
        val q = searchQuery.trim().lowercase()
        words.filter { item ->
            val matchFilter = when (filter) {
                WordListFilter.ALL -> true
                WordListFilter.NEW -> item.masteryStatus == MasteryStatus.NEW
                WordListFilter.LEARNING -> item.masteryStatus == MasteryStatus.LEARNING || item.masteryStatus == MasteryStatus.REVIEW
                WordListFilter.MASTERED -> item.masteryStatus == MasteryStatus.MASTERED
                WordListFilter.MISTAKE -> item.isInMistakeBook
            }
            val matchQuery = q.isEmpty() ||
                item.word.word.lowercase().contains(q) ||
                item.word.meaning.lowercase().contains(q)
            matchFilter && matchQuery
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 18.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (showBackButton) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "返回")
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = book.name,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "${book.totalWords} 词 · 已掌握 ${book.masteredWords} 词",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = { showAddDialog = true }) {
                Icon(Icons.Outlined.Add, contentDescription = "手动添加单词")
            }
        }

        Spacer(Modifier.height(12.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = onPractice,
                enabled = book.totalWords > 0,
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("开始练习")
            }
            if (!isCurrentActive) {
                OutlinedButton(
                    onClick = onSetActive,
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("设为当前学习词库")
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            placeholder = { Text("搜索英文单词或中文释义…") },
            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
            shape = RoundedCornerShape(14.dp)
        )

        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            WordListFilter.entries.forEach { f ->
                FilterChip(
                    selected = filter == f,
                    onClick = { filter = f },
                    label = { Text(f.label) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        if (displayedWords.isEmpty()) {
            EmptyStateView(
                icon = Icons.Outlined.Search,
                title = "未找到匹配的单词",
                subtitle = "试试调整筛选条件或手动添加新单词。"
            )
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                items(displayedWords, key = { it.word.id }) { item ->
                    val expanded = expandedWordId == item.word.id
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { expandedWordId = if (expanded) null else item.word.id },
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, LocalSuCiColors.current.cardBorder)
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
                                        if (item.word.phonetic.isNotBlank()) {
                                            Text(
                                                text = item.word.phonetic,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    Spacer(Modifier.height(3.dp))
                                    Text(
                                        text = buildString {
                                            if (item.word.partOfSpeech.isNotBlank()) {
                                                append(item.word.partOfSpeech).append(" ")
                                            }
                                            append(item.word.meaning.ifBlank { "暂无释义" })
                                        },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                MasteryBadge(status = item.masteryStatus)
                                IconButton(
                                    onClick = { ttsManager.speak(item.word.word) { msg -> onShowMessage(msg) } },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(
                                        Icons.Outlined.VolumeUp,
                                        contentDescription = "发音",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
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
                                    Spacer(Modifier.height(8.dp))
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    TextButton(
                                        onClick = {
                                            scope.launch {
                                                val targetAdd = !item.isInMistakeBook
                                                repository.toggleMistakeMembership(item, targetAdd)
                                                onShowMessage(if (targetAdd) "已加入错题本" else "已移出错题本")
                                            }
                                        },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = if (item.isInMistakeBook) "移出错题本" else "加入错题本",
                                            color = if (item.isInMistakeBook) LocalSuCiColors.current.known else LocalSuCiColors.current.mistake
                                        )
                                    }
                                    if (!book.isBuiltIn) {
                                        TextButton(
                                            onClick = {
                                                scope.launch {
                                                    repository.deleteWord(item.word.id)
                                                    onShowMessage("已删除单词")
                                                }
                                            },
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                        ) {
                                            Text("删除词条", color = LocalSuCiColors.current.mistake)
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

    if (showAddDialog) {
        AddWordDialog(
            onDismiss = { showAddDialog = false },
            onSave = { w, ph, pos, meaning, en, zh ->
                scope.launch {
                    repository.addManualWord(book.id, w, ph, pos, meaning, en, zh)
                    onShowMessage("已添加「$w」")
                }
                showAddDialog = false
            }
        )
    }
}

@Composable
private fun AddWordDialog(
    onDismiss: () -> Unit,
    onSave: (word: String, phonetic: String, pos: String, meaning: String, exampleEn: String, exampleZh: String) -> Unit
) {
    var word by remember { mutableStateOf("") }
    var phonetic by remember { mutableStateOf("") }
    var pos by remember { mutableStateOf("") }
    var meaning by remember { mutableStateOf("") }
    var exampleEn by remember { mutableStateOf("") }
    var exampleZh by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("手动添加单词") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = word, onValueChange = { word = it }, label = { Text("单词 *") }, singleLine = true)
                OutlinedTextField(value = meaning, onValueChange = { meaning = it }, label = { Text("中文释义 *") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = pos,
                        onValueChange = { pos = it },
                        modifier = Modifier.weight(0.4f),
                        label = { Text("词性") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = phonetic,
                        onValueChange = { phonetic = it },
                        modifier = Modifier.weight(0.6f),
                        label = { Text("音标") },
                        singleLine = true
                    )
                }
                OutlinedTextField(value = exampleEn, onValueChange = { exampleEn = it }, label = { Text("英文例句（可选）") })
                OutlinedTextField(value = exampleZh, onValueChange = { exampleZh = it }, label = { Text("例句翻译（可选）") })
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(word, phonetic, pos, meaning, exampleEn, exampleZh) },
                enabled = word.isNotBlank() && meaning.isNotBlank()
            ) {
                Text("保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}
