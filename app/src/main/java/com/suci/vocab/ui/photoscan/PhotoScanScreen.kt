package com.suci.vocab.ui.photoscan

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.RotateRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.suci.vocab.audio.WordTtsManager
import com.suci.vocab.data.db.WordbookCategory
import com.suci.vocab.data.prefs.UserSettings
import com.suci.vocab.data.repository.PhotoScanCommitItem
import com.suci.vocab.data.repository.VocabRepository
import com.suci.vocab.domain.importer.ImportedWordCandidate
import com.suci.vocab.domain.photoscan.AI_VISION_PRESETS
import com.suci.vocab.domain.photoscan.AiVisionExtractor
import com.suci.vocab.domain.photoscan.ExtractedWordCandidate
import com.suci.vocab.domain.photoscan.OfflineRedInkExtractor
import com.suci.vocab.domain.photoscan.OnlineDictionaryEnricher
import com.suci.vocab.domain.photoscan.PhotoScanEngine
import com.suci.vocab.domain.photoscan.ScanSourceCategory
import com.suci.vocab.ui.components.ProfileSwitcherDialog
import com.suci.vocab.ui.components.ProfileSwitcherPill
import com.suci.vocab.ui.components.SoftTag
import com.suci.vocab.ui.components.SuCiCard
import com.suci.vocab.ui.theme.LocalSuCiColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PhotoScanScreen(
    repository: VocabRepository,
    ttsManager: WordTtsManager,
    settings: UserSettings,
    onBack: () -> Unit,
    onImportSuccess: (targetWordbookId: Long, summary: String) -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val semantic = LocalSuCiColors.current

    val activeProfile by repository.observeActiveProfile().collectAsState(initial = null)
    val wordbooks by repository.observeWordbookSummaries().collectAsState(initial = emptyList())

    var showProfileDialog by remember { mutableStateOf(false) }
    var engine by remember { mutableStateOf(PhotoScanEngine.AI_VISION) }
    var redInkOnly by remember { mutableStateOf(true) }

    // Inline AI config state
    var showAiConfig by remember { mutableStateOf(settings.aiApiKey.isBlank()) }
    var presetId by remember(settings.aiProviderPreset) { mutableStateOf(settings.aiProviderPreset) }
    var baseUrl by remember(settings.aiBaseUrl) { mutableStateOf(settings.aiBaseUrl) }
    var model by remember(settings.aiModel) { mutableStateOf(settings.aiModel) }
    var apiKey by remember(settings.aiApiKey) { mutableStateOf(settings.aiApiKey) }

    // Image state
    var selectedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var pendingCameraFile by remember { mutableStateOf<File?>(null) }
    var analyzing by remember { mutableStateOf(false) }
    var enrichingOnline by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    // Extraction results & category filtering
    var candidates by remember { mutableStateOf<List<ExtractedWordCandidate>>(emptyList()) }
    var activeFilterCategory by remember { mutableStateOf<ScanSourceCategory?>(null) }
    var editingIndex by remember { mutableIntStateOf(-1) }
    var editWord by remember { mutableStateOf("") }
    var editMeaning by remember { mutableStateOf("") }

    // Save target
    val defaultBookName = remember {
        "拍照提词 ${LocalDate.now().format(DateTimeFormatter.ofPattern("MM-dd"))}"
    }
    var smartMatchExisting by remember { mutableStateOf(true) }
    var targetBookName by remember { mutableStateOf(defaultBookName) }
    var mergeBookId by remember { mutableStateOf<Long?>(null) }
    var selectedCategory by remember { mutableStateOf(WordbookCategory.CUSTOM) }
    var addToMistakeBook by remember { mutableStateOf(true) }
    var committing by remember { mutableStateOf(false) }

    val loadImageFromUri: (Uri) -> Unit = { uri ->
        scope.launch {
            val bmp = withContext(Dispatchers.IO) { decodeOrientedBitmap(context, uri, maxSide = 1800) }
            if (bmp != null) {
                selectedBitmap = bmp
                candidates = emptyList()
                activeFilterCategory = null
                errorMsg = null
            } else {
                onShowMessage("未能读取所选图片，请重试")
            }
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) loadImageFromUri(uri)
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val file = pendingCameraFile
        if (success && file != null && file.exists()) {
            loadImageFromUri(Uri.fromFile(file))
        }
    }

    val startCamera: () -> Unit = {
        runCatching {
            val dir = File(context.cacheDir, "camera").apply { mkdirs() }
            val photoFile = File(dir, "scan_${System.currentTimeMillis()}.jpg")
            pendingCameraFile = photoFile
            val contentUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                photoFile
            )
            cameraLauncher.launch(contentUri)
        }.onFailure {
            onShowMessage("未能启动相机，请改用「从相册选择」")
        }
    }

    val runOnlineEnrich: (List<ExtractedWordCandidate>) -> Unit = { baseList ->
        if (baseList.any { it.meaning.isBlank() || it.phonetic.isBlank() }) {
            scope.launch {
                enrichingOnline = true
                val enriched = OnlineDictionaryEnricher.enrichMissingMeanings(baseList)
                candidates = enriched
                enrichingOnline = false
            }
        }
    }

    val runExtract: () -> Unit = {
        val bmp = selectedBitmap
        if (bmp != null && !analyzing) {
            scope.launch {
                analyzing = true
                errorMsg = null
                activeFilterCategory = null
                try {
                    val dict = repository.getAllWordsForLocalDictionary()
                    val nameMap = wordbooks.associate { it.id to it.name }
                    val list = when (engine) {
                        PhotoScanEngine.AI_VISION -> {
                            AiVisionExtractor.extractWords(
                                bitmap = bmp,
                                baseUrl = baseUrl,
                                model = model,
                                apiKey = apiKey,
                                localDictionary = dict,
                                wordbookNameMap = nameMap
                            )
                        }
                        PhotoScanEngine.OFFLINE_RED_INK -> {
                            OfflineRedInkExtractor.extractWords(
                                bitmap = bmp,
                                redInkOnly = redInkOnly,
                                localDictionary = dict,
                                wordbookNameMap = nameMap
                            )
                        }
                    }
                    candidates = list
                    if (list.isEmpty()) {
                        errorMsg = if (engine == PhotoScanEngine.OFFLINE_RED_INK && redInkOnly) {
                            "未检测到明显红笔标记单词。可尝试关闭「仅提取红笔词」或切换到「AI 精准识图」。"
                        } else {
                            "未能识别到重点单词，请确认照片清晰且方向正确。"
                        }
                    } else {
                        // Automatically fill missing meanings/phonetics from free public dictionary
                        analyzing = false
                        enrichingOnline = true
                        candidates = OnlineDictionaryEnricher.enrichMissingMeanings(list)
                        enrichingOnline = false
                    }
                } catch (e: Exception) {
                    errorMsg = e.message ?: "识别失败，请重试"
                } finally {
                    analyzing = false
                    enrichingOnline = false
                }
            }
        }
    }

    val categoryCounts = remember(candidates) {
        candidates.groupingBy { it.sourceCategory }.eachCount()
    }
    val orderedPresentCategories = remember(categoryCounts) {
        ScanSourceCategory.entries.filter { (categoryCounts[it] ?: 0) > 0 }
    }
    val selectedCandidates = remember(candidates) { candidates.filter { it.selected } }
    val selectedCount = selectedCandidates.size
    val unmatchedSelectedCount = remember(selectedCandidates) {
        selectedCandidates.count { it.matchedWordId == null }
    }

    val selectOnlyCategory: (ScanSourceCategory) -> Unit = { cat ->
        candidates = candidates.map { it.copy(selected = it.sourceCategory == cat) }
        activeFilterCategory = cat
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "返回")
                    }
                    Text(
                        text = "拍照提词",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                ProfileSwitcherPill(
                    profileName = activeProfile?.name ?: "默认用户",
                    onClick = { showProfileDialog = true }
                )
            }

            // Engine Selector Card
            SuCiCard(modifier = Modifier.fillMaxWidth(), contentPadding = 16.dp) {
                Text("识别引擎", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PhotoScanEngine.entries.forEach { mode ->
                        FilterChip(
                            selected = engine == mode,
                            onClick = { engine = mode },
                            label = { Text(mode.label) },
                            leadingIcon = if (mode == PhotoScanEngine.AI_VISION) {
                                { Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp)) }
                            } else null,
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                if (engine == PhotoScanEngine.AI_VISION) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = if (apiKey.isBlank()) "未配置 API Key，手写/圈词推荐配置智谱免费版"
                            else "当前模型：$model",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { showAiConfig = !showAiConfig }) {
                            Text(if (showAiConfig) "收起配置" else "配置 Key")
                        }
                    }
                    if (showAiConfig) {
                        Spacer(Modifier.height(6.dp))
                        HorizontalDivider(color = semantic.cardBorder)
                        Spacer(Modifier.height(10.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            AI_VISION_PRESETS.forEach { p ->
                                FilterChip(
                                    selected = presetId == p.id,
                                    onClick = {
                                        presetId = p.id
                                        if (p.baseUrl.isNotEmpty()) baseUrl = p.baseUrl
                                        if (p.defaultModel.isNotEmpty()) model = p.defaultModel
                                    },
                                    label = { Text(p.label) }
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = baseUrl,
                            onValueChange = { baseUrl = it },
                            label = { Text("API Base URL") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(6.dp))
                        OutlinedTextField(
                            value = model,
                            onValueChange = { model = it },
                            label = { Text("视觉模型名称") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(6.dp))
                        OutlinedTextField(
                            value = apiKey,
                            onValueChange = { apiKey = it },
                            label = { Text("API Key（仅存本机）") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            Button(
                                onClick = {
                                    scope.launch {
                                        repository.saveAiVisionConfig(presetId, baseUrl, model, apiKey)
                                        showAiConfig = false
                                        onShowMessage("AI 识图配置已保存")
                                    }
                                }
                            ) {
                                Text("保存配置")
                            }
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                            Text("仅提取红笔标记（手写 / 画圈 / 下划线）", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = "本地离线识别并自动分类，命中后自动匹配现有词卡与补全释义。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = redInkOnly, onCheckedChange = { redInkOnly = it })
                    }
                }
            }

            // Image Picker & Preview Card
            SuCiCard(modifier = Modifier.fillMaxWidth(), contentPadding = 16.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = startCamera,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Outlined.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("拍照")
                    }
                    OutlinedButton(
                        onClick = { galleryLauncher.launch("image/*") },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("从相册选择")
                    }
                }

                selectedBitmap?.let { bmp ->
                    Spacer(Modifier.height(12.dp))
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "待识别试卷预览",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 260.dp)
                            .clip(RoundedCornerShape(12.dp))
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = { selectedBitmap = rotateBitmap(bmp, 90f) },
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Outlined.RotateRight, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("旋转 90°")
                        }
                        Button(
                            onClick = runExtract,
                            enabled = !analyzing && !enrichingOnline,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            if (analyzing || enrichingOnline) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(if (analyzing) "识别中…" else "正在自动补全释义…")
                            } else {
                                Text("开始提取错词")
                            }
                        }
                    }
                }

                errorMsg?.let { msg ->
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = semantic.mistake
                    )
                }
            }

            // Results Review, Category Separation & Smart Import Card
            if (candidates.isNotEmpty()) {
                SuCiCard(modifier = Modifier.fillMaxWidth(), contentPadding = 16.dp) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "提取结果（已选 $selectedCount / ${candidates.size}）",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        TextButton(
                            enabled = !enrichingOnline,
                            onClick = { runOnlineEnrich(candidates) },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(if (enrichingOnline) "补全中…" else "自动补全释义")
                        }
                    }

                    // Category filter tabs (separated counts)
                    Spacer(Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        FilterChip(
                            selected = activeFilterCategory == null,
                            onClick = { activeFilterCategory = null },
                            label = { Text("全部 (${candidates.size})") }
                        )
                        orderedPresentCategories.forEach { cat ->
                            val cnt = categoryCounts[cat] ?: 0
                            FilterChip(
                                selected = activeFilterCategory == cat,
                                onClick = { activeFilterCategory = cat },
                                label = { Text("${cat.label} ($cnt)") },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = categoryBgColor(cat),
                                    selectedLabelColor = categoryFgColor(cat)
                                )
                            )
                        }
                    }

                    // One-tap single-category selection buttons
                    Spacer(Modifier.height(4.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalArrangement = Arrangement.spacedBy(0.dp)
                    ) {
                        TextButton(
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                            onClick = { candidates = candidates.map { it.copy(selected = true) } }
                        ) { Text("全选", style = MaterialTheme.typography.labelMedium) }
                        orderedPresentCategories.forEach { cat ->
                            TextButton(
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                onClick = { selectOnlyCategory(cat) }
                            ) {
                                Text("仅选${cat.label}", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                        TextButton(
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                            onClick = { candidates = candidates.map { it.copy(selected = false) } }
                        ) { Text("清空", style = MaterialTheme.typography.labelMedium) }
                    }

                    Spacer(Modifier.height(6.dp))

                    val visibleCategories = activeFilterCategory?.let { listOf(it) } ?: orderedPresentCategories
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        visibleCategories.forEach { cat ->
                            val groupEntries = candidates.mapIndexedNotNull { idx, item ->
                                if (item.sourceCategory == cat) idx to item else null
                            }
                            if (groupEntries.isEmpty()) return@forEach

                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        SoftTag(
                                            text = "${cat.label} · ${groupEntries.size}",
                                            containerColor = categoryBgColor(cat),
                                            contentColor = categoryFgColor(cat)
                                        )
                                    }
                                    TextButton(
                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                        onClick = { selectOnlyCategory(cat) }
                                    ) {
                                        Text("只导入此类", style = MaterialTheme.typography.labelSmall)
                                    }
                                }

                                groupEntries.forEach { (idx, item) ->
                                    CandidateWordRow(
                                        item = item,
                                        onToggle = { checked ->
                                            candidates = candidates.toMutableList().also {
                                                it[idx] = item.copy(selected = checked)
                                            }
                                        },
                                        onSpeak = { ttsManager.speak(item.word) { onShowMessage(it) } },
                                        onEdit = {
                                            editingIndex = idx
                                            editWord = item.word
                                            editMeaning = item.meaning
                                        }
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(14.dp))
                    HorizontalDivider(color = semantic.cardBorder)
                    Spacer(Modifier.height(12.dp))

                    // Smart match existing cards switch (default ON)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                            Text("智能匹配已有词卡（推荐）", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(
                                text = "本地词库已有的词直接关联原词卡不重复创建；仅未收录的新词存入下方词库。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = smartMatchExisting, onCheckedChange = { smartMatchExisting = it })
                    }

                    if (!smartMatchExisting || unmatchedSelectedCount > 0) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = if (smartMatchExisting) "未收录新词（$unmatchedSelectedCount 词）保存到：" else "全部选中词保存到：",
                            style = MaterialTheme.typography.labelLarge
                        )
                        Spacer(Modifier.height(6.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            FilterChip(
                                selected = mergeBookId == null,
                                onClick = { mergeBookId = null },
                                label = { Text("新建词库") }
                            )
                            wordbooks.forEach { wb ->
                                FilterChip(
                                    selected = mergeBookId == wb.id,
                                    onClick = { mergeBookId = wb.id },
                                    label = { Text(wb.name) }
                                )
                            }
                        }

                        if (mergeBookId == null) {
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(
                                value = targetBookName,
                                onValueChange = { targetBookName = it },
                                label = { Text("新词库名称") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(6.dp))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                WordbookCategory.entries.forEach { cat ->
                                    FilterChip(
                                        selected = selectedCategory == cat,
                                        onClick = { selectedCategory = cat },
                                        label = { Text(cat.label) }
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "同时加入「${activeProfile?.name ?: "默认用户"}」的错题本",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                text = "仅记录到当前学生档案，方便立即重练巩固",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = addToMistakeBook, onCheckedChange = { addToMistakeBook = it })
                    }

                    Spacer(Modifier.height(14.dp))
                    Button(
                        enabled = selectedCount > 0 && !committing,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp),
                        shape = RoundedCornerShape(14.dp),
                        onClick = {
                            val commitItems = selectedCandidates.map {
                                PhotoScanCommitItem(
                                    candidate = ImportedWordCandidate(
                                        word = it.word,
                                        phonetic = it.phonetic,
                                        partOfSpeech = it.partOfSpeech,
                                        meaning = it.meaning,
                                        exampleEn = it.exampleEn,
                                        exampleZh = it.exampleZh
                                    ),
                                    matchedWordId = it.matchedWordId
                                )
                            }
                            scope.launch {
                                committing = true
                                val summary = repository.commitPhotoScanWords(
                                    items = commitItems,
                                    newWordbookName = targetBookName,
                                    category = selectedCategory,
                                    mergeIntoWordbookId = mergeBookId,
                                    smartMatchExistingCards = smartMatchExisting,
                                    addToMistakeBook = addToMistakeBook
                                )
                                committing = false
                                val student = activeProfile?.name ?: "默认用户"
                                val tip = buildString {
                                    append("已导入 ${commitItems.size} 词")
                                    if (summary.matchedExistingCount > 0) append("（关联已有 ${summary.matchedExistingCount} 张词卡")
                                    if (summary.addedCount > 0) {
                                        append(if (summary.matchedExistingCount > 0) "、新增 ${summary.addedCount} 词）" else "（新增 ${summary.addedCount} 词）")
                                    } else if (summary.matchedExistingCount > 0) {
                                        append("）")
                                    }
                                    if (addToMistakeBook) append("，已加入「$student」错题本")
                                }
                                onImportSuccess(summary.targetWordbookId ?: -1L, tip)
                            }
                        }
                    ) {
                        Icon(Icons.Outlined.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (committing) "正在入库…" else "确认导入（$selectedCount 词）")
                    }
                }
            }

            Spacer(Modifier.height(24.dp))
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

    if (editingIndex in candidates.indices) {
        AlertDialog(
            onDismissRequest = { editingIndex = -1 },
            title = { Text("编辑识别词条") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = editWord,
                        onValueChange = { editWord = it },
                        label = { Text("单词") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = editMeaning,
                        onValueChange = { editMeaning = it },
                        label = { Text("中文释义") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = editWord.trim().isNotEmpty(),
                    onClick = {
                        candidates = candidates.toMutableList().also {
                            it[editingIndex] = it[editingIndex].copy(
                                word = editWord.trim(),
                                meaning = editMeaning.trim()
                            )
                        }
                        editingIndex = -1
                    }
                ) {
                    Text("保存")
                }
            },
            dismissButton = {
                TextButton(onClick = { editingIndex = -1 }) { Text("取消") }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CandidateWordRow(
    item: ExtractedWordCandidate,
    onToggle: (Boolean) -> Unit,
    onSpeak: () -> Unit,
    onEdit: () -> Unit
) {
    val semantic = LocalSuCiColors.current
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { onToggle(!item.selected) },
        shape = RoundedCornerShape(12.dp),
        color = if (item.selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        border = BorderStroke(1.dp, semantic.cardBorder)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(checked = item.selected, onCheckedChange = onToggle)
            Column(modifier = Modifier.weight(1f)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = item.word,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (item.matchedWordId != null) {
                        SoftTag(
                            text = if (item.matchedWordbookName.isNotBlank()) "已匹配：${item.matchedWordbookName}" else "已匹配词卡",
                            containerColor = semantic.knownContainer,
                            contentColor = semantic.known
                        )
                    } else if (item.autoFilled) {
                        SoftTag(
                            text = "已自动补全",
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
                val desc = buildString {
                    if (item.partOfSpeech.isNotBlank()) append(item.partOfSpeech).append(" ")
                    append(item.meaning.ifBlank { "暂未查到释义（可点「自动补全释义」或手动编辑）" })
                }
                Text(
                    text = desc,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(modifier = Modifier.size(34.dp), onClick = onSpeak) {
                Icon(
                    Icons.AutoMirrored.Outlined.VolumeUp,
                    contentDescription = "发音",
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
            }
            IconButton(modifier = Modifier.size(34.dp), onClick = onEdit) {
                Icon(
                    Icons.Outlined.Edit,
                    contentDescription = "编辑",
                    modifier = Modifier.size(17.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun categoryBgColor(cat: ScanSourceCategory): Color {
    val s = LocalSuCiColors.current
    return when (cat) {
        ScanSourceCategory.HANDWRITTEN -> s.mistakeContainer
        ScanSourceCategory.CIRCLED -> s.fuzzyContainer
        ScanSourceCategory.UNDERLINED -> MaterialTheme.colorScheme.primaryContainer
        ScanSourceCategory.OTHER -> MaterialTheme.colorScheme.surfaceVariant
    }
}

@Composable
private fun categoryFgColor(cat: ScanSourceCategory): Color {
    val s = LocalSuCiColors.current
    return when (cat) {
        ScanSourceCategory.HANDWRITTEN -> s.mistake
        ScanSourceCategory.CIRCLED -> s.fuzzy
        ScanSourceCategory.UNDERLINED -> MaterialTheme.colorScheme.onPrimaryContainer
        ScanSourceCategory.OTHER -> MaterialTheme.colorScheme.onSurfaceVariant
    }
}

private fun decodeOrientedBitmap(context: Context, uri: Uri, maxSide: Int): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, bounds)
    }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

    var sampleSize = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sampleSize > maxSide * 2) {
        sampleSize *= 2
    }

    val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
    val raw = context.contentResolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, opts)
    } ?: return null

    val rotation = runCatching {
        context.contentResolver.openInputStream(uri)?.use { stream ->
            when (ExifInterface(stream).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        } ?: 0f
    }.getOrDefault(0f)

    return if (rotation != 0f) rotateBitmap(raw, rotation) else raw
}

private fun rotateBitmap(src: Bitmap, degrees: Float): Bitmap {
    val matrix = Matrix().apply { postRotate(degrees) }
    return Bitmap.createBitmap(src, 0, 0, src.width, src.height, matrix, true)
}
