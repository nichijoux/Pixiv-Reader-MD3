package com.pixiv.reader.core.network.session

import java.security.MessageDigest
import java.util.EnumMap

internal enum class WebSite { PIXIV, FANBOX }

/** 只留下内存摘要。A → B → A 重新授权也不能恢复旧页面的访问资格。 */
internal class SiteSessions {
    private class Stamp(val owner: Long, val signature: ByteArray?, val version: Long)
    private val stamps = EnumMap<WebSite, Stamp>(WebSite::class.java)
    private val digest = MessageDigest.getInstance("SHA-256")

    @Synchronized
    fun observe(site: WebSite, generation: Long, credential: String?): Long {
        val signature = credential?.takeIf(String::isNotBlank)?.let { digest.digest(it.toByteArray()) }
        val old = stamps[site]
        if (old != null && old.owner == generation && signature.contentEquals(old.signature)) return old.version
        val version = if (old == null) 0L else old.version + 1
        stamps[site] = Stamp(generation, signature, version)
        return version
    }

    @Synchronized
    operator fun get(site: WebSite) = stamps[site]?.version ?: 0L
}
