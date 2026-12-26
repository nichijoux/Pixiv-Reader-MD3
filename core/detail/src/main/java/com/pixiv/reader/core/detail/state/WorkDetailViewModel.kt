package com.pixiv.reader.core.detail.state

import com.pixiv.reader.feature.illust.WorkControls
import com.pixiv.reader.core.common.R as CoreR
import com.pixiv.reader.core.common.loadFailureMessage
import com.pixiv.reader.core.common.model.optional
import com.pixiv.reader.core.data.UserRepository
import com.pixiv.reader.core.network.favorite.FavoriteActions
import com.pixiv.reader.core.ui.state.MessageViewModel
import com.pixiv.reader.shared.Work
import kotlinx.coroutines.ensureActive

abstract class WorkDetailViewModel<T : Any>(
    private val novel: Boolean,
    private val authors: UserRepository,
    protected val favorites: FavoriteActions,
) : MessageViewModel() {
    abstract val detail: DetailController<T>
    val uiState get() = detail.state
    internal val actions by lazy {
        WorkControls(
            relationControls(favorites), { favorites.defaultPrivate }, favorites::tags, editorPrivate = { false },
        )
    }

    protected fun bind(work: Work?) {
        if (work != null && favorites.known(work) == null) favorites.initial(work, work.bookmarked)
        actions.bind(work)
    }

    protected suspend fun refreshAuthor(work: Work) {
        val id = work.creator.id.takeIf { it > 0 } ?: return
        val connected = favorites.connectionCheck()
        val followed = optional { authors.followed(id) } ?: return
        kotlinx.coroutines.currentCoroutineContext().ensureActive()
        if (connected() && uiState.value.work?.creator?.id == id) favorites.setUserFollowState(id, followed)
    }

    fun failure(error: Exception) = if (novel) {
        loadFailureMessage(error, CoreR.string.core_novel_load_failed_reason, CoreR.string.core_novel_load_failed)
    } else {
        loadFailureMessage(error, CoreR.string.core_illust_load_failed_reason, CoreR.string.core_illust_load_failed)
    }

    fun switchTo(id: Long) = detail.switchTo(id)
    fun load() = detail.reload()
}
