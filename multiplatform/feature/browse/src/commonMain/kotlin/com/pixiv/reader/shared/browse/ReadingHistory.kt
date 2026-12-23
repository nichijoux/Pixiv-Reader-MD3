package com.pixiv.reader.shared.browse

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.pixiv.reader.core.ui.component.input.ConfirmDialog
import com.pixiv.reader.feature.novel.ui.ContinueReadingLayout
import com.pixiv.reader.feature.novel.ui.ResumeCard
import com.pixiv.reader.shared.Destination
import com.pixiv.reader.shared.ReadingPlace
import com.pixiv.reader.shared.design.LocalApp
import com.pixiv.reader.shared.resources.*
import kotlinx.coroutines.CancellationException
import org.jetbrains.compose.resources.stringResource

@Composable
fun ContinueReading(localOnly: Boolean = false) {
    val app = LocalApp.current
    val revision by app.library.changed.collectAsState()
    var entries by remember(app.library) { mutableStateOf(emptyList<ReadingPlace>()) }
    var confirm by remember { mutableStateOf(false) }
    LaunchedEffect(app.library, revision, localOnly) {
        try {
            entries = app.library.recentReading().filter { !localOnly || it.sourceKey.isNotEmpty() }
        } catch (e: CancellationException) { throw e } catch (_: Exception) {
            entries = emptyList()
        }
    }
    if (confirm) ConfirmDialog(
        title = stringResource(Res.string.novel_clear_online_progress),
        message = stringResource(Res.string.desktop_clear_online_hint),
        confirmText = stringResource(Res.string.common_confirm), onDismiss = { confirm = false },
        onConfirm = {
            confirm = false
            app.runTask {
                app.library.clearOnlinePositions()
                app.message(Res.string.novel_continue_reading_cleared)
            }
        },
    )
    val downloads by app.downloads.entries.collectAsState()
    ContinueReadingLayout(
        entries = remember(entries, downloads) {
            entries.map { item ->
                val local = downloads.firstOrNull { item.sourceKey in it.files }
                val format = item.sourceKey.substringAfterLast('.', "").uppercase().take(8)
                val scope = when {
                    local?.key?.type != "series" -> ""
                    local.key.scope.isEmpty() -> "series"
                    else -> "partial"
                }
                ResumeCard(item, item.novelId, item.sourceKey, item.title, item.coverUrl,
                    item.percentage, item.chapterOrder, format, scope)
            }
        },
        onOpenReader = { app.navigate(Destination.Reader(it.novelId, it.sourceKey, it.title)) },
        onRemoveEntry = { entry ->
            app.runTask {
                app.library.removePosition(entry.novelId, entry.sourceKey)
                app.message(Res.string.novel_continue_reading_removed)
            }
        },
        onClearAll = { confirm = true },
    )
}
