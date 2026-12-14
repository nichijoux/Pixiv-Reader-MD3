package com.pixiv.reader.feature.user.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.network.translate.TranslationProvider
import com.pixiv.reader.core.network.translate.TranslationSettings
import com.pixiv.reader.core.network.translate.TranslationTargetLanguage
import com.pixiv.reader.core.network.translate.TranslationTestResult
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue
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
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.core.ui.theme.extendedColors
import com.pixiv.reader.feature.user.R
import kotlinx.coroutines.CancellationException

private const val DEFAULT_TEST_SAMPLE = "いつも応援ありがとうございます！新作イラストを投稿しました。"

private val LLM_PRESETS = listOf(
    Triple("OpenAI", "https://api.openai.com/v1", "gpt-4o-mini"),
    Triple("DeepSeek", "https://api.deepseek.com/v1", "deepseek-chat"),
    Triple("Gemini", "https://generativelanguage.googleapis.com/v1beta/openai", "gemini-2.5-flash"),
    Triple("OpenRouter", "https://openrouter.ai/api/v1", "google/gemini-2.5-flash"),
    Triple("Ollama", "http://127.0.0.1:11434/v1", "qwen2.5:7b"),
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MeTranslationSection(
    initial: TranslationSettings,
    onSave: (TranslationSettings) -> Unit,
    onTest: suspend (TranslationSettings, String) -> TranslationTestResult,
) {
    val haptic = rememberHapticCue()
    var saved by remember { mutableStateOf(initial) }
    var draft by remember { mutableStateOf(initial) }
    var feedback by remember { mutableStateOf<Pair<Int, Boolean>?>(null) } // messageRes to isError
    var sampleText by remember { mutableStateOf(DEFAULT_TEST_SAMPLE) }
    var testing by remember { mutableStateOf(false) }
    var testRunId by remember { mutableIntStateOf(0) }
    var testResult by remember { mutableStateOf<TranslationTestResult?>(null) }

    fun updateDraft(next: TranslationSettings) {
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
                        ConfigPanel {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(Spacing.xsPlus),
                                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                            ) {
                                LLM_PRESETS.forEach { (label, url, model) ->
                                    AssistChip(
                                        onClick = { updateDraft(draft.copy(llmBaseUrl = url, llmModel = model)) },
                                        label = { Text(label) },
                                    )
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
                            PixivTextField(
                                value = draft.llmModel,
                                onValueChange = { updateDraft(draft.copy(llmModel = it)) },
                                label = stringResource(R.string.translation_llm_model),
                                placeholder = TranslationSettings.DEFAULT_LLM_MODEL,
                                showClear = true,
                            )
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
                    val clean = draft.sanitized()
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
