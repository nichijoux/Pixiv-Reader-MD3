package com.pixiv.reader.feature.user.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.network.translate.LlmPreset
import com.pixiv.reader.core.network.translate.TranslationProvider
import com.pixiv.reader.core.network.translate.TranslationSettings
import com.pixiv.reader.core.network.translate.TranslationTargetLanguage
import com.pixiv.reader.core.network.translate.TranslationTestResult
import com.pixiv.reader.core.ui.UiStringId
import com.pixiv.reader.core.ui.component.feedback.EmptyBox
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue
import com.pixiv.reader.core.ui.component.input.ConfirmDialog
import com.pixiv.reader.core.ui.component.input.ConfirmDialogVariant
import com.pixiv.reader.core.ui.component.input.PillSelectButton
import com.pixiv.reader.core.ui.component.input.PillSelectMenuItem
import com.pixiv.reader.core.ui.component.input.PillSelectSectionHeader
import com.pixiv.reader.core.ui.component.input.PixivBottomSheet
import com.pixiv.reader.core.ui.component.input.PixivSheetHeader
import com.pixiv.reader.core.ui.component.input.PixivTextField
import com.pixiv.reader.core.ui.component.input.pressScale
import com.pixiv.reader.core.ui.component.layout.SectionSpacer
import com.pixiv.reader.core.ui.component.layout.SectionTitle
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.SettingAccentAmber
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.SettingAccentGreen
import com.pixiv.reader.core.ui.theme.SettingAccentOrange
import com.pixiv.reader.core.ui.theme.SettingAccentTeal
import com.pixiv.reader.core.ui.theme.SettingAccentViolet
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.core.ui.theme.extendedColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

private const val DEFAULT_TEST_SAMPLE = "いつも応援ありがとうございます！新作イラストを投稿しました。"

