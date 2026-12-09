package com.pixiv.reader.core.ui.component.command

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.CollectionsBookmark
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.pixiv.reader.core.common.parse.PixivLink
import com.pixiv.reader.core.common.parse.PixivLinkType
import com.pixiv.reader.core.common.parse.PixivUrlParser
import com.pixiv.reader.core.common.parse.parseNumericId
import com.pixiv.reader.core.ui.R
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.Spacing

data class CommandAction(
    val id: String,
    val title: String,
    val subtitle: String? = null,
    val icon: ImageVector,
    val keywords: String = "",
    val shortcut: String? = null,
    val onRun: () -> Unit,
)

/**
 * 键盘优先与意图驱动的全局快捷指令面板（Ctrl+K / Cmd+K 呼出）：
 * 支持指令检索、Pixiv URL 自动识别直达、纯数字 ID 作品/画师直达与关键词搜索。
 */
@Composable
fun CommandPaletteDialog(
    actions: List<CommandAction>,
    onDismiss: () -> Unit,
    onOpenIllust: (Long) -> Unit,
    onOpenNovel: (Long) -> Unit,
    onOpenUser: (Long) -> Unit,
    onOpenSeries: (Long) -> Unit,
    onOpenMangaSeries: (Long) -> Unit,
    onSearchKeyword: (String) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var selectedIndex by remember { mutableIntStateOf(0) }
    val focusRequester = remember { FocusRequester() }

    val trimmed = query.trim()
    val parsedLink = remember(trimmed) {
        if (trimmed.isEmpty()) null else PixivUrlParser.parse(trimmed)
    }
    val numericId = remember(trimmed) {
        if (parsedLink != null) null else parseNumericId(trimmed)
    }

    val openIllustLabel = numericId?.let { stringResource(R.string.cmd_open_illust, it) }
    val openNovelLabel = numericId?.let { stringResource(R.string.cmd_open_novel, it) }
    val openUserLabel = numericId?.let { stringResource(R.string.cmd_open_user, it) }
    val openSeriesLabel = numericId?.let { stringResource(R.string.cmd_open_series, it) }
    val linkAction = parsedLink?.let { link ->
        buildLinkCommand(
            link = link,
            onOpenIllust = onOpenIllust,
            onOpenNovel = onOpenNovel,
            onOpenUser = onOpenUser,
            onOpenSeries = onOpenSeries,
            onOpenMangaSeries = onOpenMangaSeries,
            onSearchKeyword = onSearchKeyword,
        )
    }
    val searchLabel = trimmed.takeIf { it.isNotEmpty() }?.let {
        stringResource(R.string.cmd_search_keyword, it.removePrefix("#"))
    }

    val displayedActions = remember(
        trimmed,
        actions,
        linkAction,
        numericId,
        openIllustLabel,
        openNovelLabel,
        openUserLabel,
        openSeriesLabel,
        searchLabel,
    ) {
        buildList {
            if (linkAction != null) add(linkAction)
            if (numericId != null) {
                add(
                    CommandAction(
                        id = "id_illust_$numericId",
                        title = openIllustLabel.orEmpty(),
                        icon = Icons.Filled.Image,
                        onRun = { onOpenIllust(numericId) },
                    ),
                )
                add(
                    CommandAction(
                        id = "id_novel_$numericId",
                        title = openNovelLabel.orEmpty(),
                        icon = Icons.AutoMirrored.Filled.MenuBook,
                        onRun = { onOpenNovel(numericId) },
                    ),
                )
                add(
                    CommandAction(
                        id = "id_user_$numericId",
                        title = openUserLabel.orEmpty(),
                        icon = Icons.Filled.Person,
                        onRun = { onOpenUser(numericId) },
                    ),
                )
                add(
                    CommandAction(
                        id = "id_series_$numericId",
                        title = openSeriesLabel.orEmpty(),
                        icon = Icons.Filled.CollectionsBookmark,
                        onRun = { onOpenSeries(numericId) },
                    ),
                )
            }
            val matched = if (trimmed.isEmpty()) {
                actions
            } else {
                val lower = trimmed.lowercase()
                actions.filter {
                    it.title.lowercase().contains(lower) ||
                        it.subtitle.orEmpty().lowercase().contains(lower) ||
                        it.keywords.lowercase().contains(lower)
                }
            }
            addAll(matched)
            if (trimmed.isNotEmpty() && parsedLink == null && searchLabel != null) {
                val kw = trimmed.removePrefix("#")
                add(
                    CommandAction(
                        id = "search_$kw",
                        title = searchLabel,
                        icon = if (trimmed.startsWith("#")) Icons.Filled.Tag else Icons.Filled.Search,
                        onRun = { onSearchKeyword(kw) },
                    ),
                )
            }
        }
    }

    LaunchedEffect(displayedActions.size) {
        selectedIndex = selectedIndex.coerceIn(0, (displayedActions.size - 1).coerceAtLeast(0))
    }

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    fun executeSelected() {
        val action = displayedActions.getOrNull(selectedIndex) ?: return
        onDismiss()
        action.onRun()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.lg)
                .widthIn(max = 560.dp)
                .onPreviewKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (event.key) {
                        Key.Escape -> {
                            onDismiss()
                            true
                        }
                        Key.DirectionDown -> {
                            if (displayedActions.isNotEmpty()) {
                                selectedIndex = (selectedIndex + 1) % displayedActions.size
                            }
                            true
                        }
                        Key.DirectionUp -> {
                            if (displayedActions.isNotEmpty()) {
                                selectedIndex = (selectedIndex - 1 + displayedActions.size) % displayedActions.size
                            }
                            true
                        }
                        Key.Enter, Key.NumPadEnter -> {
                            executeSelected()
                            true
                        }
                        else -> false
                    }
                },
            shape = AppShapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 6.dp,
            shadowElevation = 12.dp,
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                TextField(
                    value = query,
                    onValueChange = {
                        query = it
                        selectedIndex = 0
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester),
                    placeholder = {
                        Text(
                            text = stringResource(R.string.cmd_palette_placeholder),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.Search,
                            contentDescription = stringResource(R.string.cmd_palette_title),
                        )
                    },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Filled.Clear, contentDescription = null)
                            }
                        }
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { executeSelected() }),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                    ),
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                if (displayedActions.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(Spacing.xl),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.cmd_palette_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 360.dp)
                            .padding(vertical = Spacing.xs),
                    ) {
                        itemsIndexed(displayedActions, key = { _, item -> item.id }) { index, item ->
                            val selected = index == selectedIndex
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = Spacing.sm, vertical = 2.dp)
                                    .clip(AppShapes.card)
                                    .background(
                                        if (selected) MaterialTheme.colorScheme.secondaryContainer
                                        else Color.Transparent,
                                    )
                                    .clickable {
                                        onDismiss()
                                        item.onRun()
                                    }
                                    .padding(horizontal = Spacing.md, vertical = Spacing.smPlus),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                            ) {
                                Icon(
                                    imageVector = item.icon,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp),
                                    tint = if (selected) {
                                        MaterialTheme.colorScheme.onSecondaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                        color = if (selected) {
                                            MaterialTheme.colorScheme.onSecondaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (!item.subtitle.isNullOrBlank()) {
                                        Text(
                                            text = item.subtitle,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                if (!item.shortcut.isNullOrBlank()) {
                                    Text(
                                        text = item.shortcut,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier
                                            .clip(AppShapes.small)
                                            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                                            .padding(horizontal = Spacing.xsPlus, vertical = 2.dp),
                                    )
                                }
                            }
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                Text(
                    text = stringResource(R.string.cmd_palette_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.sm),
                )
            }
        }
    }
}

