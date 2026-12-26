package com.pixiv.reader.shared.design

import com.pixiv.reader.core.ui.component.feedback.EmptyBox
import com.pixiv.reader.core.ui.component.feedback.ErrorBox
import com.pixiv.reader.core.ui.component.feedback.LoadingBox
import com.pixiv.reader.core.ui.component.layout.BackIconButton
import com.pixiv.reader.core.ui.component.layout.BackTopAppBar
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import org.jetbrains.compose.resources.StringResource

@Composable
fun Action(icon: ImageVector, label: StringResource, enabled: Boolean = true, click: () -> Unit) {
    IconButton(onClick = click, enabled = enabled) { Icon(icon, stringResource(label)) }
}

@Composable
fun BackButton(onBack: () -> Unit = LocalApp.current.back) =
    BackIconButton(onClick = onBack)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PageBar(
    label: String,
    onBack: (() -> Unit)?,
    actions: @Composable RowScope.() -> Unit = {},
) {
    if (onBack != null) BackTopAppBar(label, onBack, singleLineOverflow = TextOverflow.Ellipsis, actions = actions)
    else TopAppBar(
        title = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        actions = actions,
    )
}

@Composable
fun Feedback(
    label: StringResource,
    loading: Boolean = false,
    retry: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    when {
        loading -> LoadingBox(modifier)
        retry != null -> ErrorBox(stringResource(label), retry, modifier)
        else -> EmptyBox(stringResource(label), modifier)
    }
}
