package com.pixiv.reader.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.pixiv.reader.core.common.parse.NavigationOwner
import com.pixiv.reader.shared.design.ClipboardPrompt
import android.content.ClipboardManager
import android.content.Context
import com.pixiv.reader.core.common.parse.PixivLink
import com.pixiv.reader.app.navigation.AppNavigator
import com.pixiv.reader.app.navigation.currentPage
import com.pixiv.reader.shared.design.androidResourceId
import com.pixiv.reader.core.common.parse.PixivUrlParser
import com.pixiv.reader.core.ui.component.feedback.NotificationHostState

@Composable
internal fun AndroidClipboard(
    owner: NavigationOwner,
    enabled: Boolean,
    navigator: AppNavigator,
    notices: NotificationHostState,
    sameSession: () -> Boolean,
) {
    val context = LocalContext.current
    val resources by rememberUpdatedState(LocalResources.current)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    ClipboardPrompt(
        owner, enabled, notices,
        current = { sameSession() && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) },
        read = { readClipboardLink(context) },
        screen = { navigator.nav.currentBackStackEntry?.currentPage() },
        open = navigator::command,
        resolve = { id, args ->
            if (args.isEmpty()) resources.getString(id.androidResourceId())
            else resources.getString(id.androidResourceId(), *args.toTypedArray())
        },
        whenActive = { offer -> lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { offer() } },
    )
}

private fun readClipboardLink(context: Context): PixivLink? {
    val clip =
        (context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager) ?: return null
    val items = clip.primaryClip ?: return null
    for (i in 0 until items.itemCount) {
        val item = items.getItemAt(i) ?: continue
        val text = item.text?.toString() ?: item.uri?.toString() ?: continue
        PixivUrlParser.clipboard(text)?.let { return it }
    }
    return null
}
