package com.suci.vocab.ui.importer

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.TextSnippet
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.suci.vocab.data.db.WordbookCategory
import com.suci.vocab.data.repository.VocabRepository
import com.suci.vocab.domain.importer.ColumnMapping
import com.suci.vocab.domain.importer.DuplicateStrategy
import com.suci.vocab.domain.importer.ImportedWordCandidate
import com.suci.vocab.domain.importer.ParsedImportResult
import com.suci.vocab.domain.importer.TabularPreview
import com.suci.vocab.domain.importer.UniversalWordbookImporter
import com.suci.vocab.ui.adaptive.LocalWindowLayoutClass
import com.suci.vocab.ui.adaptive.WindowLayoutClass
import com.suci.vocab.ui.components.SoftTag
import com.suci.vocab.ui.components.SuCiCard
import com.suci.vocab.ui.theme.LocalSuCiColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class ImportInputTab(val label: String) {
    FILE("选择文件"),
    PASTE("粘贴文本")
}

private val SAMPLE_PASTE_TEXT = """
1. abandon /əˈbændən/ v. 放弃；抛弃
2. acquire /əˈkwaɪər/ v. 获得；习得
3. resilient - 有韧性的；能迅速恢复的
4. serene：宁静的；平静的
5. sustainable	/səˈsteɪnəbəl/	adj. 可持续的
""".trimIndent()

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ImportScreen(
    repository: VocabRepository,
    onBack: () -> Unit,
    onImportSuccess: (targetWordbookId: Long, summaryMessage: String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val layoutClass = LocalWindowLayoutClass.current
    val wordbooks by repository.observeWordbookSummaries().collectAsState(initial = emptyList())

    var inputTab by remember { mutableStateOf(ImportInputTab.FILE) }
    var pasteText by remember { mutableStateOf("") }
    var isParsing by remember { mutableStateOf(false) }
    var isCommitting by remember { mutableStateOf(false) }
    var selectedFileName by remember { mutableStateOf<String?>(null) }

    var parsedResult by remember { mutableStateOf<ParsedImportResult?>(null) }
    var columnMapping by remember { mutableStateOf(ColumnMapping()) }
    var previewCandidates by remember { mutableStateOf<List<ImportedWordCandidate>>(emptyList()) }

    var newBookName by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(WordbookCategory.CUSTOM) }
    var mergeIntoBookId by remember { mutableStateOf<Long?>(null) }
    var duplicateStrategy by remember { mutableStateOf(DuplicateStrategy.SKIP) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    fun applyParsed(result: ParsedImportResult, fallbackName: String?) {
        parsedResult = result
        val suggested = result.suggestedBookName ?: fallbackName ?: "导入词库"
        newBookName = suggested
        val tab = result.tabularPreview
        if (tab != null) {
            columnMapping = tab.suggestedMapping
            previewCandidates = UniversalWordbookImporter.remapTabular(tab, tab.suggestedMapping)
        } else {
            previewCandidates = result.candidates
        }
        errorMsg = null
    }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            isParsing = true
            errorMsg = null
            try {
                val fileName = queryFileName(context, uri) ?: "imported_vocab.txt"
                selectedFileName = fileName
                val bytes = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: throw IllegalStateException("无法读取所选文件")
                }
                val result = repository.parseImportBytes(fileName, bytes)
                applyParsed(result, fileName.substringBeforeLast('.'))
            } catch (e: Exception) {
                errorMsg = "读取文件失败：${e.message}"
            } finally {
                isParsing = false
            }
        }
    }

    val horizontalPadding by animateDpAsState(
        targetValue = if (layoutClass == WindowLayoutClass.EXPANDED) 36.dp else 20.dp,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "import_padding"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = horizontalPadding, vertical = 16.dp)
    ) {
        // Top header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "返回")
            }
            Text(
                text = "导入自定义词库",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )
        }

        Spacer(Modifier.height(10.dp))

        // Supported format badges
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf(
                "CSV", "TSV", "TXT", "JSON", "四六级 NDJSON",
                "Excel (.xlsx)", "Anki (.apkg)", "Markdown (.md)", "有道 (.xml)", "GBK/UTF-8 自动识别"
            ).forEach { badge ->
                SoftTag(text = badge)
            }
        }

        Spacer(Modifier.height(18.dp))

        AnimatedContent(
            targetState = layoutClass == WindowLayoutClass.EXPANDED,
            transitionSpec = {
                fadeIn(tween(260))
                    .togetherWith(fadeOut(tween(180)))
                    .using(SizeTransform(clip = false))
            },
            label = "import_reflow"
        ) { isExpanded ->
        if (isExpanded) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(24.dp),
                verticalAlignment = Alignment.Top
            ) {
                Column(
                    modifier = Modifier.weight(0.95f),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    SourcePickerCard(
                        inputTab = inputTab,
                        onSelectTab = { inputTab = it },
                        selectedFileName = selectedFileName,
                        pasteText = pasteText,
                        onPasteChange = { pasteText = it },
                        isParsing = isParsing,
                        errorMsg = errorMsg,
                        onPickFile = { filePicker.launch(arrayOf("*/*")) },
                        onParsePaste = {
                            scope.launch {
                                isParsing = true
                                val res = repository.parsePastedImport(pasteText)
                                applyParsed(res, "粘贴导入词库")
                                isParsing = false
                            }
                        }
                    )
                    if (parsedResult != null) {
                        ImportTargetCard(
                            newBookName = newBookName,
                            onNewBookNameChange = { newBookName = it },
                            category = category,
                            onCategoryChange = { category = it },
                            existingBooks = wordbooks.map { it.id to it.name },
                            mergeIntoBookId = mergeIntoBookId,
                            onMergeTargetChange = { mergeIntoBookId = it },
                            duplicateStrategy = duplicateStrategy,
                            onDuplicateStrategyChange = { duplicateStrategy = it },
                            validCount = previewCandidates.count { it.word.isNotBlank() },
                            isCommitting = isCommitting,
                            onCommit = {
                                scope.launch {
                                    isCommitting = true
                                    val summary = repository.commitImport(
                                        candidates = previewCandidates,
                                        newWordbookName = newBookName,
                                        category = category,
                                        mergeIntoWordbookId = mergeIntoBookId,
                                        duplicateStrategy = duplicateStrategy
                                    )
                                    isCommitting = false
                                    onImportSuccess(
                                        summary.targetWordbookId,
                                        "导入完成：新增 ${summary.addedCount} 词，更新 ${summary.updatedCount} 词，跳过 ${summary.skippedCount} 词"
                                    )
                                }
                            }
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1.05f),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    val result = parsedResult
                    if (result != null) {
                        ImportPreviewCard(
                            result = result,
                            mapping = columnMapping,
                            candidates = previewCandidates,
                            onMappingChange = { newMap ->
                                columnMapping = newMap
                                result.tabularPreview?.let { tab ->
                                    previewCandidates = UniversalWordbookImporter.remapTabular(tab, newMap)
                                }
                            }
                        )
                    } else {
                        ImportFormatGuideCard()
                    }
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                SourcePickerCard(
                    inputTab = inputTab,
                    onSelectTab = { inputTab = it },
                    selectedFileName = selectedFileName,
                    pasteText = pasteText,
                    onPasteChange = { pasteText = it },
                    isParsing = isParsing,
                    errorMsg = errorMsg,
                    onPickFile = { filePicker.launch(arrayOf("*/*")) },
                    onParsePaste = {
                        scope.launch {
                            isParsing = true
                            val res = repository.parsePastedImport(pasteText)
                            applyParsed(res, "粘贴导入词库")
                            isParsing = false
                        }
                    }
                )

                val result = parsedResult
                if (result != null) {
                    ImportPreviewCard(
                        result = result,
                        mapping = columnMapping,
                        candidates = previewCandidates,
                        onMappingChange = { newMap ->
                            columnMapping = newMap
                            result.tabularPreview?.let { tab ->
                                previewCandidates = UniversalWordbookImporter.remapTabular(tab, newMap)
                            }
                        }
                    )
                    ImportTargetCard(
                        newBookName = newBookName,
                        onNewBookNameChange = { newBookName = it },
                        category = category,
                        onCategoryChange = { category = it },
                        existingBooks = wordbooks.map { it.id to it.name },
                        mergeIntoBookId = mergeIntoBookId,
                        onMergeTargetChange = { mergeIntoBookId = it },
                        duplicateStrategy = duplicateStrategy,
                        onDuplicateStrategyChange = { duplicateStrategy = it },
                        validCount = previewCandidates.count { it.word.isNotBlank() },
                        isCommitting = isCommitting,
                        onCommit = {
                            scope.launch {
                                isCommitting = true
                                val summary = repository.commitImport(
                                    candidates = previewCandidates,
                                    newWordbookName = newBookName,
                                    category = category,
                                    mergeIntoWordbookId = mergeIntoBookId,
                                    duplicateStrategy = duplicateStrategy
                                )
                                isCommitting = false
                                onImportSuccess(
                                    summary.targetWordbookId,
                                    "导入完成：新增 ${summary.addedCount} 词，更新 ${summary.updatedCount} 词，跳过 ${summary.skippedCount} 词"
                                )
                            }
                        }
                    )
                } else {
                    ImportFormatGuideCard()
                }
            }
        }
        }

        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun SourcePickerCard(
    inputTab: ImportInputTab,
    onSelectTab: (ImportInputTab) -> Unit,
    selectedFileName: String?,
    pasteText: String,
    onPasteChange: (String) -> Unit,
    isParsing: Boolean,
    errorMsg: String?,
    onPickFile: () -> Unit,
    onParsePaste: () -> Unit
) {
    SuCiCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ImportInputTab.entries.forEach { tab ->
                val selected = inputTab == tab
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onSelectTab(tab) },
                    shape = RoundedCornerShape(10.dp),
                    color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                ) {
                    Row(
                        modifier = Modifier.padding(vertical = 10.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (tab == ImportInputTab.FILE) Icons.Outlined.Description else Icons.Outlined.TextSnippet,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = tab.label,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(18.dp))

        if (inputTab == ImportInputTab.FILE) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(onClick = onPickFile),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.padding(vertical = 28.dp, horizontal = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        Icons.Outlined.FileUpload,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(32.dp)
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = selectedFileName ?: "点击选择本地词库文件",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "自动识别编码 (UTF-8 / GBK) 与文件结构",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "粘贴单词列表（支持多格式混合）",
                    style = MaterialTheme.typography.labelLarge
                )
                TextButton(onClick = { onPasteChange(SAMPLE_PASTE_TEXT) }) {
                    Text("填入示例")
                }
            }
            OutlinedTextField(
                value = pasteText,
                onValueChange = onPasteChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(150.dp),
                placeholder = { Text("例如：\nabandon /əˈbændən/ v. 放弃\nresilient - 有韧性的") },
                shape = RoundedCornerShape(12.dp)
            )
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = onParsePaste,
                enabled = pasteText.isNotBlank() && !isParsing,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("解析并预览")
            }
        }

        if (isParsing) {
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                Text("正在解析词库…", style = MaterialTheme.typography.bodySmall)
            }
        }
        errorMsg?.let { msg ->
            Spacer(Modifier.height(10.dp))
            Text(text = msg, style = MaterialTheme.typography.bodySmall, color = LocalSuCiColors.current.mistake)
        }
    }
}

