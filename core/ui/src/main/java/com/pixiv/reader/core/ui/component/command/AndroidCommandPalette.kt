package com.pixiv.reader.core.ui.component.command

import androidx.compose.runtime.Composable
import com.pixiv.reader.core.common.parse.PixivUrlParser

@Composable
fun CommandPaletteDialog(
    actions: List<CommandAction>,
    signedIn: Boolean,
    onDismiss: () -> Unit,
    onOpenIllust: (Long) -> Unit,
    onOpenNovel: (Long) -> Unit,
    onOpenUser: (Long) -> Unit,
    onOpenSeries: (Long) -> Unit,
    onOpenMangaSeries: (Long) -> Unit,
    onSearchKeyword: (String) -> Unit,
) {
    CommandPaletteContent(
        actions = actions,
        signedIn = signedIn,
        parseLink = PixivUrlParser::parse,
        onDismiss = onDismiss,
        onOpenIllust = onOpenIllust,
        onOpenNovel = onOpenNovel,
        onOpenUser = onOpenUser,
        onOpenSeries = onOpenSeries,
        onOpenMangaSeries = onOpenMangaSeries,
        onSearchKeyword = onSearchKeyword,
    )
}
