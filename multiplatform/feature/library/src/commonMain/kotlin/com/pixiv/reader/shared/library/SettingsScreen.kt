package com.pixiv.reader.shared.library

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cookie
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.pixiv.reader.core.common.config.*
import com.pixiv.reader.feature.user.state.SettingsDrafts
import com.pixiv.reader.feature.user.state.SettingsEditor
import com.pixiv.reader.feature.user.state.StorageSession
import com.pixiv.reader.core.ui.component.input.ConfirmDialog
import com.pixiv.reader.core.ui.component.input.ConfirmDialogVariant
import com.pixiv.reader.core.ui.component.input.PixivTextField
import com.pixiv.reader.core.ui.component.layout.SectionSpacer
import com.pixiv.reader.feature.user.ui.*
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.*
import com.pixiv.reader.shared.resources.*
import org.jetbrains.compose.resources.stringResource

@Composable
fun SettingsScreen(
    initial: String,
    allowSwitch: Boolean,
    fromLogin: Boolean = false,
    onOffline: (() -> Unit)? = null,
    onClosePane: (() -> Unit)? = null,
    drafts: SettingsDrafts = remember { SettingsDrafts() },
    storage: StorageSession = rememberStorageSession(),
) {
    val app = LocalApp.current
    val saved by app.library.preferences.collectAsState()
    val account by app.accounts.state.collectAsState()
    var cookie by remember { mutableStateOf<Boolean?>(null) }
    cookie?.let { fanbox ->
        var value by remember { mutableStateOf("") }
        ConfirmDialog(title = if (fanbox) "FANBOX" else "pixiv", variant = ConfirmDialogVariant.NEUTRAL,
            onDismiss = { cookie = null }, confirmText = stringResource(Res.string.desktop_save),
            onConfirm = {
                cookie = null
                app.runTask { app.accounts.setWebCookie(value, fanbox); app.message(Res.string.network_saved) }
            }) {
            PixivTextField(value, { value = it }, Modifier.fillMaxWidth(), label = stringResource(Res.string.desktop_cookie),
                isPassword = true, supportingText = stringResource(Res.string.desktop_cookie_hint))
        }
    }
    if (initial == "blocked") {
        BlockedSettings(saved)
        return
    }
    val editor = remember(app) {
        SettingsEditor(launch = { task -> app.runTask(block = task) }) { patch ->
            app.changePreferences { it.withSettings(patch) }
        }
    }
    val translations = app.translations
    val translationSettings by translations.settings.collectAsState()
    var appearanceWizard by remember(initial) { mutableStateOf(false) }
    if (appearanceWizard) {
        AppearancePreferences(saved, onExit = { appearanceWizard = false })
        return
    }
    val exit = onClosePane ?: app.back
    val link: (String) -> Unit = { url -> app.runTask { app.actions.openLink(url) } }
    val settings = remember(saved) { saved.settings }
    MeSettingsPage(
        initial = MeSettingsCategory.parse(initial),
        allowCategorySwitch = allowSwitch,
        embedded = onClosePane != null,
        settings = settings,
        editor = editor,
        drafts = drafts,
        network = saved.networkForm(),
        saveNetwork = { value -> app.changePreferences { it.withNetwork(value) } },
        probe = { app.actions.probe(saved.withNetwork(it)) },
        translations = translations,
        translationSettings = translationSettings,
        onBack = exit,
        onOpenAppearanceSetup = { appearanceWizard = true },
        onOpenBlocked = { app.navigate(Destination.Settings("blocked")) },
        onReplayTour = if (account.active == null) null else ({
            app.runTask { app.changePreferences { it.copy(seenTours = Tour.replay(it.seenTours)) } }
            exit()
        }),
        onOpenDisclaimer = { app.navigate(Destination.Disclaimer) },
        version = app.actions.version,
        appIcon = { tabletAppIcon() },
        changelog = {
            produceState<com.pixiv.reader.core.network.update.ReleaseArchive?>(null) {
                value = app.actions.changelog()
            }.value
        },
        onOpenLink = link,
        onCheckUpdate = { link("$OPEN_SOURCE_URL/releases") },
        wallpaper = { WallpaperPreferences(settings, editor) },
        storage = { StoragePanel(saved, editor, storage) },
        networkPanel = { requestExit, form ->
            NetworkPanel(fromLogin, onOffline?.let { { requestExit(it) } }, form)
        },
        privacyExtras = {
            if (account.active != null) {
                SectionSpacer()
                MeGroupCard {
                    for (web in listOf("pixiv", "FANBOX")) {
                        MeRow(
                            Icons.Filled.Cookie, "$web · ${stringResource(Res.string.desktop_cookie)}",
                            trailing = { MeArrowTrailing() }, onClick = { cookie = web == "FANBOX" },
                        )
                    }
                }
            }
        },
    )
}
