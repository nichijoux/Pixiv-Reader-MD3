package com.pixiv.reader.desktop

import com.pixiv.reader.core.common.model.selectState
import com.pixiv.reader.desktop.data.DesktopLibrary
import com.pixiv.reader.desktop.download.DesktopQueue
import com.pixiv.reader.desktop.network.DesktopNetwork
import com.pixiv.reader.core.common.config.resolveInitialAppearanceSetupComplete
import com.pixiv.reader.desktop.network.DesktopSources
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
        network.state.map { it.generation }.distinctUntilChanged().collectLatest { generation ->
            statuses.value = Status.Loading
            try {
                val sources = network.sources
                if (sources.connection.generation != generation || !sources.isCurrent()) return@collectLatest
                DesktopLibrary(root, sources.connection.uid).use { library ->
                    network.applyNetwork(library.preferences.value, generation)
                    if (sources.isCurrent()) start(sources, library)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (network.state.value.generation == generation) statuses.value = Status.Failure
            }
        }
    }

    private suspend fun start(sources: DesktopSources, library: DesktopLibrary) {
        val generation = sources.connection.generation
        // 已登录用户升级时不再打断，登出后也无需补做首次引导。
        if (!library.appearanceReady.value &&
            resolveInitialAppearanceSetupComplete(stored = null, onboardingComplete = false, activeUid = library.owner)
        ) library.finishAppearance(null, null)
        val actions = HostActions(library, window, root)
        val queue = DesktopQueue(
            library.owner, library, library, sources.catalog, sources.books, sources.media,
            Path.of(actions.defaultOutput), actions::isUnmetered, connectionVersion = { sources.connection.version },
            activeUid = network.state.selectState { if (it.generation == generation) it.active?.uid ?: 0L else 0L },
        ) { sources.isCurrent() }
        try {
            val consent = DesktopConsent(root)
            val started = consent.startWhenAccepted(
                current = { sources.isCurrent() },
                ready = {
                    val artwork = DesktopArtwork(sources.media, queue, DesktopWallpaper.detect(root), library.previews) {
                        sources.connection.takeIf { sources.isCurrent() }
                    }
                    val services = AppServices(network, library, sources.catalog, queue, actions, sources.books, artwork, consent)
                    statuses.value = Status.Ready(services, generation)
                },
                start = { queue.start() },
            )
            if (!started) return
            library.preferences.collect { network.applyNetwork(it, generation) }
        } finally {
            withContext(NonCancellable) { queue.stop() }
        }
    }
}
