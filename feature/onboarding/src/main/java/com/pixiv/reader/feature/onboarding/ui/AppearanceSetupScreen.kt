package com.pixiv.reader.feature.onboarding.ui

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BrightnessAuto
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.ColorLens
import androidx.compose.material.icons.filled.Dock
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhotoSizeSelectLarge
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.pixiv.api.model.Illust
import com.pixiv.api.model.ImageUrls
import com.pixiv.api.model.Tag
import com.pixiv.api.model.User
import com.pixiv.reader.core.common.R as CoreR
import com.pixiv.reader.core.common.config.AppLanguage
import com.pixiv.reader.core.common.config.BottomNavBarStyle
import com.pixiv.reader.core.common.config.IllustDisplayConfig
import com.pixiv.reader.core.common.config.ThemeMode
import com.pixiv.reader.core.common.config.localeFor
import com.pixiv.reader.core.common.ui.MAX_CONTENT_WIDTH_DP
import com.pixiv.reader.core.common.ui.classifyWindowWidth
import com.pixiv.reader.core.common.ui.useRail
import com.pixiv.reader.core.ui.component.actions.LocalCardActionsHost
import com.pixiv.reader.core.ui.component.actions.LocalFavoriteState
import com.pixiv.reader.core.ui.component.card.IllustCard
import com.pixiv.reader.core.ui.component.card.StatMetricItem
import com.pixiv.reader.core.ui.component.card.TagChip
import com.pixiv.reader.core.ui.component.detail.LocalHeroMorphEnabled
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue
import com.pixiv.reader.core.ui.component.grid.LocalIllustDisplayConfig
import com.pixiv.reader.core.ui.component.input.AccentIconBadge
import com.pixiv.reader.core.ui.component.input.CompactFilterChip
import com.pixiv.reader.core.ui.component.input.FollowPillButton
import com.pixiv.reader.core.ui.component.input.PillSegmentedRow
import com.pixiv.reader.core.ui.component.input.pressScale
import com.pixiv.reader.core.ui.component.layout.AdaptiveBottomBar
import com.pixiv.reader.core.ui.component.layout.AdaptiveContentBox
import com.pixiv.reader.core.ui.component.layout.AdaptiveNavItem
import com.pixiv.reader.core.ui.component.layout.BackTopAppBar
import com.pixiv.reader.core.ui.component.layout.SectionTitle
import com.pixiv.reader.core.ui.component.layout.currentWindowSizeClass
import com.pixiv.reader.core.ui.component.layout.detailListWidth
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.LocalColorStyleEnabled
import com.pixiv.reader.core.ui.theme.PixivReaderTheme
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.SettingAccentGreen
import com.pixiv.reader.core.ui.theme.SettingAccentOrange
import com.pixiv.reader.core.ui.theme.SettingAccentPink
import com.pixiv.reader.core.ui.theme.SettingAccentTeal
import com.pixiv.reader.core.ui.theme.SettingAccentViolet
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.feature.onboarding.R
import kotlinx.coroutines.launch

enum class AppearanceSetupMode {
    STARTUP,
    SETTINGS,
}

enum class AppearanceSetupStep {
    LANGUAGE,
    THEME_MODE,
    DYNAMIC_COLOR,
    COLOR_STYLE,
    BOTTOM_NAV_BAR,
    CARD_STYLE,
    WATERFALL_COLUMNS,
}

// 首次启动仅保留语言与主题两步核心决策以降低冷启动阻力，其余视觉微调留在设置页完整向导中。
internal fun appearanceSetupSteps(
    showDynamicColor: Boolean,
    showBottomBar: Boolean,
    mode: AppearanceSetupMode = AppearanceSetupMode.SETTINGS,
): List<AppearanceSetupStep> = buildList {
    add(AppearanceSetupStep.LANGUAGE)
    add(AppearanceSetupStep.THEME_MODE)
    if (mode == AppearanceSetupMode.STARTUP) return@buildList
    if (showDynamicColor) add(AppearanceSetupStep.DYNAMIC_COLOR)
    add(AppearanceSetupStep.COLOR_STYLE)
    if (showBottomBar) add(AppearanceSetupStep.BOTTOM_NAV_BAR)
    add(AppearanceSetupStep.CARD_STYLE)
    add(AppearanceSetupStep.WATERFALL_COLUMNS)
}

private val AutoWaterfallCells = StaggeredGridCells.Adaptive(160.dp)

// 主壳实测宽度已经扣除了侧栏。首次启动还没有主壳，按 M3 WideNavigationRail 收起时的宽度估算。
internal fun resolveAutoWaterfallColumns(
    screenWidthDp: Int,
    homeContentWidthPx: Int = 0,
    density: Density = Density(1f),
): Int = with(density) {
    val contentWidth = when {
        homeContentWidthPx > 0 -> homeContentWidthPx.toDp()
        classifyWindowWidth(screenWidthDp).useRail() -> screenWidthDp.dp - 96.dp
        else -> screenWidthDp.dp
    }
    val available = (detailListWidth(contentWidth).roundToPx() - (Spacing.md * 2).roundToPx()).coerceAtLeast(0)
    val spacing = Spacing.sm.roundToPx()
    with(AutoWaterfallCells) {
        calculateCrossAxisCellSizes(available, spacing).size
    }
}

internal fun remapStepIndex(
    previousStep: AppearanceSetupStep,
    newSteps: List<AppearanceSetupStep>,
    fallbackIndex: Int,
): Int {
    if (newSteps.isEmpty()) return 0
    val direct = newSteps.indexOf(previousStep)
    if (direct >= 0) return direct
    val originalOrder = AppearanceSetupStep.entries.indexOf(previousStep)
    val nextRetained = newSteps.indexOfFirst { AppearanceSetupStep.entries.indexOf(it) > originalOrder }
    return if (nextRetained >= 0) nextRetained else fallbackIndex.coerceIn(0, newSteps.lastIndex)
}

data class AppearanceSetupDraft(
    val appLanguage: String = AppLanguage.SYSTEM,
    val themeMode: ThemeMode = ThemeMode.FOLLOW_SYSTEM,
    val dynamicColor: Boolean = true,
    val colorStyleEnabled: Boolean = false,
    val bottomNavBarStyle: BottomNavBarStyle = BottomNavBarStyle.DOCKED,
    val illustCompactCard: Boolean = false,
    val waterfallColumnsPortrait: Int = 0,
    val waterfallColumnsLandscape: Int = 0,
) {
    fun hasChangesComparedTo(initial: AppearanceSetupDraft): Boolean = this != initial
}

