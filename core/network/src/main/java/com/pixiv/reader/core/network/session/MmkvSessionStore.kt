package com.pixiv.reader.core.network.session

import com.pixiv.api.auth.SessionStore
import com.pixiv.api.model.AccountResponse
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.tencent.mmkv.MMKV

class MmkvSessionStore internal constructor(
    private val read: (String) -> String?,
    private val write: (String, String) -> Boolean,
    private val remove: (String) -> Unit,
) : SessionStore {
    constructor(mmkv: MMKV) : this(mmkv::decodeString, mmkv::encode, mmkv::removeValueForKey)

    private val gson = Gson()

    private fun readSessions(): JsonObject {
        val json = read(KEY_SESSIONS)
        if (json != null) {
            return runCatching { gson.fromJson(json, JsonObject::class.java) }.getOrNull() ?: JsonObject()
        }
        val legacy = read(KEY_ACCOUNT) ?: return JsonObject()
        return runCatching {
            val account = gson.fromJson(legacy, AccountResponse::class.java)
            JsonObject().apply { putAccount(account) }
        }.getOrElse { JsonObject() }
    }

    private fun JsonObject.putAccount(account: AccountResponse) {
        val uid = requireNotNull(account.user?.id).also { require(it > 0L) }.toString()
        add(uid, gson.toJsonTree(account))
        addProperty(ACTIVE, uid)
    }

    private fun persist(sessions: JsonObject) {
        check(write(KEY_SESSIONS, sessions.toString()))
        remove(KEY_ACCOUNT)
    }

    override fun loadAccount(): AccountResponse? = readSessions().let { sessions ->
        val uid = sessions.get(ACTIVE)?.asString ?: return null
        sessions.account(uid)
    }

    private fun JsonObject.account(uid: String): AccountResponse? = runCatching {
        gson.fromJson(get(uid), AccountResponse::class.java)?.takeIf {
            it.user?.id?.toString() == uid && !it.access_token.isNullOrBlank()
        }
    }.getOrNull()

    override fun loadAccounts(): List<AccountResponse> = readSessions().let { sessions ->
        sessions.keySet().filter { it != ACTIVE }.mapNotNull { sessions.account(it) }
    }

    override fun saveAccount(account: AccountResponse) {
        val sessions = readSessions()
        if (sessions.get(ACTIVE)?.asString != account.user?.id?.toString()) remove(KEY_COOKIE)
        sessions.putAccount(account)
        persist(sessions)
    }

    override fun getCookie(): String = read(KEY_COOKIE).orEmpty()

    override fun clear() {
        val sessions = readSessions()
        sessions.remove(ACTIVE)?.asString?.let { sessions.remove(it) }
        persist(sessions)
        remove(KEY_COOKIE)
    }

    companion object {
        private const val ACTIVE = "active"
        private const val KEY_SESSIONS = "session_accounts_v2"
        private const val KEY_ACCOUNT = "session_account"
        private const val KEY_COOKIE = "web_cookie"
    }
}
