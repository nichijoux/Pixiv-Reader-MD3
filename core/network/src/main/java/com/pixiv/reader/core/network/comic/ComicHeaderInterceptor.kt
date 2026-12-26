package com.pixiv.reader.core.network.comic

import android.webkit.CookieManager
import com.pixiv.reader.core.network.COMIC_ORIGIN
import com.pixiv.reader.core.network.SiteEndpoint
import okhttp3.Interceptor
import okhttp3.Response

/**
 * COMIC 站点请求头拦截器：仅向 HTTPS comic.pixiv.net 注入浏览器 UA、Referer/Origin 与
 * `X-Requested-With: pixivcomic`（缺一会被 WAF 403），并从 WebView [CookieManager] 现取 Cookie
 * （v1 免费内容为空，为后续站内 WebView 登录付费章节预留）。
 */
class ComicHeaderInterceptor : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response =
        chain.proceed(SiteEndpoint.COMIC.prepare(chain.request(), allowCdn = true, cookie = ::currentCookie))

    companion object {
        const val COMIC_URL = "$COMIC_ORIGIN/"

        private fun currentCookie(): String? =
            runCatching { CookieManager.getInstance().getCookie(COMIC_ORIGIN) }.getOrNull()
    }
}
