package com.pixiv.reader.feature.comic.state

import androidx.lifecycle.viewModelScope
import com.pixiv.reader.core.common.loadFailureMessage
import com.pixiv.reader.core.network.comic.ComicRepository
import com.pixiv.reader.core.ui.state.MessageViewModel
import com.pixiv.reader.feature.comic.R
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class ComicSearchViewModel @Inject constructor(
    comicRepository: ComicRepository,
) : MessageViewModel() {
    val controller = ComicSearch(viewModelScope, comicRepository.catalog) { error ->
        trySendMessage(loadFailureMessage(error, R.string.comic_load_failed_reason, R.string.comic_load_failed))
    }
}
