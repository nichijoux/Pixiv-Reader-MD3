package com.pixiv.reader.core.network.session

import android.graphics.BitmapFactory
import com.pixiv.reader.core.network.feed.PixivCatalog
import com.pixiv.reader.core.network.feed.UserEntry
import com.pixiv.reader.core.common.media.ImageRequests
import com.pixiv.reader.core.network.AppRequests
import com.pixiv.reader.core.network.download.PixivImages
import com.pixiv.reader.shared.MediaSource
import com.pixiv.reader.core.interaction.InteractionVersion
import com.google.gson.Gson
import com.pixiv.api.PixivApi
import com.pixiv.api.auth.SessionManager
import com.pixiv.api.network.AppApi
import com.pixiv.reader.core.network.translate.TextTranslator
import com.tencent.mmkv.MMKV
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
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
    suspend fun probeNetwork(form: NetworkForm) = NetworkSettings(form).probeTargets(::decodeProbeImage)

    private val settingsKey = "pixiv_network_v1"
    private val gson = Gson()
    private val sites = SiteSessions()
    internal class Connection(
        val owner: ConnectionOwner,
        val api: PixivApi,
        val images: OkHttpClient,
        val web: PixivWebSession,
    ) : AutoCloseable {
        val requests = AppRequests(api.api, owner, owner.uid)
        val media = PixivImages(images, owner::isCurrent)

        override fun close() {
            owner.close()
            web.close()
            api.cancelRequests()
        }
    }

    private val savedSettings = MutableStateFlow(runCatching {
        gson.fromJson(mmkv.decodeString(settingsKey), NetworkSettings::class.java)
            ?.normalized()?.also { it.build() }
    }.getOrNull() ?: NetworkSettings())
    val networkSettings = savedSettings.asStateFlow()
    val settings get() = savedSettings.value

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
        val owner = active.owner
        val uid = owner.uid
        val key = if (uid > 0 && uid == legacyOwner) translationKey else "${translationKey}_$uid"
        return TextTranslator.forAccount(
            owner, if (uid > 0) mmkv.decodeString(key) else null,
            active = { active.owner }, persist = { check(mmkv.encode(key, it)) },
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
        val web = PixivWebSession(owner, api.api, api.webApi, session::cookie) { siteVersion(WebSite.PIXIV, it) }
        return Connection(owner, api, authenticatedImages(api.imageClient), web)
    }

    internal fun accountChanged() = connections.accountChanged()

    suspend fun saveNetwork(form: NetworkForm) = withContext(Dispatchers.IO) {
        applyNetwork(NetworkSettings(form))
    }

    @Synchronized
    internal fun applyNetwork(value: NetworkSettings) {
        val normalized = value.normalized()
        if (normalized == settings) return
        connections.configure(normalized.build()) {
            check(mmkv.encode(settingsKey, gson.toJson(normalized)))
        }
        savedSettings.value = normalized
    }

    val request get() = active.requests

    val catalog = PixivCatalog({ request }, showMasked = true, entry = ::UserEntry)

    val web get() = active.web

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

    fun webSessionGuard() = web.guard()
}

private fun decodeProbeImage(bytes: ByteArray): Boolean {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth !in 1..1024 || bounds.outHeight !in 1..1024) return false
    val image = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return false
    image.recycle()
    return true
}
