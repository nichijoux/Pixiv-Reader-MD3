package com.pixiv.reader.feature.discover.state

import com.pixiv.reader.core.common.model.ArticlePreview
import com.pixiv.reader.core.network.feed.articlePage
import com.pixiv.reader.core.ui.state.pageBatch
import com.pixiv.reader.core.common.model.FeedChannel
import com.pixiv.reader.core.common.model.PageController
import com.pixiv.reader.core.network.session.PixivRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class PixivisionViewModel @Inject constructor(
    private val pixivRepository: PixivRepository,
) : androidx.lifecycle.ViewModel() {

    val articles = FeedChannel(PageController<ArticlePreview>(keyOf = ArticlePreview::id)) {
        pixivRepository.request { articlePage(it) }.pageBatch()
    }
}
