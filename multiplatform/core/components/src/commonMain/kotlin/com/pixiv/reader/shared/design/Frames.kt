package com.pixiv.reader.shared.design

import androidx.compose.ui.graphics.ImageBitmap

interface Frames {
    val count: Int
    fun duration(index: Int): Int
    suspend fun frame(index: Int): ImageBitmap
    fun close() = Unit
}
