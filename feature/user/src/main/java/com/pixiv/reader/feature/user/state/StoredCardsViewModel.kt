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
import com.pixiv.reader.core.database.entity.BrowseHistoryEntity
import com.pixiv.reader.core.interaction.removal
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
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
        viewModelScope, false, local, libraryEdits,
        observe = { type -> historyDao.observeByType(type, 200).historyEntries(type).flowOn(Dispatchers.Default) },
        take = { type -> historyDao.takeByType(type).removal(historyDao::restoreRemoved) },
    )
    val later = StoredItems<UserEntry>(
        viewModelScope, true, local, libraryEdits,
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

// 置顶会换行号和时间戳。每个分类只复用上一次查询中载荷一致的卡片，停止订阅后释放。
internal fun Flow<List<BrowseHistoryEntity>>.historyEntries(type: String): Flow<List<UserEntry>> = flow {
    var previous = emptyMap<Long, Pair<StoredPayload, UserEntry>>()
    collect { rows ->
        val current = LinkedHashMap<Long, Pair<StoredPayload, UserEntry>>(rows.size)
        for (row in rows) {
            val id = row.targetId
            if (id in current) continue
            val payload = StoredPayload(id, row.title, row.coverUrl, row.payloadJson)
            val cached = previous[id]
            if (cached?.first == payload) current[id] = cached
            else payload.entry(type, later = false)?.let { current[id] = payload to it }
        }
        previous = current
        emit(current.values.map { it.second })
    }
}

internal fun List<UserEntry>.inPaneOrder(order: Set<Long>): List<UserEntry> {
    if (order.size != size) return this
    val latest = associateBy { it.work.id }
    return order.map { latest[it] ?: return this }
}
