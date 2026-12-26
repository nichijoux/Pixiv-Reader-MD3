package com.pixiv.reader.core.ui.component.actions

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import com.pixiv.reader.core.common.runNotified
import com.pixiv.reader.core.interaction.FilterTarget
import com.pixiv.reader.core.interaction.LocalResult
import com.pixiv.reader.core.ui.component.feedback.NotificationHostState
import com.pixiv.reader.core.ui.component.feedback.NotificationType
import com.pixiv.reader.shared.Work
import kotlinx.coroutines.launch

/** 卡片、详情菜单和快捷编辑器共享同一个目标。关闭菜单不会取消已经提交的本地写入。 */
class CardHost<T> {
    private val local = staticCompositionLocalOf<CardSession<T>?> { null }
    val current @Composable get() = local.current

    @Composable
    fun Provide(
        cards: CardSession<T>,
        notification: NotificationHostState?,
        changeLater: suspend (CardSheetTarget<T>, Boolean) -> LocalResult?,
        changeFilter: suspend (FilterTarget, Boolean) -> LocalResult?,
        copy: suspend (String, String) -> Unit,
        share: suspend (String) -> Unit,
        download: (CardSheetTarget<T>, perform: (suspend () -> Unit) -> Unit) -> Unit,
        onFailure: (Throwable) -> Unit,
        onSaveFailure: (Throwable) -> Unit = onFailure,
        onSaved: () -> Unit = {},
        readLaterIds: @Composable () -> Set<String>? = { null },
        lookupLater: (suspend (Work) -> Boolean)? = null,
        copiedType: NotificationType = NotificationType.Info,
        content: @Composable () -> Unit,
    ) {
        CompositionLocalProvider(local provides cards, content = content)
        val failed by rememberUpdatedState(onFailure)
        fun perform(action: suspend () -> Unit) {
            val current = cards.quick.relations.connectionCheck()
            cards.scope.launch {
                runNotified(current, { failed(it) }, action)
            }
        }
        key(cards) {
            cards.quick.Sheet(onFailure = onSaveFailure, onSaved = onSaved)
            if (cards.menu.selected != null) {
                cards.menu.Sheet(
                    rules = LocalCardBlockRules.current, signedIn = cards.signedIn(),
                    readLaterIds = readLaterIds(), lookupLater = lookupLater,
                    notification = notification, copiedType = copiedType,
                    perform = ::perform, changeLater = changeLater, changeFilter = changeFilter,
                    copy = copy, share = share,
                    download = { download(it, ::perform) }, edit = cards.quick::open,
                )
            }
        }
    }
}