internal fun restoreAppearanceSetupDraft(list: List<Any?>): AppearanceSetupDraft {
    // 兼容旧版 5 字段列表（首项为 themeMode Int，无语言与列数）
    if (list.size == 5 && list.firstOrNull() is Int) {
        return AppearanceSetupDraft(
            themeMode = ThemeMode.from((list.getOrNull(0) as? Int) ?: ThemeMode.FOLLOW_SYSTEM.value),
            dynamicColor = (list.getOrNull(1) as? Boolean) ?: true,
            colorStyleEnabled = (list.getOrNull(2) as? Boolean) ?: false,
            bottomNavBarStyle = BottomNavBarStyle.from((list.getOrNull(3) as? Int) ?: BottomNavBarStyle.DOCKED.value),
            illustCompactCard = (list.getOrNull(4) as? Boolean) ?: false,
        )
    }
    return AppearanceSetupDraft(
        appLanguage = (list.getOrNull(0) as? String)?.takeIf { it.isNotBlank() } ?: AppLanguage.SYSTEM,
        themeMode = ThemeMode.from((list.getOrNull(1) as? Int) ?: ThemeMode.FOLLOW_SYSTEM.value),
        dynamicColor = (list.getOrNull(2) as? Boolean) ?: true,
        colorStyleEnabled = (list.getOrNull(3) as? Boolean) ?: false,
        bottomNavBarStyle = BottomNavBarStyle.from((list.getOrNull(4) as? Int) ?: BottomNavBarStyle.DOCKED.value),
        illustCompactCard = (list.getOrNull(5) as? Boolean) ?: false,
        waterfallColumnsPortrait = (list.getOrNull(6) as? Int) ?: 0,
        waterfallColumnsLandscape = (list.getOrNull(7) as? Int) ?: 0,
    )
}

private val AppearanceSetupDraftSaver = listSaver<AppearanceSetupDraft, Any>(
    save = {
        listOf(
            it.appLanguage,
            it.themeMode.value,
            it.dynamicColor,
            it.colorStyleEnabled,
            it.bottomNavBarStyle.value,
            it.illustCompactCard,
            it.waterfallColumnsPortrait,
            it.waterfallColumnsLandscape,
        )
    },
    restore = ::restoreAppearanceSetupDraft,
)

