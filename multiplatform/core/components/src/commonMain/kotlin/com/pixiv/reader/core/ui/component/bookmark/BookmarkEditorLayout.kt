package com.pixiv.reader.core.ui.component.bookmark

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.key
import com.pixiv.reader.core.interaction.BookmarkForm
import com.pixiv.reader.core.ui.component.input.ConfirmDialog
import com.pixiv.reader.core.ui.component.input.ConfirmDialogVariant
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.ui.component.input.PillSegmentedRow
import com.pixiv.reader.core.ui.component.input.PixivBottomSheet
import com.pixiv.reader.core.ui.component.input.PixivSheetHeader
import com.pixiv.reader.core.ui.component.input.PixivTextField
import com.pixiv.reader.core.ui.component.input.pressScale
import com.pixiv.reader.core.ui.component.list.isolateVerticalNestedScroll
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.SettingAccentPink
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

@Composable
fun BookmarkEditSheet(
    editor: BookmarkForm,
    saving: Boolean = false,
    onDismiss: () -> Unit = editor::close,
    onConfirm: () -> Unit,
) {
    val open by editor.isOpen.collectAsState()
    if (!open) return
    val state by editor.state.collectAsState()
    val allTags by editor.allTags.collectAsState()
    val tagsLoading by editor.tagsLoading.collectAsState()
    val failed by editor.loadFailed.collectAsState()
    if (failed) {
        ConfirmDialog(
            title = stringResource(Res.string.bookmark_edit_title),
            confirmText = stringResource(Res.string.detail_load_retry),
            onConfirm = editor::retry, onDismiss = onDismiss, variant = ConfirmDialogVariant.WARNING,
        )
        return
    }
    key(editor, state.opening) {
        BookmarkEditorLayout(
            visible = true, privateOnly = state.draft.privateOnly, savedTags = state.draft.tags,
            allTags = (allTags + state.draft.tags).distinct(),
            tagsLoading = tagsLoading || !state.ready, saving = saving || state.saving || !state.ready,
            onDismiss = onDismiss, onRestrictChange = editor::setRestrict, onToggleTag = editor::toggleTag,
            onCreateTag = editor::createTag, onConfirm = onConfirm,
        )
    }
}

/** 收藏编辑弹层（[visible] 为 false 时内部跳过组合，调用方可常驻挂载）。 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
fun BookmarkEditorLayout(
    visible: Boolean,
    privateOnly: Boolean,
    savedTags: List<String>,
    allTags: List<String?>,
    tagsLoading: Boolean,
    saving: Boolean,
    onDismiss: () -> Unit,
    onRestrictChange: (Boolean) -> Unit,
    onToggleTag: (String) -> Unit,
    onCreateTag: (String) -> Unit,
    onConfirm: () -> Unit,
    warningHint: String? = null,
) {
    if (!visible) return
    var newTagDraft by remember { mutableStateOf("") }
    val saveInteraction = remember { MutableInteractionSource() }
    PixivBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .padding(horizontal = Spacing.lgPlus)
                .padding(bottom = Spacing.lgPlus),
        ) {
            PixivSheetHeader(
                title = stringResource(Res.string.bookmark_edit_title),
                icon = Icons.Filled.Bookmark,
                accent = SettingAccentPink,
            )
            PillSegmentedRow(
                options = listOf(
                    false to Res.string.bookmark_restrict_public,
                    true to Res.string.bookmark_restrict_private,
                ),
                selected = privateOnly,
                onSelect = onRestrictChange,
                modifier = Modifier.fillMaxWidth().padding(top = Spacing.md),
            )
            if (tagsLoading) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = Spacing.lg),
                    horizontalArrangement = Arrangement.Center,
                ) {
                    LoadingIndicator(modifier = Modifier.width(48.dp))
                }
            } else if (allTags.isNotEmpty()) {
                // 标签较多或弹出软键盘时仅标签区独立滚动，保持顶部切换与底部输入/保存按钮始终可见
                val tagsScrollState = rememberScrollState()
                val tagsScrollIsolation = remember(tagsScrollState) {
                    isolateVerticalNestedScroll { tagsScrollState.maxValue > 0 }
                }
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .padding(top = Spacing.md)
                        .nestedScroll(tagsScrollIsolation)
                        .verticalScroll(tagsScrollState),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xsPlus),
                    verticalArrangement = Arrangement.spacedBy(Spacing.xsPlus),
                ) {
                    allTags.forEach { tag ->
                        val name = tag.orEmpty()
                        if (name.isBlank()) return@forEach
                        FilterChip(
                            selected = name in savedTags,
                            onClick = { onToggleTag(name) },
                            label = { Text("#$name") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            ),
                        )
                    }
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = Spacing.md),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PixivTextField(
                    value = newTagDraft,
                    onValueChange = { newTagDraft = it },
                    placeholder = stringResource(Res.string.bookmark_new_tag_hint),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            if (newTagDraft.isNotBlank()) {
                                onCreateTag(newTagDraft)
                                newTagDraft = ""
                            }
                        },
                    ),
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(Spacing.sm))
                FilledTonalButton(
                    enabled = newTagDraft.isNotBlank(),
                    shape = AppShapes.pill,
                    onClick = {
                        onCreateTag(newTagDraft)
                        newTagDraft = ""
                    },
                ) {
                    Text(stringResource(Res.string.bookmark_tag_add))
                }
            }
            if (!warningHint.isNullOrBlank()) {
                Text(
                    text = warningHint,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = Spacing.sm),
                )
            }
            Button(
                onClick = onConfirm,
                enabled = !saving,
                interactionSource = saveInteraction,
                shape = AppShapes.pill,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = Spacing.md)
                    .pressScale(saveInteraction),
            ) {
                if (saving) {
                    LoadingIndicator(
                        modifier = Modifier.width(24.dp),
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                } else {
                    Text(stringResource(Res.string.bookmark_save), fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
