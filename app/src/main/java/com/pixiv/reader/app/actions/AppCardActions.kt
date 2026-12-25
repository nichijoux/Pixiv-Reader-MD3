package com.pixiv.reader.app.actions

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.drop
import com.pixiv.api.PixivConstants
import com.pixiv.api.model.Illust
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
                _readLaterIds.value = list.map { "${it.targetType}:${it.targetId}" }.toSet()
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

    override fun toggleReadLater(target: CardActionTarget) {
        val key = keyOf(target)
        appScope.launch {
            if (key in _readLaterIds.value) {
                readLaterDao.deleteByTarget(target.targetType, target.targetId)
            } else {
                // 仅在新增落库分支于 Dispatchers.Default 延迟序列化快照，避免长按弹窗时阻塞主线程
                val payload = target.resolvePayloadJson()
                readLaterDao.replaceTop(
                    ReadLaterEntity(
                        targetType = target.targetType,
                        targetId = target.targetId,
                        title = target.title,
                        payloadJson = payload,
                    ),
                )
            }
        }
    }

    override fun toggleBlock(targetType: String, targetId: Long) {
        val key = "$targetType:$targetId"
        appScope.launch {
            if (key in _blockedIds.value) {
                userPreferences.removeBlockedTarget(targetType, targetId)
            } else {
                userPreferences.addBlockedTarget(targetType, targetId)
            }
        }
    }

    override fun toggleBlockUser(userId: Long, userName: String?) {
        if (userId <= 0L) return
        appScope.launch {
            if (userId in _blockedUserIds.value) {
                userPreferences.removeBlockedUser(userId)
            } else {
                userPreferences.addBlockedUser(userId, userName)
            }
        }
    }

    override fun toggleMutedTag(tag: String) {
        val cleaned = tag.trim()
        if (cleaned.isEmpty()) return
        val normalized = cleaned.lowercase()
        appScope.launch {
            if (normalized in _mutedTags.value) {
                userPreferences.removeMutedTag(cleaned)
                if (cleaned != normalized) userPreferences.removeMutedTag(normalized)
            } else {
                userPreferences.addMutedTag(cleaned)
            }
        }
    }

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
        editor.onTargetLoaded(isBookmarked)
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

    private fun keyOf(target: CardActionTarget): String = "${target.targetType}:${target.targetId}"
}
