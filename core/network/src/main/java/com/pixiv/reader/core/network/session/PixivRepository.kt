package com.pixiv.reader.core.network.session

import com.pixiv.reader.core.common.media.ImageRequests
import com.pixiv.reader.core.interaction.InteractionVersion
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
    internal val verifierStore: MmkvVerifierStore,
    private val sessionEvents: SessionEvents,
    private val mmkv: MMKV,
) {
    private val settingsKey = "pixiv_network_v1"
    private val gson = Gson()
    private val sites = SiteSessions()
    private class Connection(
        val revision: SessionVersion,
        val settings: NetworkSettings,
        val api: PixivApi,
        val images: OkHttpClient,
    )

    @Volatile
    private var active = connect(
        runCatching {
            gson.fromJson(mmkv.decodeString(settingsKey), NetworkSettings::class.java)?.normalized()?.also { it.build() }
        }.getOrNull() ?: NetworkSettings(),
        SessionVersion(session.snapshot().generation),
    )

    internal val revision get() = active.revision
    val settings get() = active.settings
    val pixivApi get() = active.api
    val imageClient get() = active.images

    private fun connect(settings: NetworkSettings, revision: SessionVersion): Connection {
        val owner = PinnedSession(session, revision, this, { active.revision == revision })
        val api = PixivApi.create(
            session = session,
            requestSession = owner,
            verifierStore = verifierStore,
            network = settings.build(),
            onInvalidRefreshToken = {
                accountChanged()
                sessionEvents.notifyInvalidated()
            },
        )
        return Connection(revision, settings, api, authenticatedImages(api.imageClient))
    }

    @Synchronized
    internal fun accountChanged() {
        val generation = session.snapshot().generation
        if (revision.generation != generation) replace(connect(settings, revision.reconnect(generation)))
    }

    @Synchronized
    fun applyNetwork(value: NetworkSettings) {
        val normalized = value.normalized()
        if (normalized == settings) return
        val next = if (normalized.form().changedFrom(settings.form())) {
            connect(normalized, revision.reconnect(session.snapshot().generation))
        } else {
            Connection(revision, normalized, active.api, active.images)
        }
        check(mmkv.encode(settingsKey, gson.toJson(normalized)))
        if (next.api === active.api) active = next else replace(next)
    }

    private fun replace(next: Connection) {
        val previous = active
        active = next
        previous.api.cancelRequests()
        previous.images.dispatcher.cancelAll()
        previous.images.connectionPool.evictAll()
    }

    val imageRequests = ImageRequests()
    val imageCalls = Call.Factory { imageClient.newCall(it) }

    fun interactionVersion(): InteractionVersion {
        val current = active
        return InteractionVersion(current.revision.generation, current.api)
    }

    val api: AppApi get() = pixivApi.api
    val webApi: PixivWebApi get() = pixivApi.webApi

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

    internal fun siteVersion(site: WebSite, credential: String?) =
        sites.observe(site, session.snapshot().generation, credential)

    fun webSessionGuard(): () -> Boolean {
        val owner = revision
        val version = siteVersion(WebSite.PIXIV, session.cookie())
        return { owner == revision && version == siteVersion(WebSite.PIXIV, session.cookie()) }
    }

    /** pixiv 网页写操作要求 x-csrf-token 头；无会话或 Cookie 中无该键返回 null。 */
    fun csrfToken(): String? = webSessionToken(pixivApi.session.cookie())
}
