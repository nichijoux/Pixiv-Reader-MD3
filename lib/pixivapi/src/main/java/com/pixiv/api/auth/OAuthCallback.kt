package com.pixiv.api.auth

import java.net.URI
import java.net.URLDecoder

/** 格式错误时保留待处理请求，明确拒绝时才消费它。 */
class OAuthCallback private constructor(val code: String?) {
    companion object {
        fun parse(value: String): OAuthCallback? {
            if (value.length !in 1..8192) return null
            return runCatching {
                val uri = URI(value)
                if (uri.scheme != "pixiv" || uri.rawAuthority != "account" || uri.rawPath != "/login" ||
                    uri.rawFragment != null) return null
                val fields = uri.rawQuery?.split('&') ?: return null
                val field = fields.mapNotNull {
                    val key = URLDecoder.decode(it.substringBefore('='), "UTF-8")
                    if (key != "code" && key != "error") null
                    else key to URLDecoder.decode(it.substringAfter('=', ""), "UTF-8")
                }.singleOrNull() ?: return null
                if (field.second.isBlank() || field.second.any {
                        it.isISOControl() || it.isWhitespace() || it == '\uFFFD'
                    }) return null
                OAuthCallback(field.second.takeIf { field.first == "code" })
            }.getOrNull()
        }
    }
}
