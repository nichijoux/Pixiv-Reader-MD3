package com.pixiv.reader.feature.user.state

import com.pixiv.reader.core.interaction.LocalActions
import com.pixiv.reader.core.data.muteList
import com.pixiv.reader.core.network.favorite.FavoriteActions
import androidx.lifecycle.viewModelScope
import com.pixiv.reader.core.datastore.UserPreferences
import com.pixiv.reader.core.ui.state.MessageViewModel
import com.pixiv.reader.core.network.session.PixivRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class BlockedViewModel @Inject constructor(
    pixivRepository: PixivRepository,
    userPreferences: UserPreferences,
    local: LocalActions,
    favorites: FavoriteActions,
) : MessageViewModel() {

    val session = BlockedSession(
        viewModelScope, libraryEdits, local, userPreferences::saveSettings, favorites::connectionCheck,
    ) { pixivRepository.request { getMutedHistory() }.muteList() }
}
