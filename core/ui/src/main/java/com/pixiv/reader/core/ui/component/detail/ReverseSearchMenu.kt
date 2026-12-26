package com.pixiv.reader.core.ui.component.detail

import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import com.pixiv.reader.core.common.parse.ImageReverseSearch

/** 通用以图搜图菜单项（SauceNAO / Ascii2D），供作品详情与全屏查看器复用。 */
@Composable
fun ReverseSearchMenuItems(
    imageUrl: String?,
    onDismiss: () -> Unit,
    enabled: Boolean = true,
) {
    val context = LocalContext.current
    ReverseSearchItems(
        imageUrl, { ImageReverseSearch.saucenaoUrl(it) to ImageReverseSearch.ascii2dUrl(it) }, onDismiss, enabled,
    ) { targetUrl ->
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl))) }
    }
}
