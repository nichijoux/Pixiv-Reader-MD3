package com.pixiv.reader.core.datastore

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

class AccountFlag(val name: String, val default: Boolean = false) {
    companion object {
        val RankingMultiPageOnly = AccountFlag("ranking_multi_page_only")
    }
}

// 只承载无需启动同步、系统操作或备份的开关。创建时固定账号，异步写回不再查询当前登录者。
class AccountFlags(
    private val uid: Long,
    private val read: (String) -> Flow<Boolean?>,
    private val write: suspend (String, Boolean) -> Unit,
) {
    private val guest = if (uid > 0) null else MutableStateFlow(emptyMap<String, Boolean>())

    private fun key(flag: AccountFlag) = "flag:$uid:${flag.name}"

    fun observe(flag: AccountFlag): Flow<Boolean> =
        (guest?.map { it[flag.name] } ?: read(key(flag))).map { it ?: flag.default }.distinctUntilChanged()

    suspend fun set(flag: AccountFlag, value: Boolean) {
        if (guest == null) write(key(flag), value)
        else guest.update { it + (flag.name to value) }
    }
}
