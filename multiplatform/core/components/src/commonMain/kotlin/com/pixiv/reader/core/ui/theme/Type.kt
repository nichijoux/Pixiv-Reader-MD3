package com.pixiv.reader.core.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private fun typeStyle(size: Int, height: Int, weight: FontWeight) = TextStyle(
    fontFamily = FontFamily.Default,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = height.sp,
)

// 显式覆盖 M3 全部字阶，避免部分角色回退到默认行高和字重。
val Typography = Typography(
    displayLarge = typeStyle(57, 64, FontWeight.Bold),
    displayMedium = typeStyle(45, 52, FontWeight.Bold),
    displaySmall = typeStyle(30, 38, FontWeight.Bold),
    headlineLarge = typeStyle(32, 40, FontWeight.SemiBold),
    headlineMedium = typeStyle(24, 32, FontWeight.SemiBold),
    headlineSmall = typeStyle(22, 28, FontWeight.SemiBold),
    titleLarge = typeStyle(20, 28, FontWeight.SemiBold),
    titleMedium = typeStyle(16, 24, FontWeight.Medium),
    titleSmall = typeStyle(14, 20, FontWeight.Medium),
    bodyLarge = typeStyle(16, 24, FontWeight.Normal),
    bodyMedium = typeStyle(14, 20, FontWeight.Normal),
    bodySmall = typeStyle(12, 16, FontWeight.Normal),
    labelLarge = typeStyle(14, 20, FontWeight.Medium),
    labelMedium = typeStyle(12, 16, FontWeight.Medium),
    labelSmall = typeStyle(11, 16, FontWeight.Medium),
)
