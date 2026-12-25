package com.pixiv.reader.core.network.session

import com.pixiv.reader.core.common.media.ImageRequests
import com.pixiv.reader.core.interaction.InteractionVersion
import ceui.pixiv.login.VerifierStore
import com.google.gson.Gson
import com.pixiv.api.PixivApi
import com.pixiv.api.auth.SessionManager
import com.pixiv.api.network.AppApi
import com.pixiv.api.network.PixivWebApi
import com.tencent.mmkv.MMKV
import javax.inject.Inject
import javax.inject.Singleton
import okhttp3.Call
import com.pixiv.reader.core.network.fanbox.FANBOX_SESSION_KEY
import com.pixiv.reader.core.network.fanbox.FanboxHeaderInterceptor
import com.pixiv.reader.core.network.fanbox.fanboxSession
import okhttp3.OkHttpClient

/**
 * API 统一出口：app-api（作品/用户/评论/收藏等）/ webApi（网页接口，补 app-api 没有的能力）/
 * imageClient（带 pixiv Referer 的图片 client，否则 403；Coil 于 PixivApp 注入）。
 */
@Singleton
class PixivRepository @Inject constructor(
    private val session: SessionManager,
    private val verifierStore: VerifierStore,
    private val sessionEvents: SessionEvents,
    private val mmkv: MMKV,
) {
    private val settingsKey = "pixiv_network_v1"
    var settings = runCatching {
        Gson().fromJson(mmkv.decodeString(settingsKey), NetworkSettings::class.java)?.also { it.build() }
    }.getOrNull() ?: NetworkSettings()
        private set

    @Volatile
    var pixivApi = createClient(settings)
        private set

    private fun createClient(settings: NetworkSettings) = PixivApi.create(
        session = session,
        verifierStore = verifierStore,
        network = settings.build(),
        onInvalidRefreshToken = sessionEvents::notifyInvalidated,
    )

    @Synchronized
    fun applyNetwork(value: NetworkSettings) {
        val next = createClient(value)
        check(mmkv.encode(settingsKey, Gson().toJson(value)))
        settings = value
        imageClient = authenticatedImages(next.imageClient)
        pixivApi = next
    }

    val imageRequests = ImageRequests()
    val imageCalls = Call.Factory { imageClient.newCall(it) }

    fun interactionVersion(): InteractionVersion {
        val client = pixivApi
        return InteractionVersion(client.session.snapshot().generation, client)
    }

    val api: AppApi get() = pixivApi.api
    val webApi: PixivWebApi get() = pixivApi.webApi
    @Volatile
    var imageClient = authenticatedImages(pixivApi.imageClient)
        private set

    private fun authenticatedImages(client: OkHttpClient) = client.newBuilder()
        .addNetworkInterceptor { chain ->
            val request = chain.request()
            val url = request.url
            if (!url.isHttps || url.host != "downloads.fanbox.cc" || url.port != 443) {
                return@addNetworkInterceptor chain.proceed(request)
            }
            val builder = request.newBuilder().header("Referer", FanboxHeaderInterceptor.FANBOX_URL)
            fanboxSession(FanboxHeaderInterceptor.currentCookie())?.let {
                builder.header("Cookie", "$FANBOX_SESSION_KEY=$it")
            }
            chain.proceed(builder.build())
        }.build()

    /** pixiv 网页写操作要求 x-csrf-token 头；无会话或 Cookie 中无该键返回 null。 */
    fun csrfToken(): String? = webSessionToken(pixivApi.session.cookie())
}
