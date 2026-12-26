package com.suci.vocab.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.suci.vocab.SuCiApplication
import com.suci.vocab.data.prefs.UserSettings
import com.suci.vocab.domain.SessionType
import com.suci.vocab.domain.StudyMode
import com.suci.vocab.ui.adaptive.LocalWindowLayoutClass
import com.suci.vocab.ui.adaptive.WindowLayoutClass
import com.suci.vocab.ui.adaptive.calculateWindowLayoutClass
import com.suci.vocab.ui.home.HomeScreen
import com.suci.vocab.ui.importer.ImportScreen
import com.suci.vocab.ui.match.MatchGameScreen
import com.suci.vocab.ui.mistakes.MistakesScreen
import com.suci.vocab.ui.photoscan.PhotoScanScreen
import com.suci.vocab.ui.settings.SettingsScreen
import com.suci.vocab.ui.study.StudyScreen
import com.suci.vocab.ui.theme.LocalSuCiColors
import com.suci.vocab.ui.theme.SuCiTheme
import com.suci.vocab.ui.wordbook.WordbookScreen
import kotlinx.coroutines.launch

enum class MainTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    HOME("学习", Icons.Rounded.Home, Icons.Outlined.Home),
    MATCH("连连看", Icons.Rounded.Extension, Icons.Outlined.Extension),
    WORDBOOK("词库", Icons.Rounded.AutoStories, Icons.Outlined.AutoStories),
    MISTAKES("错题", Icons.Rounded.ErrorOutline, Icons.Outlined.ErrorOutline),
    SETTINGS("设置", Icons.Rounded.Settings, Icons.Outlined.Settings)
}

data class StudyLaunchRequest(
    val sessionType: SessionType,
    val wordbookId: Long?,
    val initialMode: StudyMode,
    val onlyHighFrequencyMistakes: Boolean = false,
    val title: String
)

private sealed interface OverlayRoute {
    data class Study(val request: StudyLaunchRequest) : OverlayRoute
    data object Import : OverlayRoute
    data object PhotoScan : OverlayRoute
}

