package com.pixiv.reader.feature.user.state

import com.pixiv.reader.core.interaction.LibraryActions
import com.pixiv.reader.core.common.LoadState
import com.pixiv.reader.core.common.model.StorageStore
import com.pixiv.reader.core.common.model.StorageUsage
import com.pixiv.reader.core.ui.UiStringId
import com.pixiv.reader.core.ui.component.feedback.LibraryEdits
import com.pixiv.reader.shared.resources.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

class StorageSession(
    private val store: StorageStore,
    private val edits: LibraryEdits,
    private val local: LibraryActions,
    private val failure: suspend (UiStringId) -> Unit,
    private val cleaned: suspend (confirmed: StorageUsage?, bytes: Long) -> Unit,
) {
    private val content = MutableStateFlow<LoadState<StorageUsage>>(LoadState.Loading)
    private val scanning = MutableStateFlow(false)
    private val transferring = MutableStateFlow(false)
    private val preview = MutableStateFlow<Long?>(null)
    private var confirmedScan: StorageUsage? = null
    private var refreshPending = false
    private var previewVersion = 0L
    val usage = content.asStateFlow()
    val refreshing = scanning.asStateFlow()
    val backupBusy = transferring.asStateFlow()
    val cacheBytes = preview.asStateFlow()

    fun refreshPreview() {
        val version = ++previewVersion
        edits.launch {
            val size = try {
                store.previewBytes()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                return@launch
            }
            if (version == previewVersion) preview.value = size
        }
    }

    fun <T> backup(
        importing: Boolean,
        action: suspend () -> T,
        failed: suspend (Exception) -> Unit = { throw it },
        completed: suspend (T) -> Unit,
    ) = transfer {
        try {
            val result = if (importing) local.restoreBackup(action).also { refresh() } else action()
            completed(result)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failed(e)
        }
    }

    fun <T : Any> choose(pick: suspend () -> T?, confirm: (T) -> Unit) = transfer { pick()?.let(confirm) }

    private fun transfer(action: suspend () -> Unit) {
        if (!transferring.compareAndSet(false, true)) return
        edits.launch {
            try {
                action()
            } finally {
                transferring.value = false
            }
        }
    }

    fun refresh() {
        if (scanning.value) refreshPending = true else update()
    }

    fun clearCache() = update {
        store.clearCache()
        cleaned(null, 0)
    }

    fun cleanUnused(confirmed: StorageUsage) {
        if (confirmed !== confirmedScan || confirmed.reclaimable == 0L) return
        update { cleaned(confirmed, store.cleanUnused(confirmed)) }
    }

    private fun update(action: (suspend () -> Unit)? = null) {
        if (!scanning.compareAndSet(false, true)) return
        confirmedScan = null
        val hasContent = content.value is LoadState.Content
        if (!hasContent) content.value = LoadState.Loading
        edits.launch {
            try {
                try {
                    action?.invoke()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    failure(Res.string.storage_clean_failed)
                }
                // 清理期间的修改由本轮复扫覆盖。扫描途中发生的变动再补读一次。
                do {
                    refreshPending = false
                    val next = store.storageUsage()
                    if (!refreshPending) {
                        previewVersion++
                        preview.value = next.cacheBytes
                        confirmedScan = next
                        content.value = LoadState.Content(next)
                    }
                } while (refreshPending)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (hasContent) failure(Res.string.storage_scan_failed)
                else content.value = LoadState.Error()
            } finally {
                scanning.value = false
            }
        }
    }
}
