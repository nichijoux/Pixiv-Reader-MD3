package com.pixiv.reader.feature.user.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Image
import androidx.compose.material3.MaterialTheme
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import com.pixiv.reader.core.common.format.IllustFileNameTemplate
import com.pixiv.reader.core.common.format.renderIllustAuthorFolder
import com.pixiv.reader.core.common.format.renderIllustFileName
import com.pixiv.reader.core.ui.component.input.PixivTextField
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

@Composable
fun IllustFileNameTemplateDialog(
    initialTemplate: String,
    folderByAuthor: Boolean,
    onSave: (String) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
    outputFolder: String = "Pictures/PixivReader",
) {
    var template by rememberSaveable { mutableStateOf(initialTemplate) }

    val sampleTitle = stringResource(Res.string.me_illust_file_name_preview_title)
    val sampleAuthor = stringResource(Res.string.me_file_name_preview_author)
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
        "$outputFolder/${renderIllustAuthorFolder(sampleAuthor, 9527L)}/$fileNamePreview"
    } else {
        "$outputFolder/$fileNamePreview"
    }

    FileNameTemplateSheet(
        titleRes = Res.string.me_illust_file_name_template,
        icon = Icons.Filled.Image,
        helpDescRes = Res.string.me_illust_file_name_placeholder_desc,
        tokens = IllustFileNameTemplate.ALL,
        onAppendToken = { template += it },
        onSave = { onSave(template) },
        onReset = onReset,
        onDismiss = onDismiss,
        inputContent = {
            PixivTextField(
                value = template,
                onValueChange = { template = it },
                placeholder = IllustFileNameTemplate.DEFAULT,
                showClear = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = Spacing.md),
            )
        },
        previewContent = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = Spacing.md),
                verticalArrangement = Arrangement.spacedBy(Spacing.xxs),
            ) {
                Text(
                    text = stringResource(Res.string.me_file_name_preview),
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
        },
    )
}
