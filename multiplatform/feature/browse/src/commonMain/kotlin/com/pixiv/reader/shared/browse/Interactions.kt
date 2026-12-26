package com.pixiv.reader.shared.browse

import com.pixiv.reader.core.ui.component.actions.LocalFeedFilter
import com.pixiv.reader.core.network.download.UgoiraExportFormat
import com.pixiv.reader.feature.novel.ui.ChapterPicker
import com.pixiv.reader.feature.novel.ui.PartialChapter
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.pixiv.reader.core.ui.component.input.ConfirmDialog
import com.pixiv.reader.core.ui.component.input.ConfirmDialogVariant
import com.pixiv.reader.core.ui.theme.*
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.*
import com.pixiv.reader.shared.resources.*
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun DownloadDialog(work: Work, close: () -> Unit) {
    val app = LocalApp.current
    val rules = LocalFeedFilter.current.withoutNovelLanguage()
    val series = work.seriesId?.takeIf { work.isNovel && it > 0 }
    val formats = when {
        work.isNovel -> listOf("pixiv")
        work.kind == Kind.UGOIRA -> listOf("original", "zip", "gif", "mp4")
        else -> listOf("original")
    }
    var selected by remember(work.key) { mutableStateOf(formats.first()) }
    key(work.key, series, rules, app.catalog) {
        ChapterPicker(
            isSeriesPage = false, hasSeries = series != null, initialChapter = work.id,
            loadDirectory = { app.catalog.seriesDirectory(requireNotNull(series), rules) },
            chapterId = Chapter::id, chapterLabel = { PartialChapter(it.id, it.title, null) },
            summary = { count, total, filtered ->
                Text(stringResource(Res.string.novel_download_select_hint, count, total))
                if (filtered) Text(stringResource(Res.string.desktop_series_filtered))
            },
        ) { ready, selection, picker ->
            ConfirmDialog(
                title = stringResource(Res.string.desktop_download_as), variant = ConfirmDialogVariant.NEUTRAL,
                confirmEnabled = ready, confirmText = stringResource(Res.string.action_download), onDismiss = close,
                onConfirm = {
                    if (work.isNovel) app.enqueueBook(work, selected, selection)
                    else app.downloadImage(work, format = UgoiraExportFormat.entries.find { it.format.lowercase() == selected })
                    close()
                },
            ) {
                picker()
                formats.forEach { format ->
                    Row(
                        Modifier.fillMaxWidth().clickable { selected = format },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(format == selected, { selected = format })
                        Text(when (format) {
                            "original" -> stringResource(Res.string.desktop_images)
                            "pixiv" -> stringResource(Res.string.desktop_offline_read)
                            "zip" -> stringResource(Res.string.desktop_archive)
                            else -> format.uppercase()
                        })
                    }
                }
            }
        }
    }
}
