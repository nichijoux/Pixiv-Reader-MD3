package com.pixiv.reader.core.ui.component.detail

import androidx.compose.runtime.Composable
import com.pixiv.reader.shared.design.LocalApp

@Composable
fun ReverseSearchMenuItems(imageUrl: String?, onDismiss: () -> Unit, enabled: Boolean = true) {
    if (imageUrl?.startsWith("https://") != true) return
    val app = LocalApp.current
    ReverseSearchItems(imageUrl, app.actions::imageSearchLinks, onDismiss, enabled) { link ->
        app.runTask { app.actions.openLink(link) }
    }
}
