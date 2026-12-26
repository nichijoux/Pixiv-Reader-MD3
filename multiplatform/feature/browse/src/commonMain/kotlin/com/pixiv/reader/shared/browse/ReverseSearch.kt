package com.pixiv.reader.shared.browse

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import com.pixiv.reader.core.ui.component.input.ConfirmDialog
import com.pixiv.reader.feature.discover.state.ReverseSearchSession
import com.pixiv.reader.feature.discover.ui.ReverseSearchLayout
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.*
import com.pixiv.reader.shared.resources.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

@Composable
fun ReverseSearch() {
    val app = LocalApp.current
    val account by app.accounts.state.collectAsState()
    val uid = account.active?.uid ?: 0L
    val scope = key(uid, account.generation) { rememberCoroutineScope() }
    var apiKey by remember(scope) { mutableStateOf(app.accounts.sourceKey(uid)) }
    var pending by remember(scope) { mutableStateOf<SearchImage?>(null) }
    val session = remember(scope) { ReverseSearchSession<SearchImage>(scope) }
    val state by key(session) { session.state.collectAsState() }
    fun choose() {
        scope.launch {
            try {
                pending = app.actions.chooseImage()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                session.invalidSelection()
            }
        }
    }
    fun submit(image: SearchImage) = session.submit(image) { app.catalog.findSources(it, apiKey) }
    ReverseSearchLayout(
        state = state,
        apiKey = apiKey,
        onSaveApiKey = { key ->
            app.runTask {
                if (uid > 0L) app.accounts.saveSourceKey(uid, key)
                apiKey = key.trim()
            }
        },
        onOpenIllust = { app.navigate(Destination.Detail(Work(it, Kind.ILLUST, "", Creator(0, "")))) },
        onOpenUser = { app.navigate(Destination.Detail(Work(it, Kind.USER, "", Creator(it, "")))) },
        onPickImage = ::choose,
        onSubmit = ::submit,
        onBack = app.back,
        onOpenExternal = { link -> app.runTask { app.actions.openLink(link) } },
        engines = app.actions.imageSearchLinks(""),
        image = { url, description, modifier ->
            val artwork = LocalArtwork.current
            val local = state.selected
            val bitmap by produceState<ImageBitmap?>(null, url, local) {
                value = null
                try {
                    val bytes = if (url == null) local?.jpeg else app.catalog.sourceThumbnail(url)
                    if (bytes != null) value = artwork.fromBytes(bytes)
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Exception) {
                    // 外站缩略图不可用时保留结果卡片、作者和来源链接。
                }
            }
            val preview = bitmap
            if (preview == null) Box(modifier) else Image(preview, description, modifier, contentScale = ContentScale.Crop)
        },
    )
    pending?.let { image ->
        BackHandler { pending = null }
        ConfirmDialog(
            title = stringResource(Res.string.reverse_search_title),
            message = stringResource(Res.string.desktop_reverse_privacy),
            confirmText = stringResource(Res.string.desktop_reverse_upload),
            onDismiss = { pending = null },
            onConfirm = { pending = null; submit(image) },
        )
    }
}
