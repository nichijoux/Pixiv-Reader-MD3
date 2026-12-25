package com.pixiv.reader.core.network.model

const val PIXIV_MESSAGES_URL = "https://www.pixiv.net/message.php"

/** 保留分组与普通通知的区别。groupUnread 为 null 表示普通通知。 */
data class InboxItem(
    val id: Long,
    val text: String,
    val avatar: String?,
    val cover: String?,
    val createdAt: String?,
    val isRead: Boolean,
    val target: String?,
    val groupTitle: String? = null,
    val groupUnread: Boolean? = null,
)
