package com.pixiv.reader.core.network.model

import com.pixiv.api.model.NotificationItem

fun NotificationItem.toInboxItem() = InboxItem(
    id, content?.text.orEmpty(), content?.left_image, content?.right_image, created_datetime,
    is_read, target_url, view_more?.title, view_more?.unread_exists,
)