/**
 * 使用前与设置页共用的分步 UI 风格可视化对比自定义向导（一页一项，语言置于首页）：
 * - 草稿通过局部 [Configuration] 上下文、[PixivReaderTheme] 与 [LocalColorStyleEnabled] 实时生效、零副作用；
 * - 所有对比区直接复用应用内真实在用组件；点击应用/保存时一次性提交，跳过或返回完全保留原始偏好。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AppearanceSetupScreen(
    mode: AppearanceSetupMode,
    initialDraft: AppearanceSetupDraft,
    onApply: (AppearanceSetupDraft) -> Unit,
    modifier: Modifier = Modifier,
    saving: Boolean = false,
    errorMessage: String? = null,
    @StringRes errorMessageRes: Int? = null,
    onSkip: () -> Unit = {},
    onBack: () -> Unit = {},
    homeContentWidthPx: Int = 0,
) {
    var baselineDraft by rememberSaveable(stateSaver = AppearanceSetupDraftSaver) {
        mutableStateOf(initialDraft)
    }
    var draft by rememberSaveable(stateSaver = AppearanceSetupDraftSaver) {
        mutableStateOf(initialDraft)
    }
    var hasUserEdited by rememberSaveable { mutableStateOf(false) }

    // 异步偏好首值晚到时，若用户尚未操作则同步基线与草稿，防止默认 0 覆盖既有列数
    LaunchedEffect(initialDraft) {
        if (!hasUserEdited && draft == baselineDraft && initialDraft != baselineDraft) {
            baselineDraft = initialDraft
            draft = initialDraft
        }
    }

    fun updateDraft(transform: (AppearanceSetupDraft) -> AppearanceSetupDraft) {
        hasUserEdited = true
        draft = transform(draft)
    }

    val baseContext = LocalContext.current
    val baseConfiguration = LocalConfiguration.current
    val systemDark = isSystemInDarkTheme()
    val draftIsDark = when (draft.themeMode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        else -> systemDark
    }
    val showBottomBarOption = !currentWindowSizeClass().useRail()
    val showDynamicColorOption = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val steps = remember(showDynamicColorOption, showBottomBarOption, mode) {
        appearanceSetupSteps(
            showDynamicColor = showDynamicColorOption,
            showBottomBar = showBottomBarOption,
            mode = mode,
        )
    }
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { steps.size })
    val scope = rememberCoroutineScope()
    val haptic = rememberHapticCue()

    var activeStep by rememberSaveable { mutableStateOf(steps.first()) }
    var trackedSteps by remember { mutableStateOf(steps) }
    LaunchedEffect(steps) {
        if (steps != trackedSteps) {
            val target = remapStepIndex(activeStep, steps, pagerState.currentPage)
            trackedSteps = steps
            if (pagerState.currentPage != target) {
                pagerState.scrollToPage(target)
            }
            activeStep = steps[target]
        }
    }
    LaunchedEffect(pagerState.currentPage) {
        if (steps == trackedSteps) {
            activeStep = steps[pagerState.currentPage.coerceIn(0, steps.lastIndex)]
        }
    }

    // 局部覆盖语言上下文：向导内切语言立即刷新全页与真实预览文案，不触发 Activity 重建也不污染原偏好
    val previewContext = remember(baseContext, baseConfiguration, draft.appLanguage) {
        val targetLocale = localeFor(draft.appLanguage)
        val config = Configuration(baseConfiguration).apply {
            if (targetLocale != null) {
                setLocale(targetLocale)
                setLayoutDirection(targetLocale)
            } else {
                val systemLocales = Resources.getSystem().configuration.locales
                setLocales(systemLocales)
                if (!systemLocales.isEmpty) setLayoutDirection(systemLocales[0])
            }
        }
        baseContext.createConfigurationContext(config)
    }

    val currentPage = pagerState.currentPage.coerceIn(0, steps.lastIndex)
    val isFirstPage = currentPage == 0
    val isLastPage = currentPage == steps.lastIndex

    // 保存期间吞掉系统返回，避免路由被 pop 中止正在挂起的 DataStore 写入
    BackHandler(enabled = true) {
        if (saving) return@BackHandler
        if (!isFirstPage) {
            scope.launch { pagerState.animateScrollToPage(currentPage - 1) }
        } else if (mode == AppearanceSetupMode.STARTUP) {
            onSkip()
        } else {
            onBack()
        }
    }

    CompositionLocalProvider(
        LocalContext provides previewContext,
        LocalResources provides previewContext.resources,
        LocalConfiguration provides previewContext.resources.configuration,
    ) {
        PixivReaderTheme(
            darkTheme = draftIsDark,
            dynamicColor = draft.dynamicColor,
        ) {
            CompositionLocalProvider(LocalColorStyleEnabled provides draft.colorStyleEnabled) {
                val themeSampleIllust = rememberThemeSampleIllust()
                val cardSampleIllust = rememberCardSampleIllust()
                val waterfallSamples = rememberWaterfallSampleIllusts()
                val previewNavItems = rememberPreviewNavItems()

                Scaffold(
                    modifier = modifier.fillMaxSize(),
                    containerColor = MaterialTheme.colorScheme.surface,
                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                    topBar = {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            if (mode == AppearanceSetupMode.SETTINGS) {
                                BackTopAppBar(
                                    title = stringResource(R.string.appearance_setup_settings_title),
                                    onBack = onBack,
                                    backEnabled = !saving,
                                    actions = {
                                        if (!isLastPage && draft.hasChangesComparedTo(baselineDraft)) {
                                            TextButton(
                                                onClick = {
                                                    haptic(PixivHaptics.HapticCue.SUCCESS)
                                                    onApply(draft)
                                                },
                                                enabled = !saving,
                                            ) {
                                                Text(
                                                    text = stringResource(R.string.appearance_setup_save_short),
                                                    style = MaterialTheme.typography.labelLarge,
                                                )
                                            }
                                        }
                                        StepCounterBadge(
                                            current = currentPage + 1,
                                            total = steps.size,
                                            modifier = Modifier.padding(end = Spacing.md),
                                        )
                                    },
                                )
                            } else {
                                Box(
                                    modifier = Modifier.fillMaxWidth(),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .widthIn(max = MAX_CONTENT_WIDTH_DP.dp)
                                            .fillMaxWidth()
                                            .statusBarsPadding()
                                            .padding(horizontal = Spacing.lg, vertical = Spacing.xs),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        StepCounterBadge(
                                            current = currentPage + 1,
                                            total = steps.size,
                                        )
                                        TextButton(
                                            onClick = {
                                                haptic(PixivHaptics.HapticCue.SELECT)
                                                onSkip()
                                            },
                                            enabled = !saving,
                                        ) {
                                            Text(
                                                text = stringResource(R.string.onboarding_skip),
                                                style = MaterialTheme.typography.labelLarge,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                            }
                            StepProgressBar(
                                totalSteps = steps.size,
                                currentStep = currentPage,
                                onSelectStep = { target ->
                                    if (!saving && target != currentPage) {
                                        haptic(PixivHaptics.HapticCue.SELECT)
                                        scope.launch { pagerState.animateScrollToPage(target) }
                                    }
                                },
                            )
                        }
                    },
                    bottomBar = {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            tonalElevation = 2.dp,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                HorizontalDivider(
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                                )
                                Box(
                                    modifier = Modifier.fillMaxWidth(),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .widthIn(max = MAX_CONTENT_WIDTH_DP.dp)
                                            .fillMaxWidth()
                                            .navigationBarsPadding()
                                            .padding(horizontal = Spacing.lg, vertical = Spacing.md),
                                        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                                    ) {
                                        val resolvedError = errorMessageRes?.let { stringResource(it) } ?: errorMessage
                                        if (!resolvedError.isNullOrBlank()) {
                                            Text(
                                                text = resolvedError,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.error,
                                            )
                                        }
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(Spacing.smPlus),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            if (!isFirstPage) {
                                                val prevInteraction = remember { MutableInteractionSource() }
                                                OutlinedButton(
                                                    onClick = {
                                                        haptic(PixivHaptics.HapticCue.SELECT)
                                                        scope.launch { pagerState.animateScrollToPage(currentPage - 1) }
                                                    },
                                                    enabled = !saving,
                                                    interactionSource = prevInteraction,
                                                    shape = AppShapes.pill,
                                                    modifier = Modifier
                                                        .height(48.dp)
                                                        .pressScale(prevInteraction),
                                                ) {
                                                    Text(
                                                        text = stringResource(R.string.tour_prev),
                                                        style = MaterialTheme.typography.labelLarge,
                                                    )
                                                }
                                            }
                                            val primaryInteraction = remember { MutableInteractionSource() }
                                            Button(
                                                onClick = {
                                                    if (isLastPage) {
                                                        haptic(PixivHaptics.HapticCue.SUCCESS)
                                                        onApply(draft)
                                                    } else {
                                                        haptic(PixivHaptics.HapticCue.SELECT)
                                                        scope.launch { pagerState.animateScrollToPage(currentPage + 1) }
                                                    }
                                                },
                                                enabled = !saving,
                                                interactionSource = primaryInteraction,
                                                shape = AppShapes.pill,
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(48.dp)
                                                    .pressScale(primaryInteraction),
                                            ) {
                                                if (saving && isLastPage) {
                                                    LoadingIndicator(
                                                        modifier = Modifier.size(Sizes.s20),
                                                        color = MaterialTheme.colorScheme.onPrimary,
                                                    )
                                                    Spacer(Modifier.width(Spacing.sm))
                                                }
                                                Text(
                                                    text = stringResource(
                                                        when {
                                                            !isLastPage -> R.string.onboarding_next
                                                            mode == AppearanceSetupMode.STARTUP -> R.string.appearance_setup_apply_continue
                                                            else -> R.string.appearance_setup_save_changes
                                                        },
                                                    ),
                                                    style = MaterialTheme.typography.labelLarge,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    },
                ) { padding ->
                    AdaptiveContentBox(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(padding),
                    ) {
                        HorizontalPager(
                            state = pagerState,
                            modifier = Modifier.fillMaxSize(),
                            userScrollEnabled = !saving,
                        ) { page ->
                            val step = steps[page]
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    .padding(
                                        start = Spacing.lg,
                                        end = Spacing.lg,
                                        top = Spacing.xs,
                                        bottom = Spacing.md,
                                    ),
                                verticalArrangement = Arrangement.spacedBy(Spacing.lg),
                            ) {
                                when (step) {
                                    AppearanceSetupStep.LANGUAGE -> LanguageStepPage(
                                        selectedLanguage = draft.appLanguage,
                                        navItems = previewNavItems,
                                        bottomNavBarStyle = draft.bottomNavBarStyle,
                                        onSelectLanguage = { lang -> updateDraft { it.copy(appLanguage = lang) } },
                                    )

                                    AppearanceSetupStep.THEME_MODE -> ThemeModeStepPage(
                                        selectedThemeMode = draft.themeMode,
                                        dynamicColor = draft.dynamicColor,
                                        sampleIllust = themeSampleIllust,
                                        onSelectThemeMode = { theme -> updateDraft { it.copy(themeMode = theme) } },
                                    )

                                    AppearanceSetupStep.DYNAMIC_COLOR -> DynamicColorStepPage(
                                        selectedDynamicColor = draft.dynamicColor,
                                        darkTheme = draftIsDark,
                                        onSelectDynamicColor = { enabled -> updateDraft { it.copy(dynamicColor = enabled) } },
                                    )

                                    AppearanceSetupStep.COLOR_STYLE -> ColorStyleStepPage(
                                        selectedColorStyle = draft.colorStyleEnabled,
                                        onSelectColorStyle = { enabled -> updateDraft { it.copy(colorStyleEnabled = enabled) } },
                                    )

                                    AppearanceSetupStep.BOTTOM_NAV_BAR -> BottomNavBarStepPage(
                                        selectedStyle = draft.bottomNavBarStyle,
                                        navItems = previewNavItems,
                                        onSelectStyle = { style -> updateDraft { it.copy(bottomNavBarStyle = style) } },
                                    )

                                    AppearanceSetupStep.CARD_STYLE -> CardStyleStepPage(
                                        compactCard = draft.illustCompactCard,
                                        sampleIllust = cardSampleIllust,
                                        onSelectCompactCard = { compact -> updateDraft { it.copy(illustCompactCard = compact) } },
                                    )

                                    AppearanceSetupStep.WATERFALL_COLUMNS -> WaterfallColumnsStepPage(
                                        draft = draft,
                                        samples = waterfallSamples,
                                        homeContentWidthPx = homeContentWidthPx,
                                        onSelectPortraitColumns = { cols -> updateDraft { it.copy(waterfallColumnsPortrait = cols) } },
                                        onSelectLandscapeColumns = { cols -> updateDraft { it.copy(waterfallColumnsLandscape = cols) } },
                                    )
                                }
                                Spacer(Modifier.height(Spacing.sm))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StepCounterBadge(
    current: Int,
    total: Int,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = AppShapes.pill,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Text(
            text = stringResource(R.string.tour_step_counter, current, total),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = Spacing.smPlus, vertical = Spacing.xs),
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun StepProgressBar(
    totalSteps: Int,
    currentStep: Int,
    onSelectStep: (Int) -> Unit,
) {
    val spatialSpec = MaterialTheme.motionScheme.fastSpatialSpec<androidx.compose.ui.unit.Dp>()
    val effectsSpec = MaterialTheme.motionScheme.fastEffectsSpec<Color>()
    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .widthIn(max = MAX_CONTENT_WIDTH_DP.dp)
                .fillMaxWidth()
                .padding(horizontal = Spacing.lg)
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.xsPlus),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            repeat(totalSteps) { index ->
                val active = index <= currentStep
                val current = index == currentStep
                val stepLabel = stringResource(R.string.tour_step_counter, index + 1, totalSteps)
                val barHeight by animateDpAsState(
                    targetValue = if (current) 5.dp else 4.dp,
                    animationSpec = spatialSpec,
                    label = "step_bar_height_$index",
                )
                val barColor by animateColorAsState(
                    targetValue = when {
                        current -> MaterialTheme.colorScheme.primary
                        active -> MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                        else -> MaterialTheme.colorScheme.surfaceContainerHighest
                    },
                    animationSpec = effectsSpec,
                    label = "step_bar_color_$index",
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(Sizes.s48)
                        .semantics { contentDescription = stepLabel }
                        .selectable(
                            selected = current,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Tab,
                            onClick = { onSelectStep(index) },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(barHeight)
                            .clip(AppShapes.pill)
                            .background(barColor),
                    )
                }
            }
        }
    }
}

@Composable
private fun WizardStepHeader(
    icon: ImageVector,
    accent: Color,
    title: String,
    subtitle: String,
) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        AccentIconBadge(
            icon = icon,
            accent = accent,
            size = Sizes.s44,
            cornerRadius = 13.dp,
            iconSize = Sizes.s24,
        )
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LanguageStepPage(
    selectedLanguage: String,
    navItems: List<AdaptiveNavItem>,
    bottomNavBarStyle: BottomNavBarStyle,
    onSelectLanguage: (String) -> Unit,
) {
    WizardStepHeader(
        icon = Icons.Filled.Translate,
        accent = SettingAccentTeal,
        title = stringResource(R.string.appearance_setup_language_title),
        subtitle = stringResource(R.string.appearance_setup_language_subtitle),
    )

    // 实时用真实组件呈现当前选中的界面语言效果
    Surface(
        shape = AppShapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(Spacing.smPlus),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(AppShapes.card)
                    .background(MaterialTheme.colorScheme.surface)
                    .border(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                        shape = AppShapes.card,
                    )
                    .clearAndSetSemantics {},
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                IsolatedPreviewScope {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = Spacing.md, end = Spacing.md, top = Spacing.md),
                        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                    ) {
                        SectionTitle(
                            text = stringResource(R.string.appearance_setup_sample_stats_header),
                            icon = Icons.Filled.Translate,
                            accent = SettingAccentTeal,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            FollowPillButton(
                                isFollowed = false,
                                onClick = {},
                                compact = true,
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(Spacing.xsPlus),
                                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                            ) {
                                TagChip(
                                    text = "#${stringResource(R.string.appearance_setup_sample_tag_scenery)}",
                                    onClick = null,
                                    compact = true,
                                )
                                TagChip(
                                    text = "#${stringResource(R.string.appearance_setup_sample_tag_illust)}",
                                    onClick = null,
                                    compact = true,
                                )
                            }
                        }
                    }
                    AdaptiveBottomBar(
                        items = navItems,
                        selectedRoute = PREVIEW_TAB_HOME,
                        onSelect = {},
                        style = bottomNavBarStyle,
                        applyWindowInsets = false,
                    )
                }
            }
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .clearAndSetSemantics {}
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    ),
            )
        }
    }

    val options = listOf(
        Triple(
            AppLanguage.SYSTEM,
            stringResource(R.string.appearance_setup_follow_system),
            stringResource(R.string.appearance_setup_language_system_desc),
        ),
        Triple(AppLanguage.ZH, "简体中文", null),
        Triple(AppLanguage.ZH_TW, "繁體中文", null),
        Triple(AppLanguage.EN, "English", null),
        Triple(AppLanguage.JA, stringResource(CoreR.string.core_language_japanese), null),
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        options.forEach { (code, title, desc) ->
            OptionRowCard(
                title = title,
                subtitle = desc,
                selected = selectedLanguage == code,
                onSelect = { onSelectLanguage(code) },
            )
        }
    }
}

@Composable
private fun ThemeModeStepPage(
    selectedThemeMode: ThemeMode,
    dynamicColor: Boolean,
    sampleIllust: Illust,
    onSelectThemeMode: (ThemeMode) -> Unit,
) {
    WizardStepHeader(
        icon = Icons.Filled.Palette,
        accent = SettingAccentViolet,
        title = stringResource(R.string.appearance_setup_theme_title),
        subtitle = stringResource(R.string.appearance_setup_theme_subtitle),
    )
    Column(
        modifier = Modifier.selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            StyleComparisonCard(
                title = stringResource(R.string.appearance_setup_theme_light),
                subtitle = stringResource(R.string.appearance_setup_theme_light_desc),
                selected = selectedThemeMode == ThemeMode.LIGHT,
                onSelect = { onSelectThemeMode(ThemeMode.LIGHT) },
                modifier = Modifier.weight(1f),
            ) {
                PixivReaderTheme(darkTheme = false, dynamicColor = dynamicColor) {
                    RealThemeModePreview(illust = sampleIllust)
                }
            }
            StyleComparisonCard(
                title = stringResource(R.string.appearance_setup_theme_dark),
                subtitle = stringResource(R.string.appearance_setup_theme_dark_desc),
                selected = selectedThemeMode == ThemeMode.DARK,
                onSelect = { onSelectThemeMode(ThemeMode.DARK) },
                modifier = Modifier.weight(1f),
            ) {
                PixivReaderTheme(darkTheme = true, dynamicColor = dynamicColor) {
                    RealThemeModePreview(illust = sampleIllust)
                }
            }
        }
        OptionRowCard(
            title = stringResource(R.string.appearance_setup_follow_system),
            subtitle = stringResource(R.string.appearance_setup_theme_system_desc),
            selected = selectedThemeMode == ThemeMode.FOLLOW_SYSTEM,
            onSelect = { onSelectThemeMode(ThemeMode.FOLLOW_SYSTEM) },
            icon = Icons.Filled.BrightnessAuto,
            accent = SettingAccentViolet,
        )
    }
}

@Composable
private fun DynamicColorStepPage(
    selectedDynamicColor: Boolean,
    darkTheme: Boolean,
    onSelectDynamicColor: (Boolean) -> Unit,
) {
    WizardStepHeader(
        icon = Icons.Filled.AutoAwesome,
        accent = SettingAccentPink,
        title = stringResource(R.string.appearance_setup_dynamic_title),
        subtitle = stringResource(R.string.appearance_setup_dynamic_subtitle),
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        StyleComparisonCard(
            title = stringResource(R.string.appearance_setup_dynamic_off),
            subtitle = stringResource(R.string.appearance_setup_dynamic_off_desc),
            selected = !selectedDynamicColor,
            onSelect = { onSelectDynamicColor(false) },
            modifier = Modifier.weight(1f),
        ) {
            PixivReaderTheme(darkTheme = darkTheme, dynamicColor = false) {
                RealDynamicColorPreview()
            }
        }
        StyleComparisonCard(
            title = stringResource(R.string.appearance_setup_dynamic_on),
            subtitle = stringResource(R.string.appearance_setup_dynamic_on_desc),
            selected = selectedDynamicColor,
            onSelect = { onSelectDynamicColor(true) },
            modifier = Modifier.weight(1f),
        ) {
            PixivReaderTheme(darkTheme = darkTheme, dynamicColor = true) {
                RealDynamicColorPreview()
            }
        }
    }
}

@Composable
private fun ColorStyleStepPage(
    selectedColorStyle: Boolean,
    onSelectColorStyle: (Boolean) -> Unit,
) {
    WizardStepHeader(
        icon = Icons.Filled.ColorLens,
        accent = SettingAccentBlue,
        title = stringResource(R.string.appearance_setup_color_style_title),
        subtitle = stringResource(R.string.appearance_setup_color_style_subtitle),
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        StyleComparisonCard(
            title = stringResource(R.string.appearance_setup_color_mono),
            subtitle = stringResource(R.string.appearance_setup_color_mono_desc),
            selected = !selectedColorStyle,
            onSelect = { onSelectColorStyle(false) },
            modifier = Modifier.weight(1f),
        ) {
            CompositionLocalProvider(LocalColorStyleEnabled provides false) {
                RealColorStylePreview()
            }
        }
        StyleComparisonCard(
            title = stringResource(R.string.appearance_setup_color_accent),
            subtitle = stringResource(R.string.appearance_setup_color_accent_desc),
            selected = selectedColorStyle,
            onSelect = { onSelectColorStyle(true) },
            modifier = Modifier.weight(1f),
        ) {
            CompositionLocalProvider(LocalColorStyleEnabled provides true) {
                RealColorStylePreview()
            }
        }
    }
}

@Composable
private fun BottomNavBarStepPage(
    selectedStyle: BottomNavBarStyle,
    navItems: List<AdaptiveNavItem>,
    onSelectStyle: (BottomNavBarStyle) -> Unit,
) {
    WizardStepHeader(
        icon = Icons.Filled.Dock,
        accent = SettingAccentOrange,
        title = stringResource(R.string.appearance_setup_nav_bar_title),
        subtitle = stringResource(R.string.appearance_setup_nav_bar_subtitle),
    )
    Column(
        modifier = Modifier.selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        StyleComparisonCard(
            title = stringResource(R.string.appearance_setup_nav_docked),
            subtitle = stringResource(R.string.appearance_setup_nav_docked_desc),
            selected = selectedStyle == BottomNavBarStyle.DOCKED,
            onSelect = { onSelectStyle(BottomNavBarStyle.DOCKED) },
            modifier = Modifier.fillMaxWidth(),
            previewModifier = Modifier.height(92.dp),
            previewContentAlignment = Alignment.BottomCenter,
        ) {
            RealBottomNavPreview(
                items = navItems,
                style = BottomNavBarStyle.DOCKED,
            )
        }
        StyleComparisonCard(
            title = stringResource(R.string.appearance_setup_nav_floating),
            subtitle = stringResource(R.string.appearance_setup_nav_floating_desc),
            selected = selectedStyle == BottomNavBarStyle.FLOATING_CAPSULE,
            onSelect = { onSelectStyle(BottomNavBarStyle.FLOATING_CAPSULE) },
            modifier = Modifier.fillMaxWidth(),
            previewModifier = Modifier.height(92.dp),
            previewContentAlignment = Alignment.BottomCenter,
        ) {
            RealBottomNavPreview(
                items = navItems,
                style = BottomNavBarStyle.FLOATING_CAPSULE,
            )
        }
    }
}

@Composable
private fun CardStyleStepPage(
    compactCard: Boolean,
    sampleIllust: Illust,
    onSelectCompactCard: (Boolean) -> Unit,
) {
    WizardStepHeader(
        icon = Icons.Filled.PhotoSizeSelectLarge,
        accent = SettingAccentTeal,
        title = stringResource(R.string.appearance_setup_card_title),
        subtitle = stringResource(R.string.appearance_setup_card_subtitle),
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Max)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        StyleComparisonCard(
            title = stringResource(R.string.appearance_setup_card_full),
            subtitle = stringResource(R.string.appearance_setup_card_full_desc),
            selected = !compactCard,
            onSelect = { onSelectCompactCard(false) },
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            fillPreviewHeight = true,
        ) {
            RealIllustCardPreview(
                illust = sampleIllust,
                compact = false,
            )
        }
        StyleComparisonCard(
            title = stringResource(R.string.appearance_setup_card_compact),
            subtitle = stringResource(R.string.appearance_setup_card_compact_desc),
            selected = compactCard,
            onSelect = { onSelectCompactCard(true) },
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            fillPreviewHeight = true,
        ) {
            RealIllustCardPreview(
                illust = sampleIllust,
                compact = true,
            )
        }
    }
}

@Composable
private fun WaterfallColumnsStepPage(
    draft: AppearanceSetupDraft,
    samples: List<Illust>,
    homeContentWidthPx: Int,
    onSelectPortraitColumns: (Int) -> Unit,
    onSelectLandscapeColumns: (Int) -> Unit,
) {
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE ||
        configuration.screenWidthDp > configuration.screenHeightDp
    val selectedColumns = if (isLandscape) draft.waterfallColumnsLandscape else draft.waterfallColumnsPortrait
    val density = LocalDensity.current
    val autoColumns = remember(configuration.screenWidthDp, homeContentWidthPx, density) {
        resolveAutoWaterfallColumns(configuration.screenWidthDp, homeContentWidthPx, density)
    }
    val effectiveColumns = selectedColumns.takeIf { it in 2..6 } ?: autoColumns
    val options = remember(isLandscape) {
        if (isLandscape) {
            listOf(
                0 to R.string.appearance_setup_columns_auto,
                3 to R.string.appearance_setup_columns_3,
                4 to R.string.appearance_setup_columns_4,
                5 to R.string.appearance_setup_columns_5,
            )
        } else {
            listOf(
                0 to R.string.appearance_setup_columns_auto,
                2 to R.string.appearance_setup_columns_2,
                3 to R.string.appearance_setup_columns_3,
                4 to R.string.appearance_setup_columns_4,
            )
        }
    }

    WizardStepHeader(
        icon = Icons.Filled.GridView,
        accent = SettingAccentBlue,
        title = stringResource(R.string.appearance_setup_columns_title),
        subtitle = stringResource(
            if (isLandscape) {
                R.string.appearance_setup_columns_subtitle_landscape
            } else {
                R.string.appearance_setup_columns_subtitle_portrait
            },
        ),
    )

    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        PillSegmentedRow(
            options = options,
            selected = selectedColumns,
            onSelect = { value ->
                if (isLandscape) onSelectLandscapeColumns(value) else onSelectPortraitColumns(value)
            },
            modifier = Modifier.fillMaxWidth(),
        )
        if (selectedColumns == 0) {
            Text(
                text = stringResource(R.string.appearance_setup_columns_auto_hint, autoColumns),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = Spacing.xs),
            )
        }
    }

    val motionSpec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    Surface(
        shape = AppShapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(Spacing.sm),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(AppShapes.card)
                    .background(MaterialTheme.colorScheme.surface)
                    .border(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                        shape = AppShapes.card,
                    )
                    .clearAndSetSemantics {},
            ) {
                IsolatedPreviewScope {
                    CompositionLocalProvider(
                        LocalIllustDisplayConfig provides IllustDisplayConfig(
                            compactCard = draft.illustCompactCard,
                        ),
                    ) {
                        AnimatedContent(
                            targetState = effectiveColumns,
                            transitionSpec = {
                                fadeIn(motionSpec) togetherWith fadeOut(motionSpec)
                            },
                            label = "waterfallColumnsPreview",
                        ) { columns ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(Spacing.sm),
                                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                            ) {
                                repeat(columns) { colIndex ->
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                                    ) {
                                        val first = samples[(colIndex * 2) % samples.size]
                                        val second = samples[(colIndex * 2 + 1) % samples.size]
                                        IllustCard(
                                            illust = first,
                                            onClick = {},
                                            onToggleFavorite = {},
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                        IllustCard(
                                            illust = second,
                                            onClick = {},
                                            onToggleFavorite = {},
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .clearAndSetSemantics {}
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    ),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun StyleComparisonCard(
    title: String,
    subtitle: String,
    selected: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
    previewModifier: Modifier = Modifier,
    previewContentAlignment: Alignment = Alignment.TopCenter,
    fillPreviewHeight: Boolean = false,
    preview: @Composable BoxScope.() -> Unit,
) {
    val haptic = rememberHapticCue()
    val interaction = remember { MutableInteractionSource() }
    val effectsSpec = MaterialTheme.motionScheme.fastEffectsSpec<Color>()
    val borderColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
        },
        animationSpec = effectsSpec,
        label = "style_card_border",
    )
    val containerColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.24f)
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        },
        animationSpec = effectsSpec,
        label = "style_card_bg",
    )
    val borderWidth by animateDpAsState(
        targetValue = if (selected) 2.dp else 1.dp,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "style_card_border_w",
    )
    Box(
        modifier = modifier
            .pressScale(interaction)
            .clip(AppShapes.large)
            .border(width = borderWidth, color = borderColor, shape = AppShapes.large)
            .background(containerColor),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (fillPreviewHeight) Modifier.fillMaxHeight() else Modifier)
                .padding(Spacing.smPlus),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (fillPreviewHeight) Modifier.weight(1f) else Modifier)
                    .then(previewModifier)
                    .clip(AppShapes.card)
                    .background(MaterialTheme.colorScheme.surface)
                    .border(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                        shape = AppShapes.card,
                    )
                    .clearAndSetSemantics {},
                contentAlignment = previewContentAlignment,
            ) {
                IsolatedPreviewScope {
                    preview()
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clearAndSetSemantics {},
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.xsPlus),
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                SelectedCheckBadge(visible = selected)
            }
        }
        // 顶层透明选中遮罩：拦截真实预览组件的点击/长按/横滑手势，确保点击任意位置都能选中本项且不干扰滚动/翻页
        Box(
            modifier = Modifier
                .matchParentSize()
                .semantics { contentDescription = "$title, $subtitle" }
                .selectable(
                    selected = selected,
                    interactionSource = interaction,
                    indication = null,
                    role = Role.RadioButton,
                    onClick = {
                        haptic(PixivHaptics.HapticCue.SELECT)
                        onSelect()
                    },
                ),
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun OptionRowCard(
    title: String,
    subtitle: String?,
    selected: Boolean,
    onSelect: () -> Unit,
    icon: ImageVector? = null,
    accent: Color = Color.Unspecified,
) {
    val haptic = rememberHapticCue()
    val interaction = remember { MutableInteractionSource() }
    val effectsSpec = MaterialTheme.motionScheme.fastEffectsSpec<Color>()
    val borderColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
        },
        animationSpec = effectsSpec,
        label = "option_row_border",
    )
    val containerColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        },
        animationSpec = effectsSpec,
        label = "option_row_bg",
    )
    val borderWidth by animateDpAsState(
        targetValue = if (selected) 2.dp else 1.dp,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "option_row_border_w",
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .pressScale(interaction)
            .clip(AppShapes.cardLarge)
            .border(width = borderWidth, color = borderColor, shape = AppShapes.cardLarge)
            .background(containerColor)
            .selectable(
                selected = selected,
                interactionSource = interaction,
                indication = null,
                role = Role.RadioButton,
                onClick = {
                    haptic(PixivHaptics.HapticCue.SELECT)
                    onSelect()
                },
            )
            .padding(horizontal = Spacing.md, vertical = Spacing.smPlus),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.smPlus),
    ) {
        if (icon != null) {
            AccentIconBadge(
                icon = icon,
                accent = accent,
                size = Sizes.s32,
                cornerRadius = 10.dp,
                iconSize = Sizes.s18,
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        SelectedCheckBadge(visible = selected)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SelectedCheckBadge(visible: Boolean) {
    AnimatedVisibility(
        visible = visible,
        enter = scaleIn(
            initialScale = 0.6f,
            animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        ) + fadeIn(MaterialTheme.motionScheme.fastEffectsSpec()),
        exit = scaleOut(
            targetScale = 0.6f,
            animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        ) + fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()),
    ) {
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(14.dp),
            )
        }
    }
}

/** 隔离全局长按菜单、屏蔽名单、收藏快照与 hero 边界，避免设置页进入向导时真实卡片被用户屏蔽/收藏态干扰。 */
@Composable
private fun IsolatedPreviewScope(content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalCardActionsHost provides null,
        LocalFavoriteState provides null,
        LocalHeroMorphEnabled provides false,
        content = content,
    )
}

