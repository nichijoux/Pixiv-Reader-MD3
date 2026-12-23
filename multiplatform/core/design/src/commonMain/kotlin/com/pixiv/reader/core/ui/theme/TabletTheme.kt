package com.pixiv.reader.core.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.pixiv.reader.shared.design.LocalTabletFonts

// 正文字体设置独立于界面字阶，缺失中日文字形时才启用后备字体。
val LocalCjkFallback = staticCompositionLocalOf<FontFamily?> { null }

internal val LightColors = lightColorScheme(
    primary = Primary,
    onPrimary = OnPrimary,
    primaryContainer = PrimaryContainer,
    onPrimaryContainer = OnPrimaryContainer,
    secondary = Secondary,
    onSecondary = OnSecondary,
    secondaryContainer = SecondaryContainer,
    onSecondaryContainer = OnSecondaryContainer,
    tertiary = Tertiary,
    onTertiary = OnTertiary,
    tertiaryContainer = TertiaryContainer,
    onTertiaryContainer = OnTertiaryContainer,
    error = Error,
    onError = OnError,
    errorContainer = ErrorContainer,
    onErrorContainer = OnErrorContainer,
    background = Background,
    onBackground = OnBackground,
    surface = Surface,
    onSurface = OnSurface,
    surfaceVariant = SurfaceVariant,
    onSurfaceVariant = OnSurfaceVariant,
    outline = Outline,
    outlineVariant = OutlineVariant,
    // M3 容器/反向角色：显式定义避免落到 M3 基线紫灰，保持蓝调中性同相
    surfaceDim = SurfaceDim,
    surfaceBright = SurfaceBright,
    surfaceContainerLowest = SurfaceContainerLowest,
    surfaceContainerLow = SurfaceContainerLow,
    surfaceContainer = SurfaceContainer,
    surfaceContainerHigh = SurfaceContainerHigh,
    surfaceContainerHighest = SurfaceContainerHighest,
    surfaceTint = SurfaceTint,
    inverseSurface = InverseSurface,
    inverseOnSurface = InverseOnSurface,
    inversePrimary = InversePrimary,
)

internal val DarkColors = darkColorScheme(
    primary = DarkPrimary,
    onPrimary = DarkOnPrimary,
    primaryContainer = DarkPrimaryContainer,
    onPrimaryContainer = DarkOnPrimaryContainer,
    secondary = DarkSecondary,
    onSecondary = DarkOnSecondary,
    secondaryContainer = DarkSecondaryContainer,
    onSecondaryContainer = DarkOnSecondaryContainer,
    tertiary = DarkTertiary,
    onTertiary = DarkOnTertiary,
    tertiaryContainer = DarkTertiaryContainer,
    onTertiaryContainer = DarkOnTertiaryContainer,
    error = DarkError,
    onError = DarkOnError,
    errorContainer = DarkErrorContainer,
    onErrorContainer = DarkOnErrorContainer,
    // 补全深色中性角色：此前缺失时静态深色会落到 M3 基线默认值
    background = DarkBackground,
    onBackground = DarkOnBackground,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkOnSurfaceVariant,
    outline = DarkOutline,
    outlineVariant = DarkOutlineVariant,
    surfaceDim = DarkSurfaceDim,
    surfaceBright = DarkSurfaceBright,
    surfaceContainerLowest = DarkSurfaceContainerLowest,
    surfaceContainerLow = DarkSurfaceContainerLow,
    surfaceContainer = DarkSurfaceContainer,
    surfaceContainerHigh = DarkSurfaceContainerHigh,
    surfaceContainerHighest = DarkSurfaceContainerHighest,
    surfaceTint = DarkSurfaceTint,
    inverseSurface = DarkInverseSurface,
    inverseOnSurface = DarkInverseOnSurface,
    inversePrimary = DarkInversePrimary,
)

/** M3 组件默认形状收敛到 Expressive 圆角，与 [AppShapes] 同一档位。 */
private val ExpressiveShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PixivReaderTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme: ColorScheme = if (darkTheme) DarkColors else LightColors
    val extendedColors = if (darkTheme) DarkExtendedColors else LightExtendedColors
    val fonts = LocalTabletFonts.current
    val type = remember(fonts) {
        if (fonts == null) Typography else Typography.copy(
            displayLarge = Typography.displayLarge.copy(fontFamily = fonts.latin, platformStyle = fonts.platform),
            displayMedium = Typography.displayMedium.copy(fontFamily = fonts.latin, platformStyle = fonts.platform),
            displaySmall = Typography.displaySmall.copy(fontFamily = fonts.latin, platformStyle = fonts.platform),
            headlineLarge = Typography.headlineLarge.copy(fontFamily = fonts.latin, platformStyle = fonts.platform),
            headlineMedium = Typography.headlineMedium.copy(fontFamily = fonts.latin, platformStyle = fonts.platform),
            headlineSmall = Typography.headlineSmall.copy(fontFamily = fonts.latin, platformStyle = fonts.platform),
            titleLarge = Typography.titleLarge.copy(fontFamily = fonts.latin, platformStyle = fonts.platform),
            titleMedium = Typography.titleMedium.copy(fontFamily = fonts.latin, platformStyle = fonts.platform),
            titleSmall = Typography.titleSmall.copy(fontFamily = fonts.latin, platformStyle = fonts.platform),
            bodyLarge = Typography.bodyLarge.copy(fontFamily = fonts.latin, platformStyle = fonts.platform),
            bodyMedium = Typography.bodyMedium.copy(fontFamily = fonts.latin, platformStyle = fonts.platform),
            bodySmall = Typography.bodySmall.copy(fontFamily = fonts.latin, platformStyle = fonts.platform),
            labelLarge = Typography.labelLarge.copy(fontFamily = fonts.latin, platformStyle = fonts.platform),
            labelMedium = Typography.labelMedium.copy(fontFamily = fonts.latin, platformStyle = fonts.platform),
            labelSmall = Typography.labelSmall.copy(fontFamily = fonts.latin, platformStyle = fonts.platform),
        )
    }

    CompositionLocalProvider(LocalExtendedColors provides extendedColors) {
        MaterialExpressiveTheme(
            colorScheme = colorScheme,
            // M3 组件默认动画走 spring 物理曲线；显式 tween 的自定义动画不受影响
            motionScheme = MotionScheme.expressive(),
            shapes = ExpressiveShapes,
            typography = type,
            content = content,
        )
    }
}
