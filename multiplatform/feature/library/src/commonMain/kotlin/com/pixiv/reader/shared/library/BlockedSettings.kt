package com.pixiv.reader.shared.library

import com.pixiv.reader.feature.user.state.BlockedSession
import androidx.compose.runtime.*
import com.pixiv.reader.feature.user.ui.BlockedLayout
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.*

@Composable
internal fun BlockedSettings() {
    val app = LocalApp.current
    val account by app.accounts.state.collectAsState()
    val edits = app.rememberLibraryEdits()
    val session = key(app, app.catalog, account.connectionVersion, edits) {
        val scope = rememberCoroutineScope()
        remember {
            BlockedSession(
                scope, edits, app.localActions, { patch -> app.changePreferences { it.withSettings(patch) } },
                app::connectionCheck, app.catalog::mutedHistory,
            )
        }
    }
    BlockedLayout(session = session, pages = app)
}
