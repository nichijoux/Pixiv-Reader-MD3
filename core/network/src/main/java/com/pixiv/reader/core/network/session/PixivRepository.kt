package com.pixiv.reader.core.network.session

import com.pixiv.reader.core.common.media.ImageRequests
import com.pixiv.reader.core.network.AppRequests
import com.pixiv.reader.core.network.download.PixivImages
import com.pixiv.reader.shared.MediaSource
import com.pixiv.reader.core.interaction.InteractionVersion
import com.google.gson.Gson
import com.pixiv.api.PixivApi
import com.pixiv.api.auth.SessionManager
import com.pixiv.api.network.AppApi
import com.pixiv.api.network.PixivWebApi
import com.pixiv.reader.core.network.translate.TextTranslator
import com.pixiv.reader.core.network.translate.TranslationSettings
import com.pixiv.reader.core.network.translate.fromJson
import com.pixiv.reader.core.network.translate.toJson
import com.tencent.mmkv.MMKV
import kotlinx.coroutines.CancellationException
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
    internal class Connection(
        val owner: ConnectionOwner,
        val api: PixivApi,
        val images: OkHttpClient,
    ) : AutoCloseable {
        val requests = AppRequests(api.api, owner)
        val media = PixivImages(images, owner::isCurrent)

        override fun close() {
            owner.close()
            api.cancelRequests()
        }
    }

    @Volatile
    var settings = runCatching {
        gson.fromJson(mmkv.decodeString(settingsKey), NetworkSettings::class.java)?.normalized()?.also { it.build() }
    }.getOrNull() ?: NetworkSettings()
        private set

    private var translator: TextTranslator? = null
    internal val connections = SessionConnections(session, this, settings.build(), ::connect) { active, change ->
        translator?.cancelRequests()
        if (change != SessionChange.NETWORK) translator = null
        if (change == SessionChange.INVALIDATED) sessionEvents.notifyInvalidated(active.owner.revision.generation)
    }
    private val active get() = connections.active.value

    // 旧键只归升级时已登录的账号。没有归属时保留原值，后续登录不继承未知密钥。
    private val translationKey = "pixiv_translation_v1"
    private val legacyOwner = mmkv.decodeLong("${translationKey}_owner", -1L).let { stored ->
        if (stored >= 0L || !mmkv.containsKey(translationKey)) stored
        else session.loggedInUid.also { check(mmkv.encode("${translationKey}_owner", it)) }
    }
    @Synchronized
    internal fun translator(): TextTranslator {
        translator?.let { return it }
        val snapshot = session.snapshot()
        val generation = snapshot.generation
        val uid = snapshot.account?.user?.id ?: 0L
        val key = if (uid > 0 && uid == legacyOwner) translationKey else "${translationKey}_$uid"
        fun current() = generation == session.snapshot().generation && revision.generation == generation
        return TextTranslator(
            initialSettings = TranslationSettings.fromJson(if (uid > 0) mmkv.decodeString(key) else null),
            persistSettings = { settings ->
                synchronized(this) {
                    if (!current()) throw CancellationException("Translation session changed")
                    if (uid > 0) check(mmkv.encode(key, TranslationSettings.toJson(settings)))
                }
            },
            resolveProxy = { active.owner.network.proxy },
            baseClient = TextTranslator.httpClient(::current),
            nowMs = System::currentTimeMillis,
            connection = { revision.connection.takeIf { current() } },
        ).also { translator = it }
    }

    internal val revision get() = active.owner.revision
    val pixivApi get() = active.api
    val imageClient get() = active.images
    val media: MediaSource get() = active.media

    private fun connect(owner: ConnectionOwner): Connection {
        val api = PixivApi.create(
            session = session,
            requestSession = owner.pinned(),
            verifierStore = verifierStore,
            network = owner.network,
            onInvalidRefreshToken = owner.invalidated,
        )
        return Connection(owner, api, authenticatedImages(api.imageClient))
    }

    internal fun accountChanged() = connections.accountChanged()

    @Synchronized
    fun applyNetwork(value: NetworkSettings) {
        val normalized = value.normalized()
        if (normalized == settings) return
        connections.configure(normalized.build()) {
            check(mmkv.encode(settingsKey, gson.toJson(normalized)))
            settings = normalized
        }
    }

    val request get() = active.requests

    suspend fun <T> webRequest(block: suspend PixivWebApi.(String?) -> T): T {
        val current = active
        val cookie = session.cookie()
        val version = siteVersion(WebSite.PIXIV, cookie)
        return current.owner.request {
            val value = current.api.webApi.block(webSessionToken(cookie))
            if (version != siteVersion(WebSite.PIXIV, session.cookie())) throw CancellationException("Web session changed")
            value
        }
    }

    val imageRequests = ImageRequests()
    val imageCalls = Call.Factory { imageClient.newCall(it) }

    fun interactionVersion(): InteractionVersion {
        val current = active
        return InteractionVersion(current.owner.revision.generation, current.api)
    }

    val api: AppApi get() = pixivApi.api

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
}