@Composable
private fun buildLinkCommand(
    link: PixivLink,
    onOpenIllust: (Long) -> Unit,
    onOpenNovel: (Long) -> Unit,
    onOpenUser: (Long) -> Unit,
    onOpenSeries: (Long) -> Unit,
    onOpenMangaSeries: (Long) -> Unit,
    onSearchKeyword: (String) -> Unit,
): CommandAction = when (link.type) {
    PixivLinkType.ILLUST -> CommandAction(
        id = "link_illust_${link.id}",
        title = stringResource(R.string.cmd_open_illust, link.id),
        icon = Icons.Filled.Image,
        onRun = { onOpenIllust(link.id) },
    )
    PixivLinkType.NOVEL -> CommandAction(
        id = "link_novel_${link.id}",
        title = stringResource(R.string.cmd_open_novel, link.id),
        icon = Icons.AutoMirrored.Filled.MenuBook,
        onRun = { onOpenNovel(link.id) },
    )
    PixivLinkType.USER -> CommandAction(
        id = "link_user_${link.id}",
        title = stringResource(R.string.cmd_open_user, link.id),
        icon = Icons.Filled.Person,
        onRun = { onOpenUser(link.id) },
    )
    PixivLinkType.SERIES -> CommandAction(
        id = "link_series_${link.id}",
        title = stringResource(R.string.cmd_open_series, link.id),
        icon = Icons.Filled.CollectionsBookmark,
        onRun = { onOpenSeries(link.id) },
    )
    PixivLinkType.MANGA_SERIES -> CommandAction(
        id = "link_manga_series_${link.id}",
        title = stringResource(R.string.cmd_open_manga_series, link.id),
        icon = Icons.Filled.CollectionsBookmark,
        onRun = { onOpenMangaSeries(link.id) },
    )
    PixivLinkType.TAG -> {
        val tag = link.tag.orEmpty()
        CommandAction(
            id = "link_tag_$tag",
            title = stringResource(R.string.cmd_search_keyword, tag),
            icon = Icons.Filled.Tag,
            onRun = { onSearchKeyword(tag) },
        )
    }
}
