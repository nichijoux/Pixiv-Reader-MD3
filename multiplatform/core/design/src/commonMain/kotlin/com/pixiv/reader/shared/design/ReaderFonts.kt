package com.pixiv.reader.shared.design

import androidx.compose.ui.text.font.FontFamily

/** 本机选取和保存字体。阅读偏好只记录字体类别，不包含文件路径或字节。 */
interface ReaderFonts {
    suspend fun currentFont(): FontFamily?
    suspend fun importFont(): FontFamily?
    suspend fun clearFont()
}
