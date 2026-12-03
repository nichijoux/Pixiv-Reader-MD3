package com.pixiv.reader.feature.user.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.SuggestionChipDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.pixiv.reader.core.common.format.IllustFileNameTemplate
import com.pixiv.reader.core.common.format.renderIllustAuthorFolder
import com.pixiv.reader.core.common.format.renderIllustFileName
import com.pixiv.reader.core.ui.component.input.PixivBottomSheet
import com.pixiv.reader.core.ui.component.input.PixivSheetHeader
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.SettingAccentOrange
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.feature.user.R

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun IllustFileNameTemplateDialog(
    initialTemplate: String,
    folderByAuthor: Boolean,
    onSave: (String) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    var template by rememberSaveable { mutableStateOf(initialTemplate) }
    var showHelp by rememberSaveable { mutableStateOf(false) }

    val sampleTitle = stringResource(R.string.me_illust_file_name_preview_title)
    val sampleAuthor = stringResource(R.string.me_file_name_preview_author)
    val fileNamePreview = renderIllustFileName(
        template = template,
        title = sampleTitle,
        author = sampleAuthor,
        authorId = 9527L,
        id = 12345678L,
        pageIndex = 0,
        pageCount = 2,
        publishDate = "2026-05-01",
        favoriteCount = 8888,
        extension = "png",
    )
    val previewPath = if (folderByAuthor) {
        "Pictures/PixivReader/${renderIllustAuthorFolder(sampleAuthor, 9527L)}/$fileNamePreview"
    } else {
        "Pictures/PixivReader/$fileNamePreview"
    }

    PixivBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.lgPlus)
                .padding(bottom = Spacing.lgPlus),
        ) {
            PixivSheetHeader(
                title = stringResource(R.string.me_illust_file_name_template),
                icon = Icons.Filled.Image,
                accent = SettingAccentOrange,
            )
            OutlinedTextField(
                value = template,
                onValueChange = { template = it },
                singleLine = true,
                shape = AppShapes.card,
                placeholder = { Text(IllustFileNameTemplate.DEFAULT) },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = Spacing.md),
            )
            Row(
                modifier = Modifier
                    .padding(top = Spacing.sm)
                    .clickable { showHelp = !showHelp },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                Icon(
                    imageVector = if (showHelp) Icons.Filled.ExpandLess else Icons.Outlined.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(Sizes.s16),
                )
                Text(
                    text = stringResource(R.string.me_file_name_help_toggle),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            AnimatedVisibility(visible = showHelp) {
                Text(
                    text = stringResource(R.string.me_illust_file_name_placeholder_desc),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = Spacing.xs),
                )
            }
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = Spacing.sm),
                horizontalArrangement = Arrangement.spacedBy(Spacing.xsPlus),
            ) {
                IllustFileNameTemplate.ALL.forEach { token ->
                    SuggestionChip(
                        onClick = { template += token },
                        label = { Text(token) },
                        shape = AppShapes.pill,
                        colors = SuggestionChipDefaults.suggestionChipColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            labelColor = MaterialTheme.colorScheme.primary,
                        ),
                    )
                }
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = Spacing.md),
                verticalArrangement = Arrangement.spacedBy(Spacing.xxs),
            ) {
                Text(
                    text = stringResource(R.string.me_file_name_preview),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = previewPath,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = Spacing.lg),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(onClick = onReset, shape = AppShapes.pill) {
                    Text(stringResource(R.string.me_reset_default))
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onDismiss, shape = AppShapes.pill) {
                    Text(
                        text = stringResource(R.string.me_cancel),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Button(onClick = { onSave(template) }, shape = AppShapes.pill) {
                    Text(
                        text = stringResource(R.string.me_save),
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}
