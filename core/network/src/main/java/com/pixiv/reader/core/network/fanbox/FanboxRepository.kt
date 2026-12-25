package com.pixiv.reader.core.network.fanbox

import android.util.Log
import com.google.gson.Gson
import com.pixiv.api.model.FanboxPost
import com.pixiv.api.model.FanboxPostDetailResponse
import com.pixiv.api.network.FanboxApi
import java.net.URLEncoder
import com.pixiv.reader.core.network.session.PixivRepository
import com.pixiv.reader.core.network.session.WebSite
import javax.inject.Inject
import javax.inject.Singleton

/** FANBOX 数据仓库：聚合 OkHttp 只读接口与无屏 WebView 正文通道。 */
@Singleton
class FanboxRepository @Inject constructor(
    private val fanboxApi: FanboxApi,
    private val webBridge: FanboxWebBridge,
    private val pixiv: PixivRepository,
) : FanboxSource {

    private var lastVersion: Long? = null

    @Synchronized
    fun sessionVersion(): Long {
        val credential = fanboxSession(FanboxHeaderInterceptor.currentCookie())
        val current = pixiv.siteVersion(WebSite.FANBOX, credential)
        val changed = lastVersion != null && lastVersion != current
        lastVersion = current
        if (changed) webBridge.release()
        return current
    }

    override suspend fun posts(cursor: String?): FanboxFeedPage? {
        val owner = sessionVersion()
        return fanboxApi.homePosts(hasSession(), cursor)?.takeIf { owner == sessionVersion() }
    }

    override suspend fun creators() = request { fanboxApi.recommendedCreators() }

    override suspend fun article(postId: String) = request { fanboxApi.readArticle(postId, ::fetchPostInfo) }

    override suspend fun plans(creator: String) = request { fanboxApi.creatorPlans(creator) }

    override suspend fun replies(postId: String) = request { fanboxApi.readOnlyReplies(postId) }

    private suspend fun <T> request(fetch: suspend () -> T): T {
        val owner = sessionVersion()
        return fetch().also { if (owner != sessionVersion()) throw FanboxLoginRequired() }
    }

    /** 检查本地 FANBOXSESSID；存在不代表未过期，401 由调用方引导重登。 */
    fun hasSession(): Boolean = FanboxHeaderInterceptor.hasSession()

    /** 经无屏 WebView 拉取带正文的 `post.info`；CF 拦截、超时或解析失败返回 null，调用方应退回 [FanboxApi.postGet]。 */
    private suspend fun fetchPostInfo(postId: String): FanboxPost? {
        val encodedId = URLEncoder.encode(postId, "UTF-8")
        val raw = webBridge.get("${FANBOX_API_BASE}post.info?postId=$encodedId") ?: return null
        return runCatching {
            gson.fromJson(raw, FanboxPostDetailResponse::class.java).body?.post
        }.getOrElse {
            Log.w(TAG, "FANBOX 正文解析失败")
            null
        }
    }

    companion object {
        private const val TAG = "FanboxRepository"

        const val FANBOX_API_BASE = "https://api.fanbox.cc/"
    }
}

private val gson by lazy { Gson() }
