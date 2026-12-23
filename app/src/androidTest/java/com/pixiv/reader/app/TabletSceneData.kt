package com.pixiv.reader.app

/** 三个平台共用的离线输入，所有图像均取自项目内置的外观预览。 */
internal object TabletSceneData {
    const val WIDTH = 1280
    const val HEIGHT = 800
    const val AUTHOR = "Sora"
    const val CAPTION = "风吹过的夜晚"
    const val AUTHOR_ID = 123L
    const val ART_WIDTH = 600
    val topics = listOf("蓝色", "星空", "夏日", "花", "海")
    val tags = listOf("夜空", "海边")
    val entries = List(36) { index ->
        Entry(
            id = index + 1L,
            title = "星空与海 · ${index + 1}",
            height = 420 + index % 4 * 120,
            night = index % 3 == 1 || index % 5 == 3,
            pages = if (index == 0) 2 else 1,
        )
    }

    data class Entry(val id: Long, val title: String, val height: Int, val night: Boolean, val pages: Int)
}
