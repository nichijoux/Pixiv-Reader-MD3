package com.pixiv.reader.core.ui.component.detail

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.pixiv.reader.shared.design.LocalApp

@Composable
fun ReverseSearchMenuItems(imageUrl: String?, onDismiss: () -> Unit, enabled: Boolean = true) {
    if (imageUrl.isNullOrBlank() || !imageUrl.startsWith("https://")) return
    val app = LocalApp.current
    val targets = remember(imageUrl) { app.actions.imageSearchLinks(imageUrl) }
    ReverseSearchItems(targets.first, targets.second, onDismiss, enabled) { link ->
        app.runTask { app.actions.openLink(link) }
    }
}