@Composable
private fun RealThemeModePreview(illust: Illust) {
    CompositionLocalProvider(
        LocalIllustDisplayConfig provides IllustDisplayConfig(compactCard = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(Spacing.sm),
        ) {
            IllustCard(
                illust = illust,
                onClick = {},
                onToggleFavorite = {},
                onTagClick = {},
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RealDynamicColorPreview() {
    val segOptions = remember {
        listOf(
            0 to R.string.appearance_setup_sample_seg_recommend,
            1 to R.string.appearance_setup_sample_seg_follow,
        )
    }
    val tagScenery = stringResource(R.string.appearance_setup_sample_tag_scenery)
    val tagIllust = stringResource(R.string.appearance_setup_sample_tag_illust)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .padding(Spacing.sm),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        PillSegmentedRow(
            options = segOptions,
            selected = 0,
            onSelect = {},
            modifier = Modifier.fillMaxWidth(),
        )
        FollowPillButton(
            isFollowed = false,
            onClick = {},
            compact = true,
            modifier = Modifier.fillMaxWidth(),
        )
        FollowPillButton(
            isFollowed = true,
            onClick = {},
            compact = true,
            modifier = Modifier.fillMaxWidth(),
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(Spacing.xsPlus),
            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
        ) {
            TagChip(text = "#$tagScenery", onClick = null, compact = true)
            TagChip(text = "#$tagIllust", onClick = null, compact = true)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RealColorStylePreview() {
    val tagScenery = stringResource(R.string.appearance_setup_sample_tag_scenery)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .padding(Spacing.sm),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        SectionTitle(
            text = stringResource(R.string.appearance_setup_sample_stats_header),
            icon = Icons.Filled.Palette,
            accent = SettingAccentViolet,
        )
        Surface(
            shape = AppShapes.card,
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = Spacing.xs),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                StatMetricItem(
                    icon = Icons.Filled.Favorite,
                    value = "96",
                    label = stringResource(R.string.appearance_setup_sample_stat_likes),
                    accent = SettingAccentPink,
                    modifier = Modifier.weight(1f),
                )
                StatMetricItem(
                    icon = Icons.Filled.Visibility,
                    value = "42",
                    label = stringResource(R.string.appearance_setup_sample_stat_views),
                    accent = SettingAccentBlue,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(Spacing.xsPlus),
            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
        ) {
            CompactFilterChip(
                label = stringResource(R.string.appearance_setup_sample_tag_illust),
                selected = true,
                onClick = {},
                icon = Icons.Filled.Collections,
                accent = SettingAccentOrange,
            )
            TagChip(
                text = "#$tagScenery",
                onClick = null,
                compact = true,
                accent = SettingAccentTeal,
            )
        }
    }
}

@Composable
private fun BoxScope.RealBottomNavPreview(
    items: List<AdaptiveNavItem>,
    style: BottomNavBarStyle,
) {
    AdaptiveBottomBar(
        items = items,
        selectedRoute = PREVIEW_TAB_HOME,
        onSelect = {},
        style = style,
        applyWindowInsets = false,
        modifier = Modifier.align(Alignment.BottomCenter),
    )
}

@Composable
private fun RealIllustCardPreview(
    illust: Illust,
    compact: Boolean,
) {
    CompositionLocalProvider(
        LocalIllustDisplayConfig provides IllustDisplayConfig(compactCard = compact),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(Spacing.sm),
        ) {
            IllustCard(
                illust = illust,
                onClick = {},
                onToggleFavorite = {},
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

private const val PREVIEW_TAB_HOME = "preview_home"
private const val PREVIEW_TAB_WORKS = "preview_works"
private const val PREVIEW_TAB_NOVEL = "preview_novel"
private const val PREVIEW_TAB_FOLLOW = "preview_follow"
private const val PREVIEW_TAB_ME = "preview_me"

/** Coil 2 ResourceUriFetcher 要求的 `android.resource://<package>/<resId>` 数值资源 URI。 */
internal fun localDrawableResourceUri(packageName: String, @DrawableRes resId: Int): String =
    "android.resource://$packageName/$resId"

private fun Context.drawableUri(@DrawableRes resId: Int): String =
    localDrawableResourceUri(packageName, resId)

@Composable
private fun rememberThemeSampleIllust(): Illust {
    val context = LocalContext.current
    val title = stringResource(R.string.appearance_setup_sample_theme_title)
    val author = stringResource(R.string.appearance_setup_sample_theme_author)
    val tagScenery = stringResource(R.string.appearance_setup_sample_tag_scenery)
    val tagIllust = stringResource(R.string.appearance_setup_sample_tag_illust)
    val coverUri = remember(context) { context.drawableUri(R.drawable.preview_illust_dawn) }
    return remember(title, author, tagScenery, tagIllust, coverUri) {
        Illust(
            id = -101L,
            title = title,
            type = "illust",
            image_urls = ImageUrls(medium = coverUri, large = coverUri),
            user = User(id = -101L, name = author),
            tags = listOf(Tag(name = tagScenery), Tag(name = tagIllust)),
            page_count = 1,
            width = 400,
            height = 280,
            total_bookmarks = 860,
            is_bookmarked = false,
        )
    }
}

@Composable
private fun rememberCardSampleIllust(): Illust {
    val context = LocalContext.current
    val title = stringResource(R.string.appearance_setup_sample_card_title)
    val author = stringResource(R.string.appearance_setup_sample_card_author)
    val coverUri = remember(context) { context.drawableUri(R.drawable.preview_illust_starlight) }
    return remember(title, author, coverUri) {
        Illust(
            id = -102L,
            title = title,
            type = "illust",
            image_urls = ImageUrls(medium = coverUri, large = coverUri),
            user = User(id = -102L, name = author),
            page_count = 3,
            width = 400,
            height = 340,
            total_bookmarks = 1280,
            is_bookmarked = true,
        )
    }
}

@Composable
private fun rememberWaterfallSampleIllusts(): List<Illust> {
    val context = LocalContext.current
    val title1 = stringResource(R.string.appearance_setup_sample_theme_title)
    val author1 = stringResource(R.string.appearance_setup_sample_theme_author)
    val title2 = stringResource(R.string.appearance_setup_sample_card_title)
    val author2 = stringResource(R.string.appearance_setup_sample_card_author)
    val dawnUri = remember(context) { context.drawableUri(R.drawable.preview_illust_dawn) }
    val starUri = remember(context) { context.drawableUri(R.drawable.preview_illust_starlight) }
    return remember(title1, author1, title2, author2, dawnUri, starUri) {
        listOf(
            Illust(
                id = -201L,
                title = title2,
                type = "illust",
                image_urls = ImageUrls(medium = starUri, large = starUri),
                user = User(id = -201L, name = author2),
                page_count = 3,
                width = 320,
                height = 400,
                total_bookmarks = 1280,
                is_bookmarked = true,
            ),
            Illust(
                id = -202L,
                title = title1,
                type = "illust",
                image_urls = ImageUrls(medium = dawnUri, large = dawnUri),
                user = User(id = -202L, name = author1),
                page_count = 1,
                width = 400,
                height = 280,
                total_bookmarks = 860,
                is_bookmarked = false,
            ),
            Illust(
                id = -203L,
                title = title1,
                type = "illust",
                image_urls = ImageUrls(medium = dawnUri, large = dawnUri),
                user = User(id = -203L, name = author1),
                page_count = 2,
                width = 360,
                height = 320,
                total_bookmarks = 640,
                is_bookmarked = false,
            ),
            Illust(
                id = -204L,
                title = title2,
                type = "illust",
                image_urls = ImageUrls(medium = starUri, large = starUri),
                user = User(id = -204L, name = author2),
                page_count = 1,
                width = 340,
                height = 420,
                total_bookmarks = 1520,
                is_bookmarked = true,
            ),
            Illust(
                id = -205L,
                title = title2,
                type = "illust",
                image_urls = ImageUrls(medium = starUri, large = starUri),
                user = User(id = -205L, name = author2),
                page_count = 4,
                width = 380,
                height = 300,
                total_bookmarks = 920,
                is_bookmarked = false,
            ),
            Illust(
                id = -206L,
                title = title1,
                type = "illust",
                image_urls = ImageUrls(medium = dawnUri, large = dawnUri),
                user = User(id = -206L, name = author1),
                page_count = 1,
                width = 320,
                height = 380,
                total_bookmarks = 730,
                is_bookmarked = true,
            ),
        )
    }
}

@Composable
private fun rememberPreviewNavItems(): List<AdaptiveNavItem> {
    val home = stringResource(R.string.appearance_setup_tab_home)
    val works = stringResource(R.string.appearance_setup_tab_works)
    val novel = stringResource(R.string.appearance_setup_tab_novel)
    val follow = stringResource(R.string.appearance_setup_tab_follow)
    val me = stringResource(R.string.appearance_setup_tab_me)
    return remember(home, works, novel, follow, me) {
        listOf(
            AdaptiveNavItem(PREVIEW_TAB_HOME, home, Icons.Filled.Home, accent = SettingAccentBlue),
            AdaptiveNavItem(PREVIEW_TAB_WORKS, works, Icons.Filled.Collections, accent = SettingAccentViolet),
            AdaptiveNavItem(PREVIEW_TAB_NOVEL, novel, Icons.AutoMirrored.Filled.MenuBook, accent = SettingAccentTeal),
            AdaptiveNavItem(PREVIEW_TAB_FOLLOW, follow, Icons.Filled.Favorite, accent = SettingAccentPink),
            AdaptiveNavItem(PREVIEW_TAB_ME, me, Icons.Filled.Person, accent = SettingAccentGreen),
        )
    }
}
