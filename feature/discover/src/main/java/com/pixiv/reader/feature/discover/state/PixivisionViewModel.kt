package com.pixiv.reader.feature.discover.state

import com.pixiv.reader.shared.articleChannel
import com.pixiv.reader.core.network.session.PixivRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class PixivisionViewModel @Inject constructor(
    pixivRepository: PixivRepository,
) : androidx.lifecycle.ViewModel() {

    val articles = pixivRepository.catalog.articleChannel()
}
