package com.pixiv.reader.core.ui.component.actions

import androidx.compose.runtime.compositionLocalOf
import com.pixiv.api.model.Illust
import com.pixiv.api.model.Novel
import com.pixiv.reader.core.common.config.ContentFilterConfig
import com.pixiv.reader.core.common.model.NovelCardData

/** 全局内容过滤偏好（安全模式隐藏 R-18 / 过滤 AI 生成作品），由 MainActivity 依 UserPreferences 注入。 */
val LocalContentFilter = compositionLocalOf { ContentFilterConfig() }

fun ContentFilterConfig.accepts(illust: Illust): Boolean =
    acceptsWork(isR18 = illust.isR18(), isAi = illust.isAi())

fun ContentFilterConfig.accepts(novel: Novel): Boolean =
    acceptsWork(isR18 = novel.isR18(), isAi = novel.isAi())

fun ContentFilterConfig.accepts(card: NovelCardData): Boolean =
    acceptsWork(isR18 = card.isR18, isAi = card.isAi)

fun ContentFilterConfig.acceptsAny(item: Any?): Boolean = when (item) {
    is Illust -> accepts(item)
    is Novel -> accepts(item)
    is NovelCardData -> accepts(item)
    else -> true
}
