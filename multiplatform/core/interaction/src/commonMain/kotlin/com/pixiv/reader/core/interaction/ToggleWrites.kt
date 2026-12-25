package com.pixiv.reader.core.interaction

import kotlinx.coroutines.CancellationException
import com.pixiv.reader.core.common.ToggleUiState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update

/** 撤销只对同一会话和最近一次操作生效。刷新整份列表时由宿主清空。 */
class UndoHistory<K : Any>(private val version: () -> InteractionVersion) {
    private val active = MutableStateFlow<Map<K, Any>>(emptyMap())

    fun issue(key: K): () -> Boolean {
        val expected = version()
        val token = Any()
        active.update { entries ->
            val remaining = entries - key
            val recent = if (remaining.size < 64) remaining else remaining - remaining.keys.first()
            recent + (key to token)
        }
        return {
            val previous = active.getAndUpdate { if (it[key] === token) it - key else it }
            previous[key] === token && expected == version()
        }
    }

    fun invalidate(key: K) {
        active.update { if (key in it) it - key else it }
    }

    fun invalidateWhere(matches: (K) -> Boolean) {
        active.update { all -> all.filterKeys { !matches(it) } }
    }

    fun clear() {
        active.value = emptyMap()
    }
}

/** 一个实例只承载一种关系，漫画系列与小说系列即使同号也使用不同实例。 */
class ToggleWrites<K : Any>(
    version: () -> InteractionVersion,
    private val publish: (K, ToggleUiState) -> Unit = { _, _ -> },
) {
    private val writes = RelationWrites<K>(version)
    private val mutable = MutableStateFlow<Map<K, ToggleUiState>>(emptyMap())
    val states = mutable.asStateFlow()
    val undo = UndoHistory<K>(version)

    fun clear() {
        writes.clear()
        undo.clear()
        mutable.value = emptyMap()
    }

    fun undoRemoval(key: K): () -> Boolean {
        val consume = undo.issue(key)
        return { consume() && states.value[key] == ToggleUiState.OFF }
    }

    fun initial(key: K, enabled: Boolean, refresh: Boolean = false): ToggleUiState {
        val value = ToggleUiState.from(enabled)
        mutable.update { rows ->
            if (rows[key]?.inFlight == true || !refresh && key in rows) rows else rows + (key to value)
        }
        val actual = mutable.value[key] ?: value
        publish(key, actual)
        return actual
    }

    suspend fun change(
        key: K,
        enabled: Boolean,
        privateOnly: Boolean = false,
        send: suspend () -> Unit,
    ): Result<Unit> {
        undo.invalidate(key)
        return writes.submit(
            key, RelationChange(enabled, privateOnly && enabled),
            current = { states.value[key]?.isOn ?: !enabled },
            publish = { on, busy ->
                val state = when {
                    !busy -> ToggleUiState.from(on)
                    on -> ToggleUiState.TURNING_ON
                    else -> ToggleUiState.TURNING_OFF
                }
                mutable.update { it + (key to state) }
                publish(key, state)
            },
            send = send,
        )
    }
}

/** 网页黑名单和本地过滤分开提交。没有读到当前网页状态时禁止猜测切换方向。 */
class RemoteBlocks(private val version: () -> InteractionVersion) {
    private val changes = ToggleWrites<Long>(version)
    private val reads = UndoHistory<Long>(version)
    private var owner: InteractionVersion? = null
    val states = changes.states

    fun clear() {
        owner = null
        reads.clear()
        changes.clear()
    }

    suspend fun load(id: Long, fetch: suspend () -> Boolean?): ToggleUiState? {
        if (id <= 0) return null
        val source = version()
        if (owner != source) {
            clear()
            owner = source
        }
        states.value[id]?.takeIf { it.inFlight }?.let { return it }
        val current = reads.issue(id)
        val blocked = checkResultOwner(current) { fetch() } ?: return null
        return changes.initial(id, blocked, refresh = true)
    }

    suspend fun change(id: Long, enabled: Boolean, send: suspend () -> Unit): Result<Unit> {
        if (owner != version() || id !in states.value) throw CancellationException("Web session changed")
        reads.invalidate(id)
        return changes.change(id, enabled, send = send)
    }
}
