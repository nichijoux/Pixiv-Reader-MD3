package com.pixiv.reader.shared.app

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import com.pixiv.reader.app.AppCommandPalette
import com.pixiv.reader.core.ui.component.command.CommandAction
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.LocalApp
import com.pixiv.reader.shared.resources.*
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun Commands(signedIn: Boolean, close: () -> Unit) {
    val app = LocalApp.current
    val desktop = listOf(
        CommandAction("cmd_settings", stringResource(Res.string.me_section_settings),
            icon = Icons.Filled.Settings, keywords = "settings 设置") { app.navigate(Destination.Settings()) },
        CommandAction("cmd_open", stringResource(Res.string.desktop_choose_file),
            icon = Icons.Filled.FolderOpen, keywords = "open file 打开 本地", shortcut = "Ctrl+O") {
            app.runTask { app.actions.chooseDocument()?.let(app.navigate) }
        },
    )
    AppCommandPalette(
        pages = app,
        signedIn = signedIn,
        parseLink = app.actions::parseLink,
        resolve = app.actions::resolveLink,
        onDismiss = close,
        extras = desktop,
    )
}
