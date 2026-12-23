package com.pixiv.reader.desktop

import com.pixiv.reader.desktop.data.DesktopLibrary
import com.pixiv.reader.desktop.download.DesktopQueue
import com.pixiv.reader.desktop.network.DesktopConnection
import com.pixiv.reader.desktop.network.DesktopNetwork
import com.pixiv.reader.shared.app.AppServices
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.awt.Window
import java.nio.file.Path

internal class DesktopSession(
    private val root: Path,
    private val network: DesktopNetwork,
    private val window: Window?,
) {
    sealed interface Status {
        data object Loading : Status
        data object Failure : Status
        data class Ready(val services: AppServices, val generation: Long) : Status
    }

    private val statuses = MutableStateFlow<Status>(Status.Loading)
    val status = statuses.asStateFlow()

    suspend fun run(): Unit = withContext(Dispatchers.IO) {
        network.connection.collectLatest { connection ->
            statuses.value = Status.Loading
            try {
                DesktopLibrary(root, connection.uid).use { library ->
                    network.applyNetwork(library.preferences.value)
                    if (network.connection.value === connection) start(connection, library)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                statuses.value = Status.Failure
            }
        }
    }

    private suspend fun start(connection: DesktopConnection, library: DesktopLibrary) {
        // 已登录用户升级时不再打断，登出后也无需补做首次引导。
        if (connection.uid > 0 && !library.appearanceReady.value) library.finishAppearance(null, null)
        val actions = HostActions(library, window, root)
        val queue = DesktopQueue(
            connection.uid, library, library, connection.catalog, connection.books, connection.media, Path.of(actions.defaultOutput), actions::isUnmetered,
        ) { network.connection.value === connection && network.state.value.generation == connection.generation }
        try {
            val consent = DesktopConsent(root)
            val accepted = consent.accepted.value
            if (accepted) queue.start()
            val services = AppServices(network, library, connection.catalog, queue, actions,
                connection.books, DesktopArtwork(connection.media, queue, DesktopWallpaper.detect(root), library.previews),
                consent)
            statuses.value = Status.Ready(services, connection.generation)
            if (!accepted) {
                consent.accepted.first { it }
                queue.start()
            }
            library.preferences.collect { network.applyNetwork(it) }
        } finally {
            withContext(NonCancellable) { queue.stop() }
        }
    }
}
