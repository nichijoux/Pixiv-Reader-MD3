package com.pixiv.reader.app.actions

import com.pixiv.reader.core.interaction.FilterTarget
import com.pixiv.reader.core.interaction.LocalActions
import com.pixiv.reader.core.interaction.LocalResult
import com.pixiv.reader.core.interaction.WorkActions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import com.pixiv.reader.core.common.config.disclaimerConfirmed
import com.pixiv.api.PixivConstants
import com.pixiv.api.model.Illust
import com.pixiv.reader.core.common.model.StoredCategory
import com.pixiv.reader.core.database.dao.ReadLaterDao
import com.pixiv.reader.core.database.entity.ReadLaterEntity
import com.pixiv.reader.core.datastore.UserPreferences
import com.pixiv.reader.core.network.download.IllustBatchEnqueueResult
import com.pixiv.reader.core.download.IllustDownloadEnqueuer
import com.pixiv.reader.core.network.favorite.BookmarkEditor
import com.pixiv.reader.core.network.favorite.FavoriteActions
import com.pixiv.reader.core.network.session.PixivRepository
import com.pixiv.reader.core.ui.component.actions.CardActionTarget
import com.pixiv.reader.core.ui.component.actions.CardActions
import dagger.Lazy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/** 集合状态完全由 Room/DataStore 回灌驱动，写操作不做内存乐观更新以避免双源互踩。 */
@Singleton
class AppCardActions @Inject constructor(
    private val readLaterDao: ReadLaterDao,
    private val local: LocalActions,
    private val userPreferences: UserPreferences,
    private val pixivRepository: Lazy<PixivRepository>,
    private val favoriteActions: Lazy<FavoriteActions>,
    private val illustDownloadEnqueuer: Lazy<IllustDownloadEnqueuer>,
) : CardActions {

    private lateinit var appScope: CoroutineScope

    private val _quickBookmarkEditor = MutableStateFlow<BookmarkEditor?>(null)
    override val quickBookmarkEditor: StateFlow<BookmarkEditor?> = _quickBookmarkEditor.asStateFlow()

    private val _isQuickBookmarkSaving = MutableStateFlow(false)
    override val isQuickBookmarkSaving: StateFlow<Boolean> = _isQuickBookmarkSaving.asStateFlow()

    private val _readLaterIds = MutableStateFlow<Set<String>>(emptySet())
    override val readLaterIds: StateFlow<Set<String>> = _readLaterIds.asStateFlow()

    private val _blockedIds = MutableStateFlow<Set<String>>(emptySet())
    override val blockedIds: StateFlow<Set<String>> = _blockedIds.asStateFlow()

    private val _blockedUserIds = MutableStateFlow<Set<Long>>(emptySet())
    override val blockedUserIds: StateFlow<Set<Long>> = _blockedUserIds.asStateFlow()

    private val _mutedTags = MutableStateFlow<Set<String>>(emptySet())
    override val mutedTags: StateFlow<Set<String>> = _mutedTags.asStateFlow()

    fun start(scope: CoroutineScope) {
        appScope = scope
        scope.launch {
            userPreferences.disclaimerAcceptedVersion.first { disclaimerConfirmed(it) }
            observe(scope)
        }
    }

    private fun observe(scope: CoroutineScope) {
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            favoriteActions.get().sessionResets.drop(1).collect {
                _quickBookmarkEditor.value?.close()
                _quickBookmarkEditor.value = null
                _isQuickBookmarkSaving.value = false
            }
        }
        // 仅订阅目标键投影，避开 payloadJson 大列
        scope.launch {
            readLaterDao.observeAllTargets().collect { list ->
                _readLaterIds.value = list.mapTo(mutableSetOf()) {
                    "${StoredCategory.find(it.targetType)?.type ?: it.targetType}:${it.targetId}"
                }
            }
        }
        scope.launch {
            userPreferences.blockedTargets.collect { _blockedIds.value = it }
        }
        scope.launch {
            userPreferences.blockedUserIds.collect { _blockedUserIds.value = it }
        }
        // 预先规范化为小写集合，避免卡片高频渲染期重复处理
        scope.launch {
            userPreferences.mutedTags.collect { tags ->
                _mutedTags.value = tags
                    .asSequence()
                    .map { it.trim().lowercase() }
                    .filter { it.isNotEmpty() }
                    .toSet()
            }
        }
        scope.launch {
            userPreferences.defaultBookmarkPrivate.collect { isPrivate ->
                favoriteActions.get().defaultBookmarkRestrict = if (isPrivate) {
                    PixivConstants.RESTRICT_PRIVATE
                } else {
                    PixivConstants.RESTRICT_PUBLIC
                }
            }
        }
    }

    override suspend fun setReadLater(target: CardActionTarget, enabled: Boolean): LocalResult? {
        val work = WorkActions.forWork(target.targetType, target.targetId, target.localOnly) ?: return null
        return local.change("later:${work.key}") {
            val payload = if (enabled) withContext(Dispatchers.Default) { target.resolvePayloadJson() } else null
            val item = ReadLaterEntity(
                targetType = target.targetType,
                targetId = target.targetId,
                title = target.title,
                coverUrl = target.coverUrl,
                payloadJson = payload,
            )
            val changed = readLaterDao.change(item, enabled) ?: return@change null
            LocalResult { readLaterDao.undoChange(changed, enabled) }
        }
    }

    override suspend fun setFilter(target: FilterTarget, enabled: Boolean) = local.filter(target, enabled)

    override suspend fun quickDownloadIllust(illust: Illust): IllustBatchEnqueueResult =
        illustDownloadEnqueuer.get().enqueue(listOf(illust))

    override fun openQuickBookmark(targetType: String, targetId: Long, isBookmarked: Boolean) {
        if (targetId <= 0L || targetType != "illust" && targetType != "novel") return
        val repo = pixivRepository.get()
        val favorites = favoriteActions.get()
        val editor = BookmarkEditor(
            scope = appScope,
            currentApi = { repo.api },
            favorites = favorites,
            targetType = targetType,
            targetId = { targetId },
            uid = { repo.pixivApi.session.loggedInUid },
            defaultRestrict = { favorites.defaultBookmarkRestrict },
        )
        _quickBookmarkEditor.value?.close()
        _quickBookmarkEditor.value = editor
        _isQuickBookmarkSaving.value = false
        val states = if (targetType == "illust") favorites.illustBookmarks else favorites.novelBookmarks
        editor.onTargetLoaded(states.value[targetId] ?: isBookmarked)
        editor.open()
    }

    override fun saveQuickBookmark(onSuccess: () -> Unit, onError: (String) -> Unit) {
        val editor = _quickBookmarkEditor.value ?: return
        if (!_isQuickBookmarkSaving.compareAndSet(false, true)) return
        appScope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                val result = editor.save()
                if (_quickBookmarkEditor.value !== editor) return@launch
                result.onSuccess {
                    editor.close()
                    onSuccess()
                }.onFailure { onError(it.message.orEmpty()) }
            } finally {
                if (_quickBookmarkEditor.value === editor) _isQuickBookmarkSaving.value = false
            }
        }
    }
}
