package com.pixiv.reader.feature.fanbox.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.pixiv.reader.core.common.format.formatFileSize
import com.pixiv.reader.feature.fanbox.state.FanboxViewModel

@Composable
fun FanboxPostRoute(
    onBack: (() -> Unit)?,
    onOpenWeb: (String, String) -> Unit,
    onOpenImage: (String, String) -> Unit,
    viewModel: FanboxViewModel = hiltViewModel(),
) {
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.resume() }
    val context = LocalContext.current
    FanboxArticlePage(
        viewModel.session.postId.orEmpty(), viewModel.session.article, onBack, onOpenWeb,
        onOpenImage = { _, url, name -> onOpenImage(url, name) },
        onExternal = { context.openFanboxExternal(it) },
        formatBytes = ::formatFileSize,
    )
}

internal fun Context.openFanboxExternal(url: String) {
    runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
}
