package com.pixiv.reader.core.download

import com.pixiv.reader.core.common.format.IllustFileNameTemplate
import com.pixiv.reader.core.common.format.renderIllustAuthorFolder
import com.pixiv.reader.core.common.format.renderIllustFileName

data class IllustDownloadConfig(
    val folderByAuthor: Boolean = false,
    val fileNameTemplate: String = IllustFileNameTemplate.DEFAULT,
) {
    fun authorFolder(name: String?, id: Long?): String? =
        if (folderByAuthor) renderIllustAuthorFolder(name, id) else null

    fun fileName(
        title: String,
        author: String?,
        authorId: Long?,
        id: Long,
        page: Int,
        count: Int,
        date: String?,
        favorites: Int?,
        extension: String,
    ) = renderIllustFileName(
        fileNameTemplate.ifBlank { IllustFileNameTemplate.DEFAULT }, title, author, authorId, id,
        page, count, date, favorites, extension,
    )
}