private val BUILTIN_LLM_PRESETS = listOf(
    Triple("OpenAI", "https://api.openai.com/v1", "gpt-4o-mini"),
    Triple("DeepSeek", "https://api.deepseek.com/v1", "deepseek-chat"),
    Triple("Gemini", "https://generativelanguage.googleapis.com/v1beta/openai", "gemini-2.5-flash"),
    Triple("OpenRouter", "https://openrouter.ai/api/v1", "google/gemini-2.5-flash"),
    Triple("Ollama", "http://127.0.0.1:11434/v1", "qwen2.5:7b"),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MeTranslationSection(
    settings: TranslationSettings,
    draft: TranslationSettings,
    onDraftChange: (TranslationSettings) -> Unit,
    onSave: suspend (TranslationSettings) -> Unit,
    onSavePreset: suspend (LlmPreset) -> Unit,
    onDeletePreset: suspend (String) -> Unit,
    onFetchModels: suspend (baseUrl: String, apiKey: String) -> Result<List<String>>,
    onTest: suspend (TranslationSettings, String) -> TranslationTestResult,
) {
    val haptic = rememberHapticCue()
    val savedPresets = settings.llmPresets
    val saved = remember(settings) { settings.form() }
    var feedback by remember { mutableStateOf<MeDraftFeedback?>(null) }
    var sampleText by remember { mutableStateOf(DEFAULT_TEST_SAMPLE) }
    var testRequest by remember { mutableStateOf<Any?>(null) }
    val testing = testRequest != null
    var testResult by remember { mutableStateOf<TranslationTestResult?>(null) }

    var presetMenuOpen by remember { mutableStateOf(false) }
    var showSavePresetDialog by remember { mutableStateOf(false) }
    var pendingDeletePreset by remember { mutableStateOf<String?>(null) }
    var presetNameDraft by remember { mutableStateOf("") }
    var showLlmAdvanced by remember { mutableStateOf(draft.llmSystemPrompt.isNotBlank()) }

    var modelRequest by remember { mutableStateOf<Any?>(null) }
    val fetchingModels = modelRequest != null
    var fetchedModels by remember { mutableStateOf<List<String>>(emptyList()) }
    var modelsError by remember { mutableStateOf<String?>(null) }
    var showModelPicker by remember { mutableStateOf(false) }

    val scope = rememberCoroutineScope()
    var writing by remember { mutableStateOf(false) }
    fun persist(success: UiStringId?, failure: UiStringId, operation: suspend () -> Unit) {
        if (writing) return
        writing = true
        scope.launch {
            try {
                operation()
                if (success != null) {
                    haptic(PixivHaptics.HapticCue.SUCCESS)
                    feedback = MeDraftFeedback(success, MeDraftFeedbackKind.SUCCESS)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                haptic(PixivHaptics.HapticCue.REJECT)
                feedback = MeDraftFeedback(failure, MeDraftFeedbackKind.ERROR)
            } finally {
                writing = false
            }
        }
    }

    fun updateDraft(next: TranslationSettings) {
        testRequest = null
        if (next.llmBaseUrl != draft.llmBaseUrl || next.llmApiKey != draft.llmApiKey || next.provider != draft.provider) {
            modelRequest = null
            showModelPicker = false
            fetchedModels = emptyList()
            modelsError = null
        }
        onDraftChange(next)
        feedback = null
        testResult = null
    }

    LaunchedEffect(testRequest) {
        val request = testRequest ?: return@LaunchedEffect
        feedback = null
        testResult = null
        try {
            val result = onTest(draft, sampleText.trim().ifEmpty { DEFAULT_TEST_SAMPLE })
            currentCoroutineContext().ensureActive()
            if (testRequest === request) testResult = result
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (testRequest === request) {
                testResult = TranslationTestResult(errorMessage = e.message ?: e::class.simpleName.orEmpty())
            }
        } finally {
            if (testRequest === request) testRequest = null
        }
    }

    LaunchedEffect(modelRequest) {
        val request = modelRequest ?: return@LaunchedEffect
        modelsError = null
        try {
            val models = onFetchModels(draft.llmBaseUrl, draft.llmApiKey).getOrThrow()
            currentCoroutineContext().ensureActive()
            if (modelRequest === request) {
                fetchedModels = models
                showModelPicker = true
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (modelRequest === request) {
                haptic(PixivHaptics.HapticCue.REJECT)
                modelsError = e.message?.takeIf { it.isNotBlank() } ?: e::class.simpleName.orEmpty()
            }
        } finally {
            if (modelRequest === request) modelRequest = null
        }
    }

    val providers = listOf(
        Triple(TranslationProvider.GOOGLE, Icons.Filled.Translate, SettingAccentBlue),
        Triple(TranslationProvider.MICROSOFT, Icons.Filled.Public, SettingAccentTeal),
        Triple(TranslationProvider.MYMEMORY, Icons.Filled.Cloud, SettingAccentGreen),
        Triple(TranslationProvider.LIBRE_TRANSLATE, Icons.Filled.Dns, SettingAccentOrange),
        Triple(TranslationProvider.CUSTOM_LLM, Icons.Filled.AutoAwesome, SettingAccentViolet),
    )

    Column(modifier = Modifier.fillMaxWidth()) {
        SectionTitle(
            text = stringResource(Res.string.translation_provider_section),
            icon = Icons.Filled.Translate,
            accent = SettingAccentAmber,
        )
        MeGroupCard {
            providers.forEach { (provider, icon, accent) ->
                val selected = draft.providerEnum == provider
                val onSelect = { updateDraft(draft.copy(provider = provider.id)) }
                MeRow(
                    icon = icon,
                    title = translationProviderLabel(provider),
                    subtitle = stringResource(providerDescRes(provider)),
                    accent = accent,
                    trailing = { RadioButton(selected = selected, onClick = null) },
                    onClick = onSelect,
                )
                if (provider == TranslationProvider.LIBRE_TRANSLATE) {
                    AnimatedVisibility(visible = selected) {
                        MeConfigPanel {
                            PixivTextField(
                                value = draft.libreEndpoint,
                                onValueChange = { updateDraft(draft.copy(libreEndpoint = it)) },
                                label = stringResource(Res.string.translation_endpoint),
                                placeholder = TranslationSettings.DEFAULT_LIBRE_ENDPOINT,
                                showClear = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                            )
                            PixivTextField(
                                value = draft.libreApiKey,
                                onValueChange = { updateDraft(draft.copy(libreApiKey = it)) },
                                label = stringResource(Res.string.translation_api_key_optional),
                                isPassword = true,
                            )
                        }
                    }
                } else if (provider == TranslationProvider.CUSTOM_LLM) {
                    AnimatedVisibility(visible = selected) {
                        val trimmedUrl = draft.llmBaseUrl.trim()
                        val trimmedModel = draft.llmModel.trim()
                        val matchedSaved = savedPresets.firstOrNull {
                            it.baseUrl.equals(trimmedUrl, ignoreCase = true) && it.model == trimmedModel
                        }
                        val matchedBuiltin = BUILTIN_LLM_PRESETS.firstOrNull {
                            it.second.equals(trimmedUrl, ignoreCase = true)
                        }
                        val activePresetLabel = matchedSaved?.name ?: matchedBuiltin?.first

                        MeConfigPanel {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                            ) {
                                PillSelectButton(
                                    label = activePresetLabel ?: stringResource(Res.string.translation_preset_select),
                                    expanded = presetMenuOpen,
                                    onExpandedChange = { presetMenuOpen = it },
                                    active = activePresetLabel != null,
                                    accent = SettingAccentViolet,
                                    maxLabelWidth = 160.dp,
                                ) { dismiss ->
                                    if (savedPresets.isNotEmpty()) {
                                        PillSelectSectionHeader(stringResource(Res.string.translation_preset_saved_group))
                                        savedPresets.forEach { preset ->
                                            val isMatch = preset == matchedSaved
                                            DropdownMenuItem(
                                                text = {
                                                    Column {
                                                        Text(
                                                            text = preset.name,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                            fontWeight = if (isMatch) FontWeight.SemiBold else FontWeight.Normal,
                                                            color = if (isMatch) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                                        )
                                                        if (preset.model.isNotBlank()) {
                                                            Text(
                                                                text = preset.model,
                                                                style = MaterialTheme.typography.labelSmall,
                                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis,
                                                            )
                                                        }
                                                    }
                                                },
                                                trailingIcon = {
                                                    IconButton(
                                                        onClick = {
                                                            haptic(PixivHaptics.HapticCue.SELECT)
                                                            dismiss()
                                                            pendingDeletePreset = preset.name
                                                        },
                                                        modifier = Modifier.size(Sizes.s32),
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Filled.DeleteOutline,
                                                            contentDescription = stringResource(Res.string.common_delete),
                                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            modifier = Modifier.size(Sizes.s18),
                                                        )
                                                    }
                                                },
                                                onClick = {
                                                    haptic(PixivHaptics.HapticCue.SELECT)
                                                    updateDraft(
                                                        draft.copy(
                                                            llmBaseUrl = preset.baseUrl,
                                                            llmApiKey = preset.apiKey,
                                                            llmModel = preset.model,
                                                            llmSystemPrompt = preset.systemPrompt,
                                                        ),
                                                    )
                                                    dismiss()
                                                },
                                            )
                                        }
                                        HorizontalDivider(
                                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                                            modifier = Modifier.padding(vertical = Spacing.xs),
                                        )
                                    }
                                    PillSelectSectionHeader(stringResource(Res.string.translation_preset_builtin_group))
                                    BUILTIN_LLM_PRESETS.forEach { (label, url, model) ->
                                        PillSelectMenuItem(
                                            text = label,
                                            selected = matchedSaved == null && matchedBuiltin?.first == label,
                                            accent = SettingAccentViolet,
                                            onClick = {
                                                haptic(PixivHaptics.HapticCue.SELECT)
                                                // 内置预设不包含密钥，切换服务时不要沿用原服务的凭据。
                                                updateDraft(
                                                    draft.copy(
                                                        llmBaseUrl = url,
                                                        llmApiKey = if (trimmedUrl == url) draft.llmApiKey else "",
                                                        llmModel = model,
                                                    ),
                                                )
                                                dismiss()
                                            },
                                        )
                                    }
                                }
                                Spacer(Modifier.weight(1f))
                                TextButton(
                                    onClick = {
                                        haptic(PixivHaptics.HapticCue.SELECT)
                                        presetNameDraft = matchedSaved?.name ?: trimmedModel.ifEmpty { matchedBuiltin?.first.orEmpty() }
                                        showSavePresetDialog = true
                                    },
                                    enabled = trimmedUrl.isNotEmpty(),
                                    shape = AppShapes.pill,
                                ) {
                                    Icon(Icons.Filled.BookmarkAdd, contentDescription = null, modifier = Modifier.size(Sizes.s18))
                                    Spacer(Modifier.width(Spacing.xs))
                                    Text(stringResource(Res.string.translation_preset_save))
                                }
                            }

                            PixivTextField(
                                value = draft.llmBaseUrl,
                                onValueChange = { updateDraft(draft.copy(llmBaseUrl = it)) },
                                label = stringResource(Res.string.translation_endpoint),
                                placeholder = TranslationSettings.DEFAULT_LLM_BASE_URL,
                                showClear = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                            )
                            PixivTextField(
                                value = draft.llmApiKey,
                                onValueChange = { updateDraft(draft.copy(llmApiKey = it)) },
                                label = stringResource(Res.string.translation_api_key_optional),
                                placeholder = "sk-...",
                                isPassword = true,
                            )
                            val fetchInteraction = remember { MutableInteractionSource() }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.Bottom,
                                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                            ) {
                                PixivTextField(
                                    value = draft.llmModel,
                                    onValueChange = { updateDraft(draft.copy(llmModel = it)) },
                                    label = stringResource(Res.string.translation_llm_model),
                                    placeholder = TranslationSettings.DEFAULT_LLM_MODEL,
                                    showClear = true,
                                    modifier = Modifier.weight(1f),
                                )
                                OutlinedButton(
                                    onClick = {
                                        haptic(PixivHaptics.HapticCue.SELECT)
                                        modelRequest = Any()
                                    },
                                    enabled = !fetchingModels && trimmedUrl.isNotEmpty(),
                                    interactionSource = fetchInteraction,
                                    shape = AppShapes.pill,
                                    contentPadding = PaddingValues(horizontal = Spacing.md, vertical = Spacing.sm),
                                    modifier = Modifier
                                        .height(46.dp)
                                        .pressScale(fetchInteraction),
                                ) {
                                    if (fetchingModels) {
                                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                    } else {
                                        Text(stringResource(Res.string.translation_fetch_models), maxLines = 1)
                                    }
                                }
                            }
                            modelsError?.let { err ->
                                Text(
                                    text = err,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                            // 进阶系统提示词与 URL 补全说明默认折叠，降低主表单认知负荷
                            val advRotation by animateFloatAsState(
                                targetValue = if (showLlmAdvanced) 180f else 0f,
                                animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
                                label = "llmAdvArrow",
                            )
                            val advInteraction = remember { MutableInteractionSource() }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .pressScale(advInteraction)
                                    .clip(AppShapes.card)
                                    .clickable(
                                        interactionSource = advInteraction,
                                        indication = LocalIndication.current,
                                    ) {
                                        haptic(PixivHaptics.HapticCue.SELECT)
                                        showLlmAdvanced = !showLlmAdvanced
                                    }
                                    .padding(vertical = Spacing.xs, horizontal = Spacing.xxs),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = stringResource(Res.string.translation_llm_advanced),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Icon(
                                    imageVector = Icons.Filled.ExpandMore,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier
                                        .size(Sizes.s18)
                                        .rotate(advRotation),
                                )
                            }
                            val advMotion = MaterialTheme.motionScheme
                            AnimatedVisibility(
                                visible = showLlmAdvanced,
                                enter = expandVertically(advMotion.fastSpatialSpec()) + fadeIn(advMotion.fastEffectsSpec()),
                                exit = shrinkVertically(advMotion.fastSpatialSpec()) + fadeOut(advMotion.fastEffectsSpec()),
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                                    PixivTextField(
                                        value = draft.llmSystemPrompt,
                                        onValueChange = { updateDraft(draft.copy(llmSystemPrompt = it)) },
                                        label = stringResource(Res.string.translation_llm_prompt),
                                        placeholder = "{target_language}",
                                        singleLine = false,
                                        minLines = 2,
                                        maxLines = 4,
                                    )
                                    Text(
                                        text = stringResource(Res.string.translation_llm_hint),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        SectionSpacer()
        SectionTitle(
            text = stringResource(Res.string.translation_target_label),
            icon = Icons.Filled.Language,
            accent = SettingAccentBlue,
        )
        MeGroupCard {
            var expanded by remember { mutableStateOf(false) }
            MeRow(
                icon = Icons.Filled.Language,
                title = stringResource(Res.string.translation_target_label),
                accent = SettingAccentBlue,
                trailing = {
                    Box {
                        MeValueTrailing(translationTargetLanguageLabel(draft.targetLanguageEnum))
                        DropdownMenu(
                            expanded = expanded,
                            onDismissRequest = { expanded = false },
                            shape = AppShapes.large,
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        ) {
                            TranslationTargetLanguage.entries.forEach { lang ->
                                val isCurrent = lang == draft.targetLanguageEnum
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = translationTargetLanguageLabel(lang),
                                            fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                                            color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                        )
                                    },
                                    trailingIcon = if (isCurrent) {
                                        {
                                            Icon(
                                                imageVector = Icons.Filled.Check,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(Sizes.s18),
                                            )
                                        }
                                    } else {
                                        null
                                    },
                                    onClick = {
                                        haptic(PixivHaptics.HapticCue.SELECT)
                                        updateDraft(draft.copy(targetLanguage = lang.code))
                                        expanded = false
                                    },
                                )
                            }
                        }
                    }
                },
                onClick = { expanded = true },
            )
        }

        SectionSpacer()
        SectionTitle(
            text = stringResource(Res.string.translation_test_action),
            icon = Icons.Filled.Speed,
            accent = SettingAccentGreen,
        )
        MeGroupCard {
            val motion = MaterialTheme.motionScheme
            val testInteraction = remember { MutableInteractionSource() }
            Column(
                modifier = Modifier
                    .animateContentSize(motion.fastSpatialSpec())
                    .padding(Spacing.lg),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    PixivTextField(
                        value = sampleText,
                        onValueChange = {
                            sampleText = it
                            testRequest = null
                            testResult = null
                        },
                        modifier = Modifier.weight(1f),
                        singleLine = false,
                        maxLines = 2,
                    )
                    OutlinedButton(
                        onClick = {
                            haptic(PixivHaptics.HapticCue.SELECT)
                            testRequest = Any()
                        },
                        enabled = !testing,
                        interactionSource = testInteraction,
                        shape = AppShapes.pill,
                        contentPadding = PaddingValues(horizontal = Spacing.md, vertical = Spacing.xs),
                        modifier = Modifier.pressScale(testInteraction),
                    ) {
                        if (testing) {
                            CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(Spacing.xs))
                            Text(stringResource(Res.string.network_testing))
                        } else {
                            Text(stringResource(Res.string.translation_test_action))
                        }
                    }
                }
                AnimatedVisibility(
                    visible = testResult != null && !testing,
                    enter = expandVertically(motion.fastSpatialSpec()) + fadeIn(motion.fastEffectsSpec()),
                    exit = shrinkVertically(motion.fastSpatialSpec()) + fadeOut(motion.fastEffectsSpec()),
                ) {
                    testResult?.let { res ->
                        val tone = if (res.isSuccess) MaterialTheme.extendedColors.success else MaterialTheme.colorScheme.error
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = AppShapes.card,
                            color = tone.copy(alpha = 0.12f),
                        ) {
                            Column(Modifier.padding(Spacing.md), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                                ) {
                                    Icon(
                                        imageVector = if (res.isSuccess) Icons.Filled.CheckCircle else Icons.Filled.Error,
                                        contentDescription = null,
                                        tint = tone,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Text(
                                        text = if (res.isSuccess) {
                                            stringResource(Res.string.translation_test_ok, res.latencyMs)
                                        } else {
                                            stringResource(Res.string.translation_test_failed)
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = tone,
                                    )
                                }
                                Text(
                                    text = res.translatedText ?: res.errorMessage.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(Spacing.lg))

        MeDraftActionBar(
            hasUnsavedChanges = draft.changedFrom(saved) && !writing,
            showReset = draft != TranslationSettings(),
            feedback = feedback,
            onSave = {
                persist(Res.string.network_saved, Res.string.translation_invalid) { onSave(draft) }
            },
            onReset = {
                val defaults = TranslationSettings()
                updateDraft(defaults)
                if (saved != defaults) feedback = MeDraftFeedback(Res.string.network_reset_done, MeDraftFeedbackKind.INFO)
            },
        )
    }

    pendingDeletePreset?.let { presetName ->
        ConfirmDialog(
            title = stringResource(Res.string.translation_preset_delete_confirm_title, presetName),
            confirmText = stringResource(Res.string.common_delete),
            variant = ConfirmDialogVariant.DANGER,
            onConfirm = {
                persist(null, Res.string.translation_preset_delete_failed) { onDeletePreset(presetName) }
                pendingDeletePreset = null
            },
            onDismiss = { pendingDeletePreset = null },
        )
    }

    if (showSavePresetDialog) {
        ConfirmDialog(
            title = stringResource(Res.string.translation_preset_save),
            confirmText = stringResource(Res.string.me_save),
            confirmEnabled = presetNameDraft.isNotBlank(),
            icon = Icons.Filled.BookmarkAdd,
            accent = SettingAccentViolet,
            variant = ConfirmDialogVariant.NEUTRAL,
            onConfirm = {
                val preset = LlmPreset(
                    name = presetNameDraft,
                    baseUrl = draft.llmBaseUrl,
                    apiKey = draft.llmApiKey,
                    model = draft.llmModel,
                    systemPrompt = draft.llmSystemPrompt,
                )
                persist(Res.string.translation_preset_saved, Res.string.translation_invalid) { onSavePreset(preset) }
                showSavePresetDialog = false
            },
            onDismiss = { showSavePresetDialog = false },
            bodyContent = {
                PixivTextField(
                    value = presetNameDraft,
                    onValueChange = { presetNameDraft = it },
                    placeholder = stringResource(Res.string.translation_preset_name_hint),
                    showClear = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
        )
    }

    if (showModelPicker) {
        var filter by remember { mutableStateOf("") }
        val visibleModels = remember(fetchedModels, filter) {
            val q = filter.trim()
            if (q.isEmpty()) fetchedModels else fetchedModels.filter { it.contains(q, ignoreCase = true) }
        }
        PixivBottomSheet(onDismissRequest = { showModelPicker = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.lgPlus)
                    .padding(bottom = Spacing.lgPlus),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                PixivSheetHeader(
                    title = stringResource(Res.string.translation_llm_model),
                    icon = Icons.Filled.AutoAwesome,
                    accent = SettingAccentViolet,
                )
                if (fetchedModels.size > 8) {
                    PixivTextField(
                        value = filter,
                        onValueChange = { filter = it },
                        placeholder = stringResource(Res.string.downloads_search_action),
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(Sizes.s18)) },
                        showClear = true,
                        shape = AppShapes.pill,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (visibleModels.isEmpty()) {
                    EmptyBox(
                        text = stringResource(Res.string.translation_models_empty),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = Spacing.xl),
                    )
                } else {
                    LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp)) {
                        items(visibleModels, key = { it }) { modelId ->
                            val isCurrent = modelId == draft.llmModel.trim()
                            val rowInteraction = remember { MutableInteractionSource() }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .pressScale(rowInteraction)
                                    .clip(AppShapes.card)
                                    .clickable(
                                        interactionSource = rowInteraction,
                                        indication = LocalIndication.current,
                                    ) {
                                        haptic(PixivHaptics.HapticCue.SELECT)
                                        updateDraft(draft.copy(llmModel = modelId))
                                        showModelPicker = false
                                    }
                                    .padding(horizontal = Spacing.md, vertical = Spacing.md),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = modelId,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f),
                                )
                                if (isCurrent) {
                                    Icon(
                                        imageVector = Icons.Filled.Check,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(Sizes.s18),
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

private fun providerDescRes(provider: TranslationProvider): UiStringId = when (provider) {
    TranslationProvider.GOOGLE -> Res.string.translation_provider_google_desc
    TranslationProvider.MICROSOFT -> Res.string.translation_provider_microsoft_desc
    TranslationProvider.MYMEMORY -> Res.string.translation_provider_mymemory_desc
    TranslationProvider.LIBRE_TRANSLATE -> Res.string.translation_provider_libre_desc
    TranslationProvider.CUSTOM_LLM -> Res.string.translation_provider_llm_desc
}

@Composable
internal fun translationProviderLabel(provider: TranslationProvider): String = when (provider) {
    TranslationProvider.GOOGLE -> stringResource(Res.string.translation_provider_google)
    TranslationProvider.MICROSOFT -> stringResource(Res.string.translation_provider_microsoft)
    TranslationProvider.MYMEMORY -> "MyMemory"
    TranslationProvider.LIBRE_TRANSLATE -> "LibreTranslate"
    TranslationProvider.CUSTOM_LLM -> stringResource(Res.string.translation_provider_llm)
}

@Composable
internal fun translationTargetLanguageLabel(target: TranslationTargetLanguage): String =
    target.nativeLabel.ifEmpty { stringResource(Res.string.translation_target_auto) }

@Composable
fun translationSettingsSummary(settings: TranslationSettings): String {
    val provider = if (settings.providerEnum == TranslationProvider.CUSTOM_LLM && settings.llmModel.isNotBlank()) {
        "${translationProviderLabel(settings.providerEnum)} (${settings.llmModel.trim()})"
    } else {
        translationProviderLabel(settings.providerEnum)
    }
    return "$provider · ${translationTargetLanguageLabel(settings.targetLanguageEnum)}"
}
