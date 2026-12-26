package com.pixiv.reader.shared.library

import androidx.compose.material3.*
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.runtime.*
import com.pixiv.reader.core.ui.component.card.ProfileHeaderData
import com.pixiv.reader.core.network.model.PIXIV_MESSAGES_URL
import com.pixiv.reader.feature.user.state.SettingsDrafts
import com.pixiv.reader.feature.user.ui.*
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.*
import com.pixiv.reader.shared.resources.*
import org.jetbrains.compose.resources.stringResource

@Composable
fun Profile(reselectKey: Int, drafts: SettingsDrafts) {
    val app = LocalApp.current
    val session by app.accounts.state.collectAsState()
    val prefs by app.library.preferences.collectAsState()
    val user = session.active
    val storage = rememberStorageSession()
    MeContent(
        reselectKey = reselectKey,
        pages = app,
        onOpenTalk = {
            if (user == null) app.message(Res.string.not_logged_in)
            else app.runTask(Res.string.notification_open_browser_failed) { app.actions.openLink(PIXIV_MESSAGES_URL) }
        },
        onLogout = { app.runTask { app.accounts.logout() } },
        account = { requestLogout ->
            if (user == null) {
                Button(onClick = app::addAccount) {
                    Text(stringResource(Res.string.auth_login_button))
                }
            } else {
                MeAccountSection(
                    accounts = session.accounts.filterNot { it.uid == user.uid }.map { it.uid to it.name },
                    onSwitch = { uid -> app.runTask { app.accounts.activate(uid) } },
                    onAdd = app::addAccount,
                    profile = ProfileHeaderData(name = user.name, avatarUrl = user.avatar),
                    onClickProfile = {
                        app.navigate(Destination.Detail(Work(user.uid, Kind.USER, user.name,
                            Creator(user.uid, user.name, user.avatar), user.avatar)))
                    },
                    onLogout = requestLogout,
                )
                if (!session.persistent) Text(stringResource(Res.string.desktop_memory),
                    color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        },
        settingsSummary = { category ->
            settingsSummary(
                category, remember(prefs) { prefs.settings }, app.actions.version,
                translation = { app.translations.settings.collectAsState().value },
                storage = {
                    LaunchedEffect(storage) { storage.refreshPreview() }
                    val bytes by storage.cacheBytes.collectAsState()
                    val dir = prefs.outputFolder.ifBlank { app.actions.defaultOutput }.replace('\\', '/').substringAfterLast('/')
                    storageSummary(bytes, dir)
                },
                wallpaperOff = { stringResource(Res.string.desktop_wallpaper_disabled) },
            )
        },
        settingsPane = { category, close ->
            SettingsScreen(
                initial = category.routeValue,
                allowSwitch = false,
                onClosePane = close,
                drafts = drafts,
                storage = storage,
            )
        },
    )
}