@Composable
fun SuCiApp(app: SuCiApplication) {
    val settings by app.repository.settingsFlow.collectAsState(initial = UserSettings())
    val isSeeded by app.isSeeded.collectAsState()
    val mistakeCount by app.repository.observeMistakeCount().collectAsState(initial = 0)
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var currentTab by rememberSaveable { mutableStateOf(MainTab.HOME) }
    var overlayRoute by remember { mutableStateOf<OverlayRoute?>(null) }
    var wordbookPreselectId by remember { mutableStateOf<Long?>(null) }

    val showMessage: (String) -> Unit = { message ->
        scope.launch {
            snackbarHostState.showSnackbar(message)
        }
    }

    SuCiTheme(themeMode = settings.themeMode) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
        ) {
            val layoutClass = calculateWindowLayoutClass(maxWidth)
            CompositionLocalProvider(LocalWindowLayoutClass provides layoutClass) {
                if (!isSeeded) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(32.dp),
                                strokeWidth = 2.5.dp,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.height(14.dp))
                            Text(
                                text = "正在准备核心词库…",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    val activeOverlay = overlayRoute
                    BackHandler(enabled = activeOverlay != null) {
                        overlayRoute = null
                    }
                    BackHandler(enabled = activeOverlay == null && currentTab != MainTab.HOME) {
                        currentTab = MainTab.HOME
                    }
                    AnimatedContent(
                        targetState = activeOverlay,
                        transitionSpec = {
                            if (targetState != null) {
                                (fadeIn(tween(240)) + slideInVertically(tween(260)) { it / 24 })
                                    .togetherWith(fadeOut(tween(180)))
                            } else {
                                fadeIn(tween(220))
                                    .togetherWith(fadeOut(tween(180)) + slideOutVertically(tween(200)) { it / 24 })
                            }.using(SizeTransform(clip = false))
                        },
                        label = "overlay_transition"
                    ) { overlay ->
                        if (overlay != null) {
                            Scaffold(
                                snackbarHost = { SnackbarHost(snackbarHostState) },
                                containerColor = MaterialTheme.colorScheme.background
                            ) { innerPadding ->
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(innerPadding)
                                ) {
                                    when (overlay) {
                                        is OverlayRoute.Study -> {
                                            StudyScreen(
                                                repository = app.repository,
                                                ttsManager = app.ttsManager,
                                                settings = settings,
                                                request = overlay.request,
                                                onExit = { overlayRoute = null },
                                                onLaunchMixedReview = {
                                                    overlayRoute = OverlayRoute.Study(
                                                        StudyLaunchRequest(
                                                            sessionType = SessionType.MIXED_REVIEW,
                                                            wordbookId = overlay.request.wordbookId,
                                                            initialMode = StudyMode.MIXED,
                                                            title = "混合复习巩固"
                                                        )
                                                    )
                                                },
                                                onShowMessage = showMessage
                                            )
                                        }

                                        OverlayRoute.Import -> {
                                            ImportScreen(
                                                repository = app.repository,
                                                onBack = { overlayRoute = null },
                                                onImportSuccess = { targetBookId, summary ->
                                                    overlayRoute = null
                                                    wordbookPreselectId = targetBookId
                                                    currentTab = MainTab.WORDBOOK
                                                    showMessage(summary)
                                                }
                                            )
                                        }

                                        OverlayRoute.PhotoScan -> {
                                            PhotoScanScreen(
                                                repository = app.repository,
                                                ttsManager = app.ttsManager,
                                                settings = settings,
                                                onBack = { overlayRoute = null },
                                                onImportSuccess = { targetBookId, summary ->
                                                    overlayRoute = null
                                                    wordbookPreselectId = targetBookId
                                                    currentTab = MainTab.MISTAKES
                                                    showMessage(summary)
                                                },
                                                onShowMessage = showMessage
                                            )
                                        }
                                    }
                                }
                            }
                        } else {
                            AnimatedContent(
                                targetState = layoutClass == WindowLayoutClass.COMPACT,
                                transitionSpec = {
                                    fadeIn(tween(260))
                                        .togetherWith(fadeOut(tween(180)))
                                        .using(SizeTransform(clip = false))
                                },
                                label = "adaptive_chrome"
                            ) { isCompact ->
                                if (isCompact) {
                                    Scaffold(
                                        containerColor = MaterialTheme.colorScheme.background,
                                        snackbarHost = { SnackbarHost(snackbarHostState) },
                                        bottomBar = {
                                            Column {
                                                HorizontalDivider(color = LocalSuCiColors.current.cardBorder)
                                                NavigationBar(
                                                    containerColor = MaterialTheme.colorScheme.surface,
                                                    tonalElevation = 0.dp
                                                ) {
                                                    MainTab.entries.forEach { tab ->
                                                        val selected = currentTab == tab
                                                        NavigationBarItem(
                                                            selected = selected,
                                                            onClick = { currentTab = tab },
                                                            icon = {
                                                                NavIconWithBadge(
                                                                    tab = tab,
                                                                    selected = selected,
                                                                    mistakeCount = mistakeCount
                                                                )
                                                            },
                                                            label = { Text(tab.label, style = MaterialTheme.typography.labelMedium) },
                                                            colors = NavigationBarItemDefaults.colors(
                                                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                                            )
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    ) { innerPadding ->
                                        MainTabContent(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .padding(innerPadding),
                                            currentTab = currentTab,
                                            app = app,
                                            settings = settings,
                                            wordbookPreselectId = wordbookPreselectId,
                                            onClearPreselect = { wordbookPreselectId = null },
                                            onStartStudy = { overlayRoute = OverlayRoute.Study(it) },
                                            onOpenImport = { overlayRoute = OverlayRoute.Import },
                                            onOpenPhotoScan = { overlayRoute = OverlayRoute.PhotoScan },
                                            onNavigateTab = { currentTab = it },
                                            onShowMessage = showMessage
                                        )
                                    }
                                } else {
                                    val railWidth by animateDpAsState(
                                        targetValue = if (layoutClass == WindowLayoutClass.EXPANDED) 92.dp else 76.dp,
                                        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                                        label = "rail_width"
                                    )
                                    // Tablet / Foldable layout with calm NavigationRail
                                    Scaffold(
                                        containerColor = MaterialTheme.colorScheme.background,
                                        snackbarHost = { SnackbarHost(snackbarHostState) }
                                    ) { innerPadding ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .padding(innerPadding)
                                        ) {
                                            NavigationRail(
                                                modifier = Modifier
                                                    .fillMaxHeight()
                                                    .width(railWidth),
                                                containerColor = MaterialTheme.colorScheme.surface,
                                                header = {
                                                    Column(
                                                        modifier = Modifier.padding(top = 18.dp, bottom = 20.dp),
                                                        horizontalAlignment = Alignment.CenterHorizontally
                                                    ) {
                                                        Box(
                                                            modifier = Modifier
                                                                .size(40.dp)
                                                                .clip(RoundedCornerShape(12.dp))
                                                                .background(MaterialTheme.colorScheme.primary),
                                                            contentAlignment = Alignment.Center
                                                        ) {
                                                            Text(
                                                                text = "素",
                                                                color = MaterialTheme.colorScheme.onPrimary,
                                                                style = MaterialTheme.typography.titleMedium,
                                                                fontWeight = FontWeight.SemiBold
                                                            )
                                                        }
                                                        Spacer(Modifier.height(4.dp))
                                                        Text(
                                                            text = "素词",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                    }
                                                }
                                            ) {
                                                Column(
                                                    modifier = Modifier.fillMaxHeight(),
                                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                                    horizontalAlignment = Alignment.CenterHorizontally
                                                ) {
                                                    MainTab.entries.forEach { tab ->
                                                        val selected = currentTab == tab
                                                        NavigationRailItem(
                                                            selected = selected,
                                                            onClick = { currentTab = tab },
                                                            icon = {
                                                                NavIconWithBadge(
                                                                    tab = tab,
                                                                    selected = selected,
                                                                    mistakeCount = mistakeCount
                                                                )
                                                            },
                                                            label = { Text(tab.label, style = MaterialTheme.typography.labelSmall) },
                                                            colors = NavigationRailItemDefaults.colors(
                                                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                                            )
                                                        )
                                                    }
                                                }
                                            }
                                            VerticalDivider(color = LocalSuCiColors.current.cardBorder)
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .fillMaxHeight()
                                            ) {
                                                MainTabContent(
                                                    modifier = Modifier.fillMaxSize(),
                                                    currentTab = currentTab,
                                                    app = app,
                                                    settings = settings,
                                                    wordbookPreselectId = wordbookPreselectId,
                                                    onClearPreselect = { wordbookPreselectId = null },
                                                    onStartStudy = { overlayRoute = OverlayRoute.Study(it) },
                                                    onOpenImport = { overlayRoute = OverlayRoute.Import },
                                                    onOpenPhotoScan = { overlayRoute = OverlayRoute.PhotoScan },
                                                    onNavigateTab = { currentTab = it },
                                                    onShowMessage = showMessage
                                                )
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
    }
}

@Composable
private fun NavIconWithBadge(
    tab: MainTab,
    selected: Boolean,
    mistakeCount: Int
) {
    val icon = if (selected) tab.selectedIcon else tab.unselectedIcon
    if (tab == MainTab.MISTAKES && mistakeCount > 0) {
        BadgedBox(
            badge = {
                Badge(
                    containerColor = LocalSuCiColors.current.mistake,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ) {
                    Text(
                        text = if (mistakeCount > 99) "99+" else mistakeCount.toString(),
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
        ) {
            Icon(imageVector = icon, contentDescription = tab.label)
        }
    } else {
        Icon(imageVector = icon, contentDescription = tab.label)
    }
}

@Composable
private fun MainTabContent(
    modifier: Modifier,
    currentTab: MainTab,
    app: SuCiApplication,
    settings: UserSettings,
    wordbookPreselectId: Long?,
    onClearPreselect: () -> Unit,
    onStartStudy: (StudyLaunchRequest) -> Unit,
    onOpenImport: () -> Unit,
    onOpenPhotoScan: () -> Unit,
    onNavigateTab: (MainTab) -> Unit,
    onShowMessage: (String) -> Unit
) {
    Crossfade(
        targetState = currentTab,
        modifier = modifier,
        label = "tab_crossfade"
    ) { tab ->
        when (tab) {
            MainTab.HOME -> HomeScreen(
                repository = app.repository,
                settings = settings,
                onStartStudy = onStartStudy,
                onOpenImport = onOpenImport,
                onOpenPhotoScan = onOpenPhotoScan,
                onOpenMistakes = { onNavigateTab(MainTab.MISTAKES) },
                onOpenWordbooks = { onNavigateTab(MainTab.WORDBOOK) },
                onShowMessage = onShowMessage
            )

            MainTab.MATCH -> MatchGameScreen(
                repository = app.repository,
                ttsManager = app.ttsManager,
                settings = settings,
                onShowMessage = onShowMessage
            )

            MainTab.WORDBOOK -> WordbookScreen(
                repository = app.repository,
                ttsManager = app.ttsManager,
                settings = settings,
                preselectedWordbookId = wordbookPreselectId,
                onClearPreselect = onClearPreselect,
                onStartStudy = onStartStudy,
                onOpenImport = onOpenImport,
                onShowMessage = onShowMessage
            )

            MainTab.MISTAKES -> MistakesScreen(
                repository = app.repository,
                ttsManager = app.ttsManager,
                settings = settings,
                onStartStudy = onStartStudy,
                onOpenPhotoScan = onOpenPhotoScan,
                onShowMessage = onShowMessage
            )

            MainTab.SETTINGS -> SettingsScreen(
                repository = app.repository,
                ttsManager = app.ttsManager,
                settings = settings,
                onOpenImport = onOpenImport,
                onShowMessage = onShowMessage
            )
        }
    }
}
