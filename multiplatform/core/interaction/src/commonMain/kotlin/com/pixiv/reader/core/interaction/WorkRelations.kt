package com.pixiv.reader.core.interaction

import com.pixiv.reader.core.common.ToggleUiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update

/** 写入和回滚都以执行时的覆盖值为准。宿主选择能按卡片订阅的存储，作品和系列分别按类型隔离。 */
class WorkRelations(
    private val version: () -> InteractionVersion,
    private val bookmark: (novel: Boolean, id: Long) -> Boolean?,
    private val publish: (novel: Boolean, id: Long, enabled: Boolean, busy: Boolean) -> Unit,
    followChanged: (Long, ToggleUiState) -> Unit,
) {
    val bookmarks = BookmarkWrites(version)
    val follows = ToggleWrites(version, followChanged)
    private val manga = ToggleWrites<Long>(version)
    private val novels = ToggleWrites<Long>(version)
    private val lookups = MutableStateFlow<Map<String, Any>>(emptyMap())

    fun watchlist(novel: Boolean) = if (novel) novels else manga

    fun clear() {
        lookups.value = emptyMap()
        bookmarks.clear()
        follows.clear()
        novels.clear()
        manga.clear()
    }

    suspend fun save(
        id: Long, novel: Boolean, enabled: Boolean, draft: BookmarkDraft,
        previous: () -> Boolean, send: suspend () -> Unit,
    ) = bookmarks.submit(
        key(id, novel), enabled, draft,
        current = { bookmark(novel, id) ?: previous() },
        publish = { value, busy -> publish(novel, id, value, busy) },
        send = send,
    )

    suspend fun bookmarkStored(
        id: Long,
        novel: Boolean,
        signedIn: () -> Boolean,
        lookup: suspend () -> Boolean,
        onKnown: () -> Unit = {},
        add: suspend () -> Unit,
    ): Result<Unit> {
        val key = key(id, novel)
        val token = Any()
        val active = lookups.getAndUpdate { if (key in it) it else it + (key to token) }
        if (key in active) return Result.success(Unit)
        return try {
            bookmarkUnknownIfAbsent(
                generation = { version().takeIf { signedIn() && lookups.value[key] === token } },
                isKnown = { bookmark(novel, id) != null },
                lookup = lookup,
                markKnownBookmarked = {
                    publish(novel, id, true, false)
                    onKnown()
                },
                addBookmark = add,
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            lookups.update { if (it[key] === token) it - key else it }
        }
    }

    private fun key(id: Long, novel: Boolean) = if (novel) "novel:$id" else "illust:$id"
}
