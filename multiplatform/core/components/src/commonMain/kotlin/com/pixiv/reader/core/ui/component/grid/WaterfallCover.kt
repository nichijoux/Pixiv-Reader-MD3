package com.pixiv.reader.core.ui.component.grid

import androidx.compose.ui.unit.dp

/** 仅在作品缺少宽高数据时作为瀑布流封面回退高度。 */
private val CoverHeights = listOf(150.dp, 120.dp, 180.dp, 140.dp, 130.dp, 160.dp)

fun fallbackCoverHeight(id: Long) = CoverHeights[id.mod(CoverHeights.size)]
