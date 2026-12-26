package com.suci.vocab.ui.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PlayCircleOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.suci.vocab.AppMetadata
import com.suci.vocab.audio.WordTtsManager
import com.suci.vocab.data.prefs.ThemeMode
import com.suci.vocab.data.prefs.TtsAccent
import com.suci.vocab.data.prefs.UserSettings
import com.suci.vocab.data.repository.VocabRepository
import com.suci.vocab.data.update.GitHubUpdateChecker
import com.suci.vocab.data.update.UpdateCheckResult
import com.suci.vocab.domain.StudyMode
import com.suci.vocab.domain.photoscan.AI_VISION_PRESETS
import com.suci.vocab.ui.components.ProfileSwitcherDialog
import com.suci.vocab.ui.components.SoftTag
import com.suci.vocab.ui.components.SuCiCard
import com.suci.vocab.ui.theme.LocalSuCiColors
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    repository: VocabRepository,
    ttsManager: WordTtsManager,
    settings: UserSettings,
    onOpenImport: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val semantic = LocalSuCiColors.current
    val profiles by repository.observeProfileSummaries().collectAsState(initial = emptyList())
    val activeProfile = profiles.firstOrNull { it.id == settings.activeProfileId } ?: profiles.firstOrNull()

    var showProfileDialog by remember { mutableStateOf(false) }
    var checkingUpdate by remember { mutableStateOf(false) }
    var availableUpdate by remember { mutableStateOf<UpdateCheckResult.UpdateAvailable?>(null) }

    var aiPreset by remember(settings.aiProviderPreset) { mutableStateOf(settings.aiProviderPreset) }
    var aiBaseUrl by remember(settings.aiBaseUrl) { mutableStateOf(settings.aiBaseUrl) }
    var aiModel by remember(settings.aiModel) { mutableStateOf(settings.aiModel) }
    var aiApiKey by remember(settings.aiApiKey) { mutableStateOf(settings.aiApiKey) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = "设置",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground
            )

            // Multi-user / Student Profiles Card
            SuCiCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "多用户 / 学生档案",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "当前：${activeProfile?.name ?: "默认用户"}（共 ${profiles.size.coerceAtLeast(1)} 人）· 共享词库，进度与错题本完全独立",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (profiles.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        profiles.forEach { p ->
                            FilterChip(
                                selected = p.id == (activeProfile?.id ?: settings.activeProfileId),
                                onClick = {
                                    if (p.id != activeProfile?.id) {
                                        scope.launch {
                                            repository.switchProfile(p.id)
                                            onShowMessage("已切换至「${p.name}」")
                                        }
                                    }
                                },
                                label = { Text(p.name) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            )
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = { showProfileDialog = true },
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("管理档案 / 新建学生")
                }
            }

            // Study Plan Card
            SuCiCard(modifier = Modifier.fillMaxWidth()) {
                Text("学习计划", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(14.dp))

                Text("每日新词目标", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    listOf(10, 20, 30, 50).forEach { target ->
                        FilterChip(
                            selected = settings.dailyNewTarget == target,
                            onClick = { scope.launch { repository.setDailyNewTarget(target) } },
                            label = { Text("$target 词") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))
                HorizontalDivider(color = semantic.cardBorder)
                Spacer(Modifier.height(14.dp))

                Text("复习巩固默认题型", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    StudyMode.entries.forEach { mode ->
                        FilterChip(
                            selected = settings.defaultStudyMode.equals(mode.name, ignoreCase = true),
                            onClick = { scope.launch { repository.setDefaultStudyMode(mode.name) } },
                            label = { Text(mode.label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))
                HorizontalDivider(color = semantic.cardBorder)
                Spacer(Modifier.height(14.dp))

                Text("错题攻克连对次数", style = MaterialTheme.typography.bodyMedium)
                Text(
                    text = "连续答对指定次数后，自动从错题本移出",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(2, 3, 5).forEach { streak ->
                        FilterChip(
                            selected = settings.mistakeGraduationStreak == streak,
                            onClick = { scope.launch { repository.setMistakeGraduationStreak(streak) } },
                            label = { Text("连对 $streak 次") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        )
                    }
                }
            }

            // AI Vision Photo Scan Card
            SuCiCard(modifier = Modifier.fillMaxWidth()) {
                Text("拍照提词 · AI 视觉模型配置", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "API Key 仅保存在本地设备。配置后可精准识别红笔手写笔记与圈画错词；未配置时也可随时使用「离线红笔圈词」。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    AI_VISION_PRESETS.forEach { p ->
                        FilterChip(
                            selected = aiPreset == p.id,
                            onClick = {
                                aiPreset = p.id
                                if (p.baseUrl.isNotEmpty()) aiBaseUrl = p.baseUrl
                                if (p.defaultModel.isNotEmpty()) aiModel = p.defaultModel
                            },
                            label = { Text(p.label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = aiBaseUrl,
                    onValueChange = { aiBaseUrl = it },
                    label = { Text("API Base URL") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = aiModel,
                    onValueChange = { aiModel = it },
                    label = { Text("视觉模型名称") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = aiApiKey,
                    onValueChange = { aiApiKey = it },
                    label = { Text("API Key") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = {
                        scope.launch {
                            repository.saveAiVisionConfig(aiPreset, aiBaseUrl, aiModel, aiApiKey)
                            onShowMessage("AI 视觉模型配置已保存")
                        }
                    },
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("保存 AI 配置")
                }
            }

            // Pronunciation & Display Card
            SuCiCard(modifier = Modifier.fillMaxWidth()) {
                Text("发音与展示", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(12.dp))

                SwitchSettingRow(
                    title = "切换单词时自动发音",
                    subtitle = "卡片与测验模式下自动朗读当前单词",
                    checked = settings.autoPronounce,
                    onCheckedChange = { scope.launch { repository.setAutoPronounce(it) } }
                )

                Spacer(Modifier.height(10.dp))
                HorizontalDivider(color = semantic.cardBorder)
                Spacer(Modifier.height(12.dp))

                SwitchSettingRow(
                    title = "在线真人发音（自动缓存）",
                    subtitle = "优先使用词典真人 MP3 并缓存至本地离线复用；无网络时自动回退系统 TTS",
                    checked = settings.preferOnlineAudio,
                    onCheckedChange = { scope.launch { repository.setPreferOnlineAudio(it) } }
                )

                Spacer(Modifier.height(10.dp))
                HorizontalDivider(color = semantic.cardBorder)
                Spacer(Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("发音口音", style = MaterialTheme.typography.bodyMedium)
                    OutlinedButton(
                        onClick = {
                            ttsManager.speak("pronunciation") { msg -> onShowMessage(msg) }
                        },
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("测试发音")
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TtsAccent.entries.forEach { accent ->
                        FilterChip(
                            selected = settings.ttsAccent == accent,
                            onClick = { scope.launch { repository.setTtsAccent(accent) } },
                            label = { Text(accent.label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))
                HorizontalDivider(color = semantic.cardBorder)
                Spacer(Modifier.height(12.dp))

                SwitchSettingRow(
                    title = "卡片正面显示音标",
                    subtitle = "关闭后可更专注于拼写与词形识别",
                    checked = settings.showPhoneticOnFront,
                    onCheckedChange = { scope.launch { repository.setShowPhoneticOnFront(it) } }
                )
            }

            // Theme Card
            SuCiCard(modifier = Modifier.fillMaxWidth()) {
                Text("外观主题", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = settings.themeMode == mode,
                            onClick = { scope.launch { repository.setThemeMode(mode) } },
                            label = { Text(mode.label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        )
                    }
                }
            }

            // About, Developer Attribution & Update Card
            SuCiCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("关于素词", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    SoftTag(
                        text = "v${AppMetadata.APP_VERSION}",
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "素词是一款面向初中、高中及四六级学习者的简约离线背词应用，适配手机与平板分栏布局。数据全部安全保存于本地设备，无广告、无干扰。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "新学模式直接展示释义与例句；复习巩固默认采用选义、拼词、拼写与卡片自测智能混合。独立「连连看」栏目适合轻松配对记忆。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(Modifier.height(14.dp))
                HorizontalDivider(color = semantic.cardBorder)
                Spacer(Modifier.height(12.dp))

                Text(
                    text = "开发者：${AppMetadata.DEVELOPER_NAME}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(8.dp))

                ExternalLinkRow(
                    icon = Icons.Outlined.PlayCircleOutline,
                    title = "开发者主页",
                    subtitle = AppMetadata.DEVELOPER_BILIBILI_NAME,
                    onClick = { openExternalUrl(context, AppMetadata.BILIBILI_URL, onShowMessage) }
                )
                ExternalLinkRow(
                    icon = Icons.Outlined.Person,
                    title = "开发者 GitHub",
                    subtitle = AppMetadata.DEVELOPER_GITHUB_NAME,
                    onClick = { openExternalUrl(context, AppMetadata.GITHUB_PROFILE_URL, onShowMessage) }
                )

                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = {
                            if (checkingUpdate) return@Button
                            scope.launch {
                                checkingUpdate = true
                                val result = GitHubUpdateChecker.checkLatestRelease(AppMetadata.APP_VERSION)
                                checkingUpdate = false
                                when (result) {
                                    is UpdateCheckResult.UpdateAvailable -> availableUpdate = result
                                    is UpdateCheckResult.UpToDate -> {
                                        onShowMessage("当前已是最新版本（v${result.currentVersion}）")
                                    }
                                    is UpdateCheckResult.NoReleaseYet -> {
                                        onShowMessage("暂无已发布的新版本")
                                    }
                                    is UpdateCheckResult.Error -> {
                                        onShowMessage(result.message)
                                    }
                                }
                            }
                        },
                        enabled = !checkingUpdate,
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        if (checkingUpdate) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(if (checkingUpdate) "检查中…" else "检查更新")
                    }
                    OutlinedButton(
                        onClick = { openExternalUrl(context, AppMetadata.PROJECT_URL, onShowMessage) },
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("项目地址")
                    }
                }
            }

            Spacer(Modifier.height(20.dp))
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

    availableUpdate?.let { update ->
        AlertDialog(
            onDismissRequest = { availableUpdate = null },
            title = { Text("发现新版本 v${update.latestVersion}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(update.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(update.releaseNotes, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val url = update.apkDownloadUrl ?: update.releaseUrl
                        availableUpdate = null
                        openExternalUrl(context, url, onShowMessage)
                    }
                ) {
                    Text("前往下载")
                }
            },
            dismissButton = {
                TextButton(onClick = { availableUpdate = null }) {
                    Text("稍后再说")
                }
            }
        )
    }
}

@Composable
private fun ExternalLinkRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
            contentDescription = "打开链接",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp)
        )
    }
}

@Composable
private fun SwitchSettingRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(text = title, style = MaterialTheme.typography.bodyMedium)
            Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

private fun openExternalUrl(
    context: Context,
    url: String,
    onError: (String) -> Unit
) {
    runCatching {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }.onFailure {
        onError("未能打开浏览器，请手动访问：$url")
    }
}
