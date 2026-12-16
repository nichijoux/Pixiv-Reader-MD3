package com.pixiv.reader.feature.user.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.Button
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.network.translate.LlmPreset
import com.pixiv.reader.core.network.translate.TranslationProvider
import com.pixiv.reader.core.network.translate.TranslationSettings
import com.pixiv.reader.core.network.translate.TranslationTargetLanguage
import com.pixiv.reader.core.network.translate.TranslationTestResult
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
import com.pixiv.reader.feature.user.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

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
internal fun MeTranslationSection(
    settings: TranslationSettings,
    draftState: MutableState<TranslationSettings>,
    onSave: (TranslationSettings) -> Unit,
    onSavePreset: (LlmPreset) -> Unit,
    onDeletePreset: (String) -> Unit,
    onFetchModels: suspend (baseUrl: String, apiKey: String) -> Result<List<String>>,
    onTest: suspend (TranslationSettings, String) -> TranslationTestResult,
) {
    val haptic = rememberHapticCue()
    val scope = rememberCoroutineScope()
    val savedPresets = settings.llmPresets
    var saved by remember { mutableStateOf(settings.copy(llmPresets = emptyList())) }
    var draft by draftState
    var feedback by remember { mutableStateOf<Pair<Int, Boolean>?>(null) }
    var sampleText by remember { mutableStateOf(DEFAULT_TEST_SAMPLE) }
    var testing by remember { mutableStateOf(false) }
    var testRunId by remember { mutableIntStateOf(0) }
    var testResult by remember { mutableStateOf<TranslationTestResult?>(null) }

    var presetMenuOpen by remember { mutableStateOf(false) }
    var showSavePresetDialog by remember { mutableStateOf(false) }
    var presetNameDraft by remember { mutableStateOf("") }

    var fetchingModels by remember { mutableStateOf(false) }
    var fetchedModels by remember { mutableStateOf<List<String>>(emptyList()) }
    var modelsError by remember { mutableStateOf<String?>(null) }
    var showModelPicker by remember { mutableStateOf(false) }

    fun updateDraft(next: TranslationSettings) {
        if (next.llmBaseUrl != draft.llmBaseUrl) {
            fetchedModels = emptyList()
            modelsError = null
        }
        draft = next
        feedback = null
        testResult = null
    }

    LaunchedEffect(testRunId) {
        if (testRunId == 0) return@LaunchedEffect
        testing = true
        feedback = null
        testResult = null
        try {
            testResult = onTest(draft, sampleText.trim().ifEmpty { DEFAULT_TEST_SAMPLE })
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            testResult = TranslationTestResult(errorMessage = e.message ?: e::class.java.simpleName)
        } finally {
            testing = false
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
            text = stringResource(R.string.translation_provider_section),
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
                    trailing = { RadioButton(selected = selected, onClick = onSelect) },
                    onClick = onSelect,
                )
                if (provider == TranslationProvider.LIBRE_TRANSLATE) {
                    AnimatedVisibility(visible = selected) {
                        ConfigPanel {
                            PixivTextField(
                                value = draft.libreEndpoint,
                                onValueChange = { updateDraft(draft.copy(libreEndpoint = it)) },
                                label = stringResource(R.string.translation_endpoint),
                                placeholder = TranslationSettings.DEFAULT_LIBRE_ENDPOINT,
                                showClear = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                            )
                            PixivTextField(
                                value = draft.libreApiKey,
                                onValueChange = { updateDraft(draft.copy(libreApiKey = it)) },
                                label = stringResource(R.string.translation_api_key_optional),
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

                        ConfigPanel {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                            ) {
                                PillSelectButton(
                                    label = activePresetLabel ?: stringResource(R.string.translation_preset_select),
                                    expanded = presetMenuOpen,
                                    onExpandedChange = { presetMenuOpen = it },
                                    active = activePresetLabel != null,
                                    accent = SettingAccentViolet,
                                    maxLabelWidth = 160.dp,
                                ) { dismiss ->
                                    if (savedPresets.isNotEmpty()) {
                                        PillSelectSectionHeader(stringResource(R.string.translation_preset_saved_group))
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
                                                        onClick = { onDeletePreset(preset.name) },
                                                        modifier = Modifier.size(Sizes.s32),
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Filled.DeleteOutline,
                                                            contentDescription = null,
                                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            modifier = Modifier.size(Sizes.s18),
                                                        )
                                                    }
                                                },
                                                onClick = {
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
                                    PillSelectSectionHeader(stringResource(R.string.translation_preset_builtin_group))
                                    BUILTIN_LLM_PRESETS.forEach { (label, url, model) ->
                                        PillSelectMenuItem(
                                            text = label,
                                            selected = matchedSaved == null && matchedBuiltin?.first == label,
                                            accent = SettingAccentViolet,
                                            onClick = {
                                                updateDraft(draft.copy(llmBaseUrl = url, llmModel = model))
                                                dismiss()
                                            },
                                        )
                                    }
                                }
                                Spacer(Modifier.weight(1f))
                                TextButton(
                                    onClick = {
                                        presetNameDraft = matchedSaved?.name ?: trimmedModel.ifEmpty { matchedBuiltin?.first.orEmpty() }
                                        showSavePresetDialog = true
                                    },
                                    enabled = trimmedUrl.isNotEmpty(),
                                    shape = AppShapes.pill,
                                ) {
                                    Icon(Icons.Filled.BookmarkAdd, contentDescription = null, modifier = Modifier.size(Sizes.s18))
                                    Spacer(Modifier.width(Spacing.xs))
                                    Text(stringResource(R.string.translation_preset_save))
                                }
                            }

                            PixivTextField(
                                value = draft.llmBaseUrl,
                                onValueChange = { updateDraft(draft.copy(llmBaseUrl = it)) },
                                label = stringResource(R.string.translation_endpoint),
                                placeholder = TranslationSettings.DEFAULT_LLM_BASE_URL,
                                showClear = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                            )
                            PixivTextField(
                                value = draft.llmApiKey,
                                onValueChange = { updateDraft(draft.copy(llmApiKey = it)) },
                                label = stringResource(R.string.translation_api_key_optional),
                                placeholder = "sk-...",
                                isPassword = true,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.Bottom,
                                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                            ) {
                                PixivTextField(
                                    value = draft.llmModel,
                                    onValueChange = { updateDraft(draft.copy(llmModel = it)) },
                                    label = stringResource(R.string.translation_llm_model),
                                    placeholder = TranslationSettings.DEFAULT_LLM_MODEL,
                                    showClear = true,
                                    modifier = Modifier.weight(1f),
                                )
                                OutlinedButton(
                                    onClick = {
                                        fetchingModels = true
                                        modelsError = null
                                        scope.launch {
                                            onFetchModels(draft.llmBaseUrl, draft.llmApiKey)
                                                .onSuccess { list ->
                                                    fetchedModels = list
                                                    showModelPicker = true
                                                }
                                                .onFailure { err ->
                                                    modelsError = err.message?.takeIf { it.isNotBlank() } ?: err::class.java.simpleName
                                                }
                                            fetchingModels = false
                                        }
                                    },
                                    enabled = !fetchingModels && trimmedUrl.isNotEmpty(),
                                    shape = AppShapes.card,
                                    contentPadding = PaddingValues(horizontal = Spacing.md, vertical = Spacing.sm),
                                    modifier = Modifier.height(46.dp),
                                ) {
                                    if (fetchingModels) {
                                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                    } else {
                                        Text(stringResource(R.string.translation_fetch_models), maxLines = 1)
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
                            PixivTextField(
                                value = draft.llmSystemPrompt,
                                onValueChange = { updateDraft(draft.copy(llmSystemPrompt = it)) },
                                label = stringResource(R.string.translation_llm_prompt),
                                placeholder = "{target_language}",
                                singleLine = false,
                                minLines = 2,
                                maxLines = 4,
                            )
                            Text(
                                text = stringResource(R.string.translation_llm_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        SectionSpacer()
        SectionTitle(
            text = stringResource(R.string.translation_target_label),
            icon = Icons.Filled.Language,
            accent = SettingAccentBlue,
        )
        MeGroupCard {
            var expanded by remember { mutableStateOf(false) }
            MeRow(
                icon = Icons.Filled.Language,
                title = stringResource(R.string.translation_target_label),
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
                                DropdownMenuItem(
                                    text = { Text(translationTargetLanguageLabel(lang)) },
                                    onClick = {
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
            text = stringResource(R.string.translation_test_action),
            icon = Icons.Filled.Speed,
            accent = SettingAccentGreen,
        )
        MeGroupCard {
            Column(
                modifier = Modifier.padding(Spacing.lg),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    PixivTextField(
                        value = sampleText,
                        onValueChange = { sampleText = it; testResult = null },
                        modifier = Modifier.weight(1f),
                        singleLine = false,
                        maxLines = 2,
                    )
                    OutlinedButton(
                        onClick = { testRunId += 1 },
                        enabled = !testing,
                        contentPadding = PaddingValues(horizontal = Spacing.md, vertical = Spacing.xs),
                    ) {
                        if (testing) {
                            CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(Spacing.xs))
                            Text(stringResource(R.string.network_testing))
                        } else {
                            Text(stringResource(R.string.translation_test_action))
                        }
                    }
                }
                testResult?.takeIf { !testing }?.let { res ->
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
                                        stringResource(R.string.translation_test_ok, res.latencyMs)
                                    } else {
                                        stringResource(R.string.translation_test_failed)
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

        Spacer(Modifier.height(Spacing.lg))

        feedback?.let { (msgRes, isError) ->
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = AppShapes.card,
                color = if (isError) MaterialTheme.colorScheme.errorContainer else MaterialTheme.extendedColors.success.copy(alpha = 0.12f),
            ) {
                Text(
                    text = stringResource(msgRes),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(Spacing.md),
                )
            }
            Spacer(Modifier.height(Spacing.sm))
        } ?: if (draft != saved) {
            Text(
                text = stringResource(R.string.network_unsaved_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = Spacing.xs, vertical = Spacing.xs),
            )
            Spacer(Modifier.height(Spacing.xs))
        } else {
            Unit
        }

        Button(
            onClick = {
                if (runCatching { onSave(draft) }.isSuccess) {
                    val clean = draft.sanitized().copy(llmPresets = emptyList())
                    saved = clean
                    draft = clean
                    haptic(PixivHaptics.HapticCue.SUCCESS)
                    feedback = R.string.network_saved to false
                } else {
                    feedback = R.string.translation_invalid to true
                }
            },
            modifier = Modifier.fillMaxWidth().height(48.dp),
        ) {
            Text(stringResource(R.string.network_save))
        }

        if (draft != TranslationSettings()) {
            TextButton(
                onClick = {
                    draft = TranslationSettings()
                    testResult = null
                    feedback = R.string.network_reset_done to false
                },
                modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = Spacing.xs),
            ) {
                Text(stringResource(R.string.network_reset))
            }
        }
    }

    if (showSavePresetDialog) {
        ConfirmDialog(
            title = stringResource(R.string.translation_preset_save),
            confirmText = stringResource(R.string.me_save),
            confirmEnabled = presetNameDraft.isNotBlank(),
            icon = Icons.Filled.BookmarkAdd,
            accent = SettingAccentViolet,
            variant = ConfirmDialogVariant.WARNING,
            onConfirm = {
                val ok = runCatching {
                    onSavePreset(
                        LlmPreset(
                            name = presetNameDraft,
                            baseUrl = draft.llmBaseUrl,
                            apiKey = draft.llmApiKey,
                            model = draft.llmModel,
                            systemPrompt = draft.llmSystemPrompt,
                        ),
                    )
                }.isSuccess
                if (ok) {
                    haptic(PixivHaptics.HapticCue.SUCCESS)
                    feedback = R.string.network_saved to false
                } else {
                    feedback = R.string.translation_invalid to true
                }
                showSavePresetDialog = false
            },
            onDismiss = { showSavePresetDialog = false },
            bodyContent = {
                PixivTextField(
                    value = presetNameDraft,
                    onValueChange = { presetNameDraft = it },
                    placeholder = stringResource(R.string.translation_preset_name_hint),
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
                    title = stringResource(R.string.translation_llm_model),
                    icon = Icons.Filled.AutoAwesome,
                    accent = SettingAccentViolet,
                )
                if (fetchedModels.size > 8) {
                    PixivTextField(
                        value = filter,
                        onValueChange = { filter = it },
                        placeholder = stringResource(R.string.downloads_search_action),
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(Sizes.s18)) },
                        showClear = true,
                        shape = AppShapes.pill,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp)) {
                    items(visibleModels, key = { it }) { modelId ->
                        val isCurrent = modelId == draft.llmModel.trim()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(AppShapes.card)
                                .clickable {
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

@Composable
private fun ConfigPanel(content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = Spacing.lg, end = Spacing.lg, bottom = Spacing.md),
        shape = AppShapes.card,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(Modifier.padding(Spacing.md), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            content()
        }
    }
}

private fun providerDescRes(provider: TranslationProvider): Int = when (provider) {
    TranslationProvider.GOOGLE -> R.string.translation_provider_google_desc
    TranslationProvider.MICROSOFT -> R.string.translation_provider_microsoft_desc
    TranslationProvider.MYMEMORY -> R.string.translation_provider_mymemory_desc
    TranslationProvider.LIBRE_TRANSLATE -> R.string.translation_provider_libre_desc
    TranslationProvider.CUSTOM_LLM -> R.string.translation_provider_llm_desc
}

@Composable
internal fun translationProviderLabel(provider: TranslationProvider): String = when (provider) {
    TranslationProvider.GOOGLE -> stringResource(R.string.translation_provider_google)
    TranslationProvider.MICROSOFT -> stringResource(R.string.translation_provider_microsoft)
    TranslationProvider.MYMEMORY -> "MyMemory"
    TranslationProvider.LIBRE_TRANSLATE -> "LibreTranslate"
    TranslationProvider.CUSTOM_LLM -> stringResource(R.string.translation_provider_llm)
}

@Composable
internal fun translationTargetLanguageLabel(target: TranslationTargetLanguage): String =
    target.nativeLabel.ifEmpty { stringResource(R.string.translation_target_auto) }

@Composable
internal fun translationSettingsSummary(settings: TranslationSettings): String {
    val provider = if (settings.providerEnum == TranslationProvider.CUSTOM_LLM && settings.llmModel.isNotBlank()) {
        "${translationProviderLabel(settings.providerEnum)} (${settings.llmModel.trim()})"
    } else {
        translationProviderLabel(settings.providerEnum)
    }
    return "$provider · ${translationTargetLanguageLabel(settings.targetLanguageEnum)}"
}
