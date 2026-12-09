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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.api.PixivConstants
import com.pixiv.api.model.BookmarkTag
import com.pixiv.reader.core.network.favorite.BookmarkEditor
import com.pixiv.reader.core.ui.R
import com.pixiv.reader.core.ui.component.input.PillSegmentedRow
import com.pixiv.reader.core.ui.component.input.PixivBottomSheet
import com.pixiv.reader.core.ui.component.input.PixivSheetHeader
import com.pixiv.reader.core.ui.component.input.pressScale
import com.pixiv.reader.core.ui.component.list.isolateVerticalNestedScroll
import com.pixiv.reader.core.ui.theme.AppShapes
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import com.pixiv.reader.core.ui.theme.SettingAccentPink
import com.pixiv.reader.core.ui.theme.Spacing

/** 直接绑定 [BookmarkEditor] 的便捷重载，省去调用方重复采集 6 条流与转发回调。 */
@Composable
fun BookmarkEditSheet(
    editor: BookmarkEditor,
    saving: Boolean,
    onConfirm: () -> Unit,
) {
    val open by editor.isOpen.collectAsStateWithLifecycle()
    val restrict by editor.restrict.collectAsStateWithLifecycle()
    val savedTags by editor.savedTags.collectAsStateWithLifecycle()
    val allTags by editor.allTags.collectAsStateWithLifecycle()
    val tagsLoading by editor.tagsLoading.collectAsStateWithLifecycle()
    BookmarkEditSheet(
        visible = open,
        restrict = restrict,
        savedTags = savedTags,
        allTags = allTags,
        tagsLoading = tagsLoading,
        saving = saving,
        onDismiss = editor::close,
        onRestrictChange = editor::setRestrict,
        onToggleTag = editor::toggleTag,
        onCreateTag = editor::createTag,
        onConfirm = onConfirm,
    )
}

/** 收藏编辑弹层（[visible] 为 false 时内部跳过组合，调用方可常驻挂载）。 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
fun BookmarkEditSheet(
    visible: Boolean,
    restrict: String,
    savedTags: List<String>,
    allTags: List<BookmarkTag>,
    tagsLoading: Boolean,
    saving: Boolean,
    onDismiss: () -> Unit,
    onRestrictChange: (String) -> Unit,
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
                title = stringResource(R.string.bookmark_edit_title),
                icon = Icons.Filled.Bookmark,
                accent = SettingAccentPink,
            )
            PillSegmentedRow(
                options = listOf(
                    PixivConstants.RESTRICT_PUBLIC to R.string.bookmark_restrict_public,
                    PixivConstants.RESTRICT_PRIVATE to R.string.bookmark_restrict_private,
                ),
                selected = restrict,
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
                        val name = tag.name.orEmpty()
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
                OutlinedTextField(
                    value = newTagDraft,
                    onValueChange = { newTagDraft = it },
                    placeholder = { Text(stringResource(R.string.bookmark_new_tag_hint)) },
                    singleLine = true,
                    shape = AppShapes.card,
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
                    Text(stringResource(R.string.bookmark_tag_add))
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
                    Text(stringResource(R.string.bookmark_save), fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