@Composable
private fun ImportPreviewCard(
    result: ParsedImportResult,
    mapping: ColumnMapping,
    candidates: List<ImportedWordCandidate>,
    onMappingChange: (ColumnMapping) -> Unit
) {
    val semantic = LocalSuCiColors.current
    SuCiCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "解析预览",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            SoftTag(
                text = "${result.format.label} · ${result.detectedCharset}",
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = "共识别出 ${candidates.size} 条单词",
            style = MaterialTheme.typography.bodyMedium,
            color = semantic.known,
            fontWeight = FontWeight.Medium
        )

        result.warnings.forEach { warning ->
            Spacer(Modifier.height(6.dp))
            Text(
                text = "提示：$warning",
                style = MaterialTheme.typography.bodySmall,
                color = semantic.fuzzy
            )
        }

        // Interactive column mapper for tabular formats (CSV, TSV, XLSX, Markdown, Anki)
        val preview = result.tabularPreview
        if (preview != null && preview.headers.size >= 2) {
            Spacer(Modifier.height(14.dp))
            HorizontalDivider(color = semantic.cardBorder)
            Spacer(Modifier.height(12.dp))
            ColumnMappingSection(
                preview = preview,
                mapping = mapping,
                onChange = onMappingChange
            )
        }

        Spacer(Modifier.height(14.dp))
        HorizontalDivider(color = semantic.cardBorder)
        Spacer(Modifier.height(10.dp))

        Text(
            text = "前 ${candidates.take(8).size} 条预览",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(8.dp))
        candidates.take(8).forEach { item ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(0.42f)) {
                    Text(
                        text = item.word,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (item.phonetic.isNotBlank()) {
                        Text(
                            text = item.phonetic,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Column(modifier = Modifier.weight(0.58f)) {
                    Text(
                        text = buildString {
                            if (item.partOfSpeech.isNotBlank()) append(item.partOfSpeech).append(" ")
                            append(item.meaning.ifBlank { "（无释义）" })
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
            HorizontalDivider(color = semantic.cardBorder.copy(alpha = 0.6f))
        }
    }
}

@Composable
private fun ColumnMappingSection(
    preview: TabularPreview,
    mapping: ColumnMapping,
    onChange: (ColumnMapping) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "字段列映射",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("首行为表头", style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.width(6.dp))
                Switch(
                    checked = mapping.hasHeaderRow,
                    onCheckedChange = { onChange(mapping.copy(hasHeaderRow = it)) }
                )
            }
        }

        ColumnSelectRow(
            label = "单词列",
            headers = preview.headers,
            selectedIndex = mapping.wordCol,
            allowNone = false,
            onSelect = { idx -> if (idx != null) onChange(mapping.copy(wordCol = idx)) }
        )
        ColumnSelectRow(
            label = "释义列",
            headers = preview.headers,
            selectedIndex = mapping.meaningCol,
            allowNone = false,
            onSelect = { idx -> if (idx != null) onChange(mapping.copy(meaningCol = idx)) }
        )
        ColumnSelectRow(
            label = "音标列",
            headers = preview.headers,
            selectedIndex = mapping.phoneticCol,
            allowNone = true,
            onSelect = { idx -> onChange(mapping.copy(phoneticCol = idx)) }
        )
        ColumnSelectRow(
            label = "例句列",
            headers = preview.headers,
            selectedIndex = mapping.exampleEnCol,
            allowNone = true,
            onSelect = { idx -> onChange(mapping.copy(exampleEnCol = idx)) }
        )
    }
}

@Composable
private fun ColumnSelectRow(
    label: String,
    headers: List<String>,
    selectedIndex: Int?,
    allowNone: Boolean,
    onSelect: (Int?) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedLabel = selectedIndex?.let { headers.getOrNull(it) } ?: "不使用"

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Box {
            OutlinedButton(
                onClick = { expanded = true },
                shape = RoundedCornerShape(10.dp)
            ) {
                Text(selectedLabel, style = MaterialTheme.typography.labelMedium)
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                if (allowNone) {
                    DropdownMenuItem(
                        text = { Text("不使用") },
                        onClick = {
                            expanded = false
                            onSelect(null)
                        }
                    )
                }
                headers.forEachIndexed { idx, h ->
                    DropdownMenuItem(
                        text = { Text("列 ${idx + 1}：$h") },
                        onClick = {
                            expanded = false
                            onSelect(idx)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun ImportTargetCard(
    newBookName: String,
    onNewBookNameChange: (String) -> Unit,
    category: WordbookCategory,
    onCategoryChange: (WordbookCategory) -> Unit,
    existingBooks: List<Pair<Long, String>>,
    mergeIntoBookId: Long?,
    onMergeTargetChange: (Long?) -> Unit,
    duplicateStrategy: DuplicateStrategy,
    onDuplicateStrategyChange: (DuplicateStrategy) -> Unit,
    validCount: Int,
    isCommitting: Boolean,
    onCommit: () -> Unit
) {
    var mergeMenuExpanded by remember { mutableStateOf(false) }

    SuCiCard(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = "导入设置",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.height(12.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = mergeIntoBookId == null,
                onClick = { onMergeTargetChange(null) },
                label = { Text("新建词库") },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
            )
            Box {
                FilterChip(
                    selected = mergeIntoBookId != null,
                    onClick = { mergeMenuExpanded = true },
                    label = {
                        val name = existingBooks.firstOrNull { it.first == mergeIntoBookId }?.second
                        Text(if (name != null) "合并至：$name" else "合并到现有词库")
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                )
                DropdownMenu(
                    expanded = mergeMenuExpanded,
                    onDismissRequest = { mergeMenuExpanded = false }
                ) {
                    existingBooks.forEach { (id, name) ->
                        DropdownMenuItem(
                            text = { Text(name) },
                            onClick = {
                                mergeMenuExpanded = false
                                onMergeTargetChange(id)
                            }
                        )
                    }
                }
            }
        }

        if (mergeIntoBookId == null) {
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = newBookName,
                onValueChange = onNewBookNameChange,
                modifier = Modifier.fillMaxWidth(),
                label = { Text("词库名称") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp)
            )
            Spacer(Modifier.height(10.dp))
            Text("词库分类", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                WordbookCategory.entries.forEach { cat ->
                    FilterChip(
                        selected = category == cat,
                        onClick = { onCategoryChange(cat) },
                        label = { Text(cat.label) }
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        Text("重复词条处理", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DuplicateStrategy.entries.forEach { strategy ->
                FilterChip(
                    selected = duplicateStrategy == strategy,
                    onClick = { onDuplicateStrategyChange(strategy) },
                    label = { Text(strategy.label) }
                )
            }
        }

        Spacer(Modifier.height(18.dp))
        Button(
            onClick = onCommit,
            enabled = validCount > 0 && !isCommitting,
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp),
            shape = RoundedCornerShape(14.dp)
        ) {
            if (isCommitting) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary
                )
                Spacer(Modifier.width(8.dp))
            }
            Text("确认导入 $validCount 个单词", style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun ImportFormatGuideCard() {
    SuCiCard(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = "支持的词库格式",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.height(12.dp))
        val items = listOf(
            "CSV / TSV / Excel (.xlsx)" to "支持表头自动识别与手动调整列映射，兼容含逗号引号、空单元格及 Windows GBK 中文编码。",
            "TXT 纯文本" to "自动识别序号、Tab、竖线、冒号、破折号、行内音标（word /ipa/ 释义）与纯英文词表。",
            "JSON / 四六级 NDJSON" to "支持数组对象、包装对象、键值对词典，以及 Kajweb/有道四六级高考开源词库逐行 JSON 格式。",
            "Anki 牌组 (.apkg)" to "直接读取牌组数据库笔记并清理 HTML / 音频标签，导入后可自由指定单词与释义列。",
            "有道生词本 (.xml) / Markdown (.md)" to "直接导入有道词典导出的生词本 XML 与 Markdown 表格词单。"
        )
        items.forEach { (title, desc) ->
            Text(text = title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(2.dp))
            Text(text = desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(10.dp))
        }
    }
}

private fun queryFileName(context: android.content.Context, uri: Uri): String? {
    return runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/')
}
