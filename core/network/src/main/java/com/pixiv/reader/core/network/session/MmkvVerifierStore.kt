package com.pixiv.reader.core.network.session

import ceui.pixiv.login.VerifierStore
import com.tencent.mmkv.MMKV

/**
 * PKCE verifier 持久化（应对登录页跳转期间进程被杀）。
 */
class MmkvVerifierStore(private val mmkv: MMKV, now: () -> Long = System::currentTimeMillis) : VerifierStore {
    private var webOnly = false
    private var owner = 0L
    private val attempts = LoginAttempts(mmkv, {
        mmkv.decodeString(KEY_VERIFIER)?.let {
            PendingLogin(it, mmkv.decodeLong(KEY_TIME, -1L), mmkv.decodeBool(KEY_WEB))
        }
    }, { pending ->
        // 先使旧值失效，最后才发布新值，进程被杀时不能用新时间续期旧请求。
        mmkv.removeValueForKey(KEY_VERIFIER)
        if (pending == null) {
            mmkv.removeValuesForKeys(arrayOf(KEY_TIME, KEY_WEB, KEY_OWNER))
        } else {
            check(mmkv.encode(KEY_TIME, pending.issued))
            check(mmkv.encode(KEY_WEB, pending.webOnly))
            check(mmkv.encode(KEY_OWNER, owner))
            check(mmkv.encode(KEY_VERIFIER, pending.verifier))
        }
    }, now)

    internal fun start(uid: Long, web: Boolean, url: () -> String): String = synchronized(mmkv) {
        owner = uid
        webOnly = web
        try {
            url()
        } finally {
            owner = 0L
            webOnly = false
        }
    }

    internal fun reply(uid: Long, value: String): LoginReply? = synchronized(mmkv) {
        if (!mmkv.containsKey(KEY_VERIFIER)) return null
        if (uid != mmkv.decodeLong(KEY_OWNER)) {
            clear()
            return null
        }
        val web = mmkv.decodeBool(KEY_WEB)
        attempts.reply(value).takeUnless { it == LoginReply.Invalid || (web && it != LoginReply.Web) }
    }

    override fun save(verifier: String) = synchronized(mmkv) { attempts.begin(verifier, webOnly) }

    override fun load(): String? = attempts.current()?.verifier

    override fun clear() = attempts.cancel()

    companion object {
        private const val KEY_TIME = "pkce_issued"
        private const val KEY_OWNER = "pkce_owner"
        private const val KEY_WEB = "pkce_web_only"
        private const val KEY_VERIFIER = "pkce_verifier"
    }
}
