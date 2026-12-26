package com.pixiv.reader.shared.browse

import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import com.pixiv.reader.feature.novel.state.ReadingShelf
import com.pixiv.reader.shared.design.rememberLibraryEdits
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.pixiv.reader.feature.novel.ui.ContinueReadingLayout
import com.pixiv.reader.shared.Destination
import com.pixiv.reader.shared.design.LocalApp
import com.pixiv.reader.shared.resources.*
import org.jetbrains.compose.resources.stringResource

@Composable
fun ContinueReading(localOnly: Boolean = false) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val edits = app.rememberLibraryEdits()
    val shelf = remember(app, edits, localOnly) {
        ReadingShelf(
            scope, app.library, app.localActions, edits,
            app.library.preferences.map { it.blockedWorks }.distinctUntilChanged(),
            localOnly,
        )
    }
    val downloads by app.downloads.entries.collectAsState()
    ContinueReadingLayout(
        shelf = shelf,
        entries = shelf.entries.collectAsState().value,
        onOpenReader = { app.navigate(Destination.Reader(it.novelId, it.sourceKey, it.title)) },
        clearConfirmation = stringResource(Res.string.desktop_clear_online_hint),
        localLabels = { item ->
            val local = downloads.firstOrNull { item.sourceKey in it.files }
            val scopeLabel = when {
                local?.key?.type != "series" -> ""
                local.key.scope.isEmpty() -> "series"
                else -> "partial"
            }
            item.sourceKey.substringAfterLast('.', "").uppercase().take(8) to scopeLabel
        },
    )
}
