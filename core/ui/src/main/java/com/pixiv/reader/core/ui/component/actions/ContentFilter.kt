package com.pixiv.reader.core.ui.component.actions

import com.pixiv.api.model.Illust
import com.pixiv.api.model.Novel
import com.pixiv.reader.core.common.config.ContentFilterConfig
import com.pixiv.reader.core.common.model.NovelCardData

fun ContentFilterConfig.accepts(illust: Illust): Boolean =
    acceptsWork(isR18 = illust.isR18(), isAi = illust.isAi())

fun ContentFilterConfig.accepts(novel: Novel): Boolean =
    acceptsWork(isR18 = novel.isR18(), isAi = novel.isAi())

fun ContentFilterConfig.accepts(card: NovelCardData): Boolean =
    acceptsWork(isR18 = card.isR18, isAi = card.isAi)
