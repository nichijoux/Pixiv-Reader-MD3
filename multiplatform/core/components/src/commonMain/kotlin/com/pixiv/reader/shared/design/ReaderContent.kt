package com.pixiv.reader.shared.design

import com.pixiv.reader.core.datastore.AccountFlag
import com.pixiv.reader.core.datastore.AccountFlags
import com.pixiv.reader.core.datastore.DeviceSettings
import com.pixiv.reader.core.datastore.PreferencesBackupSnapshot as SettingsChange
import com.pixiv.reader.core.ui.component.actions.LocalFeedFilter
import com.pixiv.reader.core.ui.component.actions.LocalCardBlockRules
import com.pixiv.reader.core.ui.component.actions.CardBlockRules
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.pixiv.reader.core.common.config.Tour
import com.pixiv.reader.core.common.parse.NavigationOwner
import com.pixiv.reader.core.ui.component.feedback.LocalIsOnline
import com.pixiv.reader.core.ui.component.feedback.LocalNotificationHostState
import com.pixiv.reader.core.ui.component.feedback.LocalOpenDownloads
import com.pixiv.reader.core.ui.component.feedback.NotificationHostState
import com.pixiv.reader.core.ui.component.grid.LocalIllustDisplayConfig
import com.pixiv.reader.core.ui.component.grid.LocalOnCompactCardChange
import com.pixiv.reader.core.ui.component.text.CaptionLinks
import com.pixiv.reader.core.ui.component.text.CaptionTranslation
import com.pixiv.reader.core.ui.component.text.LocalCaptionLinks
import com.pixiv.reader.core.ui.component.text.LocalTextTranslator
import com.pixiv.reader.shared.PageActions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

class ReaderTours(
    private val owner: NavigationOwner,
    private val seen: Set<String>?,
    private val edit: ((Set<String>) -> Set<String>) -> Unit,
) {
    fun visible(tour: Tour) = seen?.let { tour.visible(it, owner.signedIn) } == true
    fun finish(tour: Tour) = edit(tour::complete)
    fun replay() = edit(Tour.Companion::replay)
}

class ReaderFlags internal constructor(
    private val store: AccountFlags,
    private val scope: CoroutineScope,
    private val failed: (Throwable) -> Unit,
) {
    @Composable
    fun enabled(flag: AccountFlag): Boolean = key(this, flag) {
        remember {
            store.observe(flag).catch { error ->
                failed(error)
                emit(flag.default)
            }
        }.collectAsState(flag.default).value
    }

    fun set(flag: AccountFlag, enabled: Boolean) {
        scope.writePreference(failed) { store.set(flag, enabled) }
    }
}

private fun CoroutineScope.writePreference(failed: (Throwable) -> Unit, write: suspend () -> Unit) {
    launch {
        try {
            write()
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Exception) {
            failed(error)
        }
    }
}

val LocalDeviceSettings = compositionLocalOf { DeviceSettings() }
val LocalReaderFlags = compositionLocalOf<ReaderFlags> { error("Missing reader flags") }
val LocalSaveSettings = compositionLocalOf<(SettingsChange) -> Unit> { error("Missing settings writer") }
val LocalReaderTours = compositionLocalOf<ReaderTours> { error("Missing reader tours") }

@Composable
fun ReaderContent(
    owner: NavigationOwner,
    pages: PageActions,
    device: DeviceSettings,
    unmetered: Boolean,
    notifications: NotificationHostState,
    translator: CaptionTranslation,
    scope: CoroutineScope,
    saveSettings: suspend (SettingsChange) -> Unit,
    accountFlags: AccountFlags,
    seenTours: Set<String>?,
    editTours: ((Set<String>) -> Set<String>) -> Unit,
    online: Boolean = true,
    saveFailed: (Throwable) -> Unit = {},
    content: @Composable () -> Unit,
) {
    val settings = device.values
    val display = settings.display
    var pending by remember(owner) { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(display.compactCard, pending) {
        if (pending == display.compactCard) pending = null
    }
    val save: (SettingsChange) -> Unit = remember(owner, scope, pages) {
        { change ->
            val compact = change.illustCompactCard
            if (compact != null) pending = compact
            scope.writePreference(failed = { error ->
                if (compact != null && pending == compact) pending = null
                saveFailed(error)
            }) { saveSettings(change) }
        }
    }
    val changeCompact: (Boolean) -> Unit = remember(save) {
        { compact -> save(SettingsChange(illustCompactCard = compact)) }
    }
    val rules = remember(settings, device.local) { settings.feedFilter(device.local) }
    val tours = remember(owner, seenTours, pages) { ReaderTours(owner, seenTours, editTours) }
    val flags = remember(owner, accountFlags, scope) { ReaderFlags(accountFlags, scope, saveFailed) }
    CompositionLocalProvider(
        LocalDeviceSettings provides device,
        LocalReaderFlags provides flags,
        LocalSaveSettings provides save,
        LocalFeedFilter provides rules,
        LocalCardBlockRules provides remember(rules) { CardBlockRules(rules) },
        LocalReaderTours provides tours,
        LocalNotificationHostState provides notifications,
        LocalCaptionLinks provides remember(pages) { CaptionLinks(pages::openIllust, pages::openNovel, pages::openUser) },
        LocalTextTranslator provides translator,
        LocalIsOnline provides online,
        LocalOpenDownloads provides if (owner.signedIn) pages::openDownloads else null,
        LocalIllustDisplayConfig provides display.copy(
            compactCard = pending ?: display.compactCard, isUnmeteredNetwork = unmetered,
        ),
        LocalOnCompactCardChange provides changeCompact,
        content = content,
    )
}
