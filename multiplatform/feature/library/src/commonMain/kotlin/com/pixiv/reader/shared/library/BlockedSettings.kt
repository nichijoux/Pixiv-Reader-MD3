package com.pixiv.reader.shared.library

import com.pixiv.reader.feature.user.state.BlockedSession
import androidx.compose.runtime.*
import com.pixiv.reader.feature.user.ui.BlockedLayout
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.*

@Composable
internal fun BlockedSettings(saved: Preferences) {
    val app = LocalApp.current
    val account by app.accounts.state.collectAsState()
    val edits = app.rememberLibraryEdits()
    val session = key(app, app.catalog, account.connectionVersion, edits) {
        val scope = rememberCoroutineScope()
        remember {
            BlockedSession(
                scope, edits, app.localActions::refreshFilters, app.localActions::filter,
                { enabled -> app.changePreferences { it.copy(spamFilter = enabled) } },
                app::connectionCheck, app.catalog::mutedHistory,
            )
        }
    }
    fun open(id: Long, kind: Kind) {
        app.navigate(Destination.Detail(Work(id, kind, "", Creator(if (kind == Kind.USER) id else 0, ""))))
    }
    BlockedLayout(
        session = session,
        local = remember(saved) { saved.localFilters() },
        filterSpamComments = saved.spamFilter,
        onBack = app.back,
        onOpenUser = { open(it, Kind.USER) },
        onOpenIllust = { open(it, Kind.ILLUST) },
        onOpenNovel = { open(it, Kind.NOVEL) },
    )
}
