package com.pixiv.reader.feature.user.state

import com.pixiv.reader.core.interaction.LocalActions
import com.pixiv.reader.core.data.muteList
import com.pixiv.reader.core.common.config.LocalFilters
import com.pixiv.reader.core.network.favorite.FavoriteActions
import androidx.lifecycle.viewModelScope
import com.pixiv.reader.core.datastore.UserPreferences
import com.pixiv.reader.core.ui.state.MessageViewModel
import com.pixiv.reader.core.network.session.PixivRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn

@HiltViewModel
class BlockedViewModel @Inject constructor(
    pixivRepository: PixivRepository,
    userPreferences: UserPreferences,
    local: LocalActions,
    favorites: FavoriteActions,
) : MessageViewModel() {

    val localFilters = userPreferences.localFilters
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LocalFilters())
    val spamFilter = userPreferences.filterSpamComments
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)
    val session = BlockedSession(
        viewModelScope, libraryEdits, local::refreshFilters, local::filter,
        userPreferences::setFilterSpamComments, favorites::connectionCheck,
    ) { pixivRepository.request { getMutedHistory() }.muteList() }
}
