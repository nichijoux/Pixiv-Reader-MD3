package com.pixiv.reader.core.ui.component.card

import com.pixiv.reader.shared.Work
import com.pixiv.reader.core.network.model.creatorWork
import androidx.compose.runtime.remember
import androidx.compose.runtime.Composable
import com.pixiv.reader.core.ui.component.actions.blocks
import com.pixiv.api.model.UserPreview
import com.pixiv.reader.core.ui.component.actions.LocalCardActionsHost
import com.pixiv.reader.core.ui.component.actions.LocalContentFilter

@Composable
fun UserPreview.toCreatorProfile(): CreatorProfile {
    val work = remember(this) { creatorWork() } ?: return CreatorProfile(0, "", null)
    return work.toCreatorProfile()
}

@Composable
fun Work.toCreatorProfile(): CreatorProfile {
    val filter = LocalContentFilter.current
    val blocks = LocalCardActionsHost.current?.blockRules
    return remember(this, filter, blocks) {
        creatorProfile { item ->
            filter.acceptsWork(item.adult, item.ai) &&
                blocks?.blocks("illust", item.id, item.creator.id, item.muted, item.tags) { it } != true
        }
    }
}
