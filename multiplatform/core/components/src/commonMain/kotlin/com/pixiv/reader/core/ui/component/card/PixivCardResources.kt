package com.pixiv.reader.core.ui.component.card

import com.pixiv.reader.shared.design.ArtworkImage as PixivImage
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

val pixivCardResources = CardResources(
    image = { url, description, modifier ->
        PixivImage(url = url, contentDescription = description, modifier = modifier)
    },
    menu = { stringResource(Res.string.card_action_menu_cd) },
    editBookmark = { stringResource(Res.string.card_heart_long_press_cd) },
    bookmark = { checked -> stringResource(if (checked) Res.string.unfavorite else Res.string.favorite) },
    blocked = { stringResource(Res.string.card_blocked_badge) },
    revealHint = { stringResource(Res.string.card_blocked_reveal_hint) },
    downloadProgress = { percent -> stringResource(Res.string.download_progress, percent) },
    downloadFailed = { stringResource(Res.string.download_failed_short) },
    seriesParts = { count -> stringResource(Res.string.series_parts, count) },
    seriesCharacters = { formatted -> stringResource(Res.string.series_chars, formatted) },
    seriesStatus = { concluded -> stringResource(if (concluded) Res.string.series_concluded else Res.string.series_ongoing) },
)
