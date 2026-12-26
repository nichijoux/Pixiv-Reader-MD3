package com.pixiv.reader.core.data

class CsrfUnavailableException : IllegalStateException("csrf token unavailable")

interface UserBlocks {
    suspend fun isUserBlocked(id: Long): Boolean?
    suspend fun changeUserBlock(id: Long, blocked: Boolean)
}
