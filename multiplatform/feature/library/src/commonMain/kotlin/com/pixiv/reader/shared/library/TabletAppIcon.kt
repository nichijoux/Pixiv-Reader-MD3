package com.pixiv.reader.shared.library

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.painter.Painter
import com.pixiv.reader.feature.onboarding.images.Res
import com.pixiv.reader.feature.onboarding.images.ic_launcher_background
import com.pixiv.reader.feature.onboarding.images.ic_launcher_foreground
import org.jetbrains.compose.resources.painterResource

/** 和平板默认圆形遮罩一致，从 Android 自适应图标两层的 108dp 画布中取中央 72dp。 */
@Composable
internal fun tabletAppIcon(): Painter {
    val background = painterResource(Res.drawable.ic_launcher_background)
    val foreground = painterResource(Res.drawable.ic_launcher_foreground)
    return remember(background, foreground) {
        object : Painter() {
            override val intrinsicSize = Size(72f, 72f)
            override fun DrawScope.onDraw() {
                val mask = Path().apply { addOval(Rect(Offset.Zero, size)) }
                clipPath(mask) {
                    // 按实际需要的像素绘制两层，避免放大已栅格化的小图。
                    inset(horizontal = -size.width / 4f, vertical = -size.height / 4f) {
                        with(background) { draw(size) }
                        with(foreground) { draw(size) }
                    }
                }
            }
        }
    }
}
