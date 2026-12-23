package com.pixiv.reader.shared.design

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.pixiv.reader.core.ui.theme.*
import com.pixiv.reader.shared.resources.*
import org.jetbrains.compose.resources.stringResource
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import org.jetbrains.compose.resources.StringResource

@Composable
fun Action(icon: ImageVector, label: StringResource, enabled: Boolean = true, click: () -> Unit) {
    IconButton(onClick = click, enabled = enabled) { Icon(icon, stringResource(label)) }
}

@Composable
fun BackButton(onBack: () -> Unit = LocalApp.current.back) =
    Action(Icons.AutoMirrored.Filled.ArrowBack, Res.string.core_cd_back, click = onBack)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PageBar(
    label: String,
    onBack: (() -> Unit)?,
    actions: @Composable RowScope.() -> Unit = {},
) {
    TopAppBar(
        title = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        navigationIcon = { if (onBack != null) BackButton(onBack) },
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
    Box(modifier.fillMaxSize(), Alignment.Center) {
        Column(Modifier.padding(Spacing.xl), horizontalAlignment = Alignment.CenterHorizontally) {
            if (loading) CircularProgressIndicator(Modifier.size(Sizes.s32)) else {
                Text(stringResource(label), style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (retry != null) TextButton(onClick = retry) { Text(stringResource(Res.string.retry)) }
            }
        }
    }
}
