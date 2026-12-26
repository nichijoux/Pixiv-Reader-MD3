package com.pixiv.reader.feature.user.state

import com.pixiv.reader.core.network.feed.UserEntry
import com.pixiv.reader.core.network.model.entry
import com.pixiv.reader.shared.Work
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOn
import androidx.lifecycle.viewModelScope
import com.pixiv.reader.core.common.model.StoredPayload
import com.pixiv.reader.core.database.dao.BrowseHistoryDao
import com.pixiv.reader.core.database.dao.ReadLaterDao
import com.pixiv.reader.core.interaction.removal
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.map
import com.pixiv.reader.core.interaction.LocalActions
import com.pixiv.reader.core.network.favorite.FavoriteActions
import com.pixiv.reader.core.ui.state.MessageViewModel
import kotlinx.coroutines.launch

@HiltViewModel
class StoredCardsViewModel @Inject constructor(
    historyDao: BrowseHistoryDao,
    laterDao: ReadLaterDao,
    local: LocalActions,
    private val favoriteActions: FavoriteActions,
) : MessageViewModel() {
    val history = StoredItems<UserEntry>(
        viewModelScope, false, local, libraryEdits, UserEntry::work,
        observe = { type ->
            historyDao.observeByType(type, 200).map { rows ->
                rows.mapNotNull { StoredPayload(it.targetId, it.title, it.coverUrl, it.payloadJson).entry(type, later = false) }
                    .distinctBy { it.work.id }
            }.flowOn(Dispatchers.Default)
        },
        take = { type -> historyDao.takeByType(type).removal(historyDao::restoreRemoved) },
    )
    val later = StoredItems<UserEntry>(
        viewModelScope, true, local, libraryEdits, UserEntry::work,
        observe = { type ->
            laterDao.observeByType(type).map { rows ->
                rows.mapNotNull { StoredPayload(it.targetId, it.title, it.coverUrl, it.payloadJson).entry(type, later = true) }
                    .distinctBy { it.work.id }
            }.flowOn(Dispatchers.Default)
        },
        take = { type -> laterDao.takeByType(type).removal(laterDao::restoreRemoved) },
    )

    fun bookmarkFromUnknown(work: Work) = libraryEdits.launch {
        favoriteActions.bookmarkFromRecord(work).getOrThrow()
    }
}
