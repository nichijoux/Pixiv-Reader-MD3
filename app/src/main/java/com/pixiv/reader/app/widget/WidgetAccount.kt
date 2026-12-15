package com.pixiv.reader.app.widget

import com.pixiv.api.auth.SessionManager

internal data class WidgetAccount(val uid: Long, val generation: Long) {
    fun ownsCache(ownerUid: Long): Boolean = uid == ownerUid

    companion object {
        const val UNKNOWN_OWNER = -1L

        fun from(manager: SessionManager): WidgetAccount {
            val snapshot = manager.snapshot()
            return WidgetAccount(snapshot.account?.user?.id ?: 0L, snapshot.generation)
        }
    }
}
