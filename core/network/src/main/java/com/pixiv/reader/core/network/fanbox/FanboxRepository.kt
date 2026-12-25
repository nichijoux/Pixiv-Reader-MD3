package com.pixiv.reader.core.network.fanbox

import android.util.Log
import com.google.gson.Gson
import com.pixiv.api.model.FanboxPost
import com.pixiv.api.model.FanboxPostDetailResponse
import com.pixiv.api.network.FanboxApi
import java.net.URLEncoder
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

/** FANBOX 数据仓库：聚合 OkHttp 只读接口与无屏 WebView 正文通道。 */
@Singleton
class FanboxRepository @Inject constructor(
    private val fanboxApi: FanboxApi,
    private val webBridge: FanboxWebBridge,
) {

    val api: FanboxApi get() = fanboxApi

    private var sessionStamp: ByteArray? = null
    private var version = 0L

    // WebView 可能在另一个页面换登录。只保留会话标记的内存摘要，旧页面不能复用前一登录的正文。
    @Synchronized
    fun sessionVersion(): Long {
        val stamp = fanboxSession(FanboxHeaderInterceptor.currentCookie())?.let {
            MessageDigest.getInstance("SHA-256").digest(it.toByteArray())
        }
        if (!stamp.contentEquals(sessionStamp)) {
            sessionStamp = stamp
            version++
        }
        return version
    }

    suspend fun posts(cursor: String?): FanboxFeedPage? {
        val owner = sessionVersion()
        return fanboxApi.homePosts(hasSession(), cursor)?.takeIf { owner == sessionVersion() }
    }

    suspend fun creators(): List<FanboxCreatorPreview> {
        val owner = sessionVersion()
        return fanboxApi.recommendedCreators().also { check(owner == sessionVersion()) }
    }

    /** 检查本地 FANBOXSESSID；存在不代表未过期，401 由调用方引导重登。 */
    fun hasSession(): Boolean = FanboxHeaderInterceptor.hasSession()

    /** 经无屏 WebView 拉取带正文的 `post.info`；CF 拦截、超时或解析失败返回 null，调用方应退回 [FanboxApi.postGet]。 */
    suspend fun fetchPostInfo(postId: String): FanboxPost? {
        val encodedId = URLEncoder.encode(postId, "UTF-8")
        val raw = webBridge.get("${FANBOX_API_BASE}post.info?postId=$encodedId") ?: return null
        return runCatching {
            gson.fromJson(raw, FanboxPostDetailResponse::class.java).body?.post
        }.getOrElse {
            Log.w(TAG, "fetchPostInfo 解析失败 postId=$postId: $it")
            null
        }
    }

    companion object {
        private const val TAG = "FanboxRepository"

        const val FANBOX_API_BASE = "https://api.fanbox.cc/"
    }
}

private val gson by lazy { Gson() }
