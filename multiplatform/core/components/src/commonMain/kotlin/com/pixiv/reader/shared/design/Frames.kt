package com.pixiv.reader.shared.design

import androidx.compose.ui.graphics.ImageBitmap
import com.pixiv.reader.core.common.media.FrameBudget

interface Frames {
    val count: Int
    val budget: FrameBudget
    fun byteSize(image: ImageBitmap): Long
    fun duration(index: Int): Int
    suspend fun frame(index: Int): ImageBitmap
    fun close() = Unit
}
