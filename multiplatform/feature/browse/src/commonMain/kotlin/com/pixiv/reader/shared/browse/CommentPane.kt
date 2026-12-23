package com.pixiv.reader.shared.browse

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.pixiv.reader.core.comment.state.CommentReplies
import com.pixiv.reader.core.comment.state.CommentSortOrder
import com.pixiv.reader.core.comment.state.sortCommentsForDisplay
import com.pixiv.reader.core.comment.ui.CommentListContent
import com.pixiv.reader.core.comment.ui.CommentPaneHeader
import com.pixiv.reader.core.comment.ui.CommentSortButton
import com.pixiv.reader.core.common.filter.CommentSpamFilter
import com.pixiv.reader.core.ui.component.layout.BackTopAppBar
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.*
import com.pixiv.reader.shared.resources.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun CommentPane(work: Work, inline: Boolean, onClose: () -> Unit) = key(work.key) {
    val app = LocalApp.current
    val prefs by app.library.preferences.collectAsState()
    val session by app.accounts.state.collectAsState()
    val uid = session.active?.uid ?: 0
    val readOnly = work.kind == Kind.FANBOX || uid == 0L
    val mask = remember(prefs.spamFilter, prefs.commentFilterRules) {
        CommentSpamFilter.compile(prefs.spamFilter, prefs.commentFilterRules)
    }
    val scope = rememberCoroutineScope()
    val replies = remember { CommentReplies(scope) }
    val rows by replies.items.collectAsState()
    val loading by replies.loading.collectAsState()
    val failed by replies.failed.collectAsState()
    var expanded by remember { mutableStateOf(emptySet<Long>()) }
    var sort by remember { mutableStateOf(CommentSortOrder.NEWEST_FIRST) }
    var showHidden by remember { mutableStateOf(false) }
    var thread by remember { mutableStateOf(emptyList<Comment>()) }
    var reply by remember { mutableStateOf<Comment?>(null) }
    var cursor by remember { mutableStateOf<String?>(null) }
    var visited by remember { mutableStateOf(emptySet<String>()) }
    var error by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(true) }
    var more by remember { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }
    var stickers by remember { mutableStateOf(emptyList<Sticker>()) }
    val target = reply?.id ?: 0L
    val key = "comment:${work.key}:$target"
    val draft = app.draft(key)
    val toggle = {
        sort = if (sort == CommentSortOrder.NEWEST_FIRST) CommentSortOrder.OLDEST_FIRST else CommentSortOrder.NEWEST_FIRST
    }
    suspend fun load(next: Boolean) {
        if (next && (busy || more || cursor == null)) return
        val generation = refresh
        val from = if (next) cursor else null
        if (next) more = true else {
            busy = true
            more = false
            replies.clear()
            visited = emptySet()
            cursor = null
        }
        error = false
        try {
            val page = app.catalog.comments(work, from)
            if (refresh != generation) return
            if (from != null) visited = visited + from
            thread = (if (next) thread + page.items else page.items).distinctBy { it.id }
            cursor = page.cursor?.takeIf { it.isNotBlank() && it !in visited }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            if (refresh == generation) error = true
        } finally {
            if (refresh == generation) {
                busy = false
                more = false
            }
        }
    }
    fun children(id: Long) {
        replies.load(id) { app.catalog.comments(work, parentId = id).items.distinctBy { it.id } }
    }
    fun post(stamp: Long?) {
        app.postComment(work, target, stamp) {
            if (reply?.id == target && app.draft(key).isEmpty()) reply = null
            refresh++
        }
    }
    LaunchedEffect(refresh) { load(false) }
    LaunchedEffect(readOnly) {
        if (!readOnly) {
            try {
                stickers = app.catalog.stickers()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                // 贴纸目录不可用时仍可以发送文字和表情。
            }
        }
    }
    val blocked = prefs.blockedUsers
    fun visible(comment: Comment) = comment.author.id !in blocked
    fun spam(comment: Comment) = (uid == 0L || comment.author.id != uid) && mask(comment.text)
    val allowed = remember(thread, blocked) { thread.filter(::visible) }
    val clean = remember(allowed, mask, uid) { allowed.filterNot(::spam) }
    val comments = remember(allowed, clean, sort, showHidden) {
        sortCommentsForDisplay(if (showHidden) allowed else clean, sort)
    }
    val nested = remember(rows, blocked, showHidden, mask, uid) {
        rows.mapValues { (_, list) -> list.filter { visible(it) && (showHidden || !spam(it)) } }
    }
    Column(Modifier.fillMaxSize()) {
        if (inline) CommentPaneHeader(sort, toggle, onClose) else BackTopAppBar(
            title = stringResource(Res.string.core_comment_title, comments.size),
            onBack = onClose,
            actions = { CommentSortButton(sort, toggle) },
        )
        CommentListContent(
            comments = comments,
            rawCommentCount = if (cursor != null) thread.size else allowed.size,
            isLoading = busy,
            isLoadingMore = more,
            hasMore = cursor != null,
            sortOrder = sort,
            error = if (error) stringResource(Res.string.core_comment_failed) else null,
            replies = nested,
            repliesLoading = loading,
            repliesFailed = failed,
            expandedReplies = expanded,
            draft = draft,
            replyTarget = reply,
            stamps = stickers,
            emptyText = stringResource(Res.string.core_comment_empty),
            onLoadComments = { refresh++ },
            onLoadMoreComments = { scope.launch { load(true) } },
            onOpenUser = { id ->
                if (id > 0) app.navigate(Destination.Detail(Work(id, Kind.USER, "", Creator(id, ""))))
            },
            onReply = { entry, _ ->
                reply = entry
                val replyKey = "comment:${work.key}:${entry.id}"
                if (entry.author.name.isNotBlank() && app.draft(replyKey).isEmpty()) {
                    app.editDraft(replyKey, "@${entry.author.name} ")
                }
            },
            onLoadReplies = ::children,
            onRetryReplies = { replies.invalidate(it); children(it) },
            onToggleRepliesExpanded = { expanded = if (it in expanded) expanded - it else expanded + it },
            onDraftChange = { value ->
                val name = reply?.author?.name
                if (!name.isNullOrBlank() && !value.startsWith("@$name ")) {
                    app.editDraft(key, "")
                    reply = null
                    if (value.isNotBlank()) app.editDraft("comment:${work.key}:0", value)
                } else app.editDraft(key, value)
            },
            onPost = { post(null) },
            onStampPick = ::post,
            ownUid = uid,
            onDeleteComment = if (readOnly) null else { id ->
                app.runTask(Res.string.core_comment_delete_failed) {
                    app.catalog.deleteComment(id, work.isNovel)
                    refresh++
                    app.message(Res.string.core_comment_deleted)
                }
            },
            filteredCount = allowed.size - clean.size,
            showFilteredComments = showHidden,
            onToggleShowFiltered = { showHidden = !showHidden },
            readOnly = readOnly,
            modifier = Modifier.weight(1f),
        )
    }
}
