package com.pixiv.reader.feature.follow.state

import com.pixiv.reader.feature.follow.data.Following
import com.pixiv.reader.core.network.session.PixivRepository
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pixiv.reader.core.datastore.UserPreferences
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

@HiltViewModel
class FollowViewModel @Inject constructor(
    client: PixivRepository,
    userPreferences: UserPreferences,
) : ViewModel() {

    val following = Following(
        client.catalog, launch = { task -> viewModelScope.launch { task() } }, authorLimit = 0,
    )

    init {
        if (client.pixivApi.session.loggedInUid > 0L) {
            viewModelScope.launch {
                userPreferences.feedFilter.map { it.withoutNovelLanguage() }.distinctUntilChanged()
                    .collect(following::select)
            }
        }
    }
}
