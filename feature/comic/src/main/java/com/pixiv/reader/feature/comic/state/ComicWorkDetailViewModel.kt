package com.pixiv.reader.feature.comic.state

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pixiv.reader.core.network.comic.ComicRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class ComicWorkDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    comicRepository: ComicRepository,
) : ViewModel() {

    private val workId: Long = savedStateHandle["workId"] ?: 0L

    val controller = ComicWorkController(viewModelScope, comicRepository, workId)

    init {
        controller.start()
    }
}
