package com.pixiv.api.network

import ceui.pixiv.login.PixivOAuthClient
import ceui.pixiv.login.PixivOAuthConfig
import ceui.pixiv.login.VerifierStore
import com.pixiv.api.PixivConstants
import com.pixiv.api.network.AppApi
import com.pixiv.api.network.PixivWebApi
import com.pixiv.api.auth.AuthRefresher
import com.pixiv.api.auth.SessionManager
import com.pixiv.api.auth.SessionSnapshot
import okhttp3.Call
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.RequestBody
import okio.BufferedSink
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

/**
 * 网络客户端构建器：OAuth 密钥与 PKCE 均由 pixiv-login 库处理，不在此硬编码。
 */
object PixivClient {

    fun build(
        session: SessionManager,
        config: PixivOAuthConfig = PixivOAuthConfig.PIXIV_ANDROID,
        verifierStore: VerifierStore,
        network: PixivNetwork = PixivNetwork(),
        debug: Boolean = false,
        onInvalidRefreshToken: () -> Unit = {},
    ): PixivClientBundle = assemble(session, network, debug, onInvalidRefreshToken) { builder ->
        PixivOAuthClient(
            config = config,
            baseClient = builder.build(),
            logHttp = false,
            verifierStore = verifierStore,
        )
    }

    // 平台仅适配 OAuth 客户端，首次登录和自动刷新必须共用同一个实例。
    internal fun assemble(
        session: SessionManager,
        network: PixivNetwork,
        debug: Boolean,
        onInvalidRefreshToken: () -> Unit,
        oauthFactory: (OkHttpClient.Builder) -> PixivOAuthClient,
    ): PixivClientBundle {
        val auth = Dispatcher()
        val web = Dispatcher()
        val oauthClient = oauthFactory(network.configure(baseClient()).dispatcher(auth)
            .retryOnConnectionFailure(false)
            .addInterceptor { it.proceed(it.request().onceForWrite()) })
        val refresher = AuthRefresher(
            oauthClient = oauthClient,
            session = session,
            onInvalidRefreshToken = onInvalidRefreshToken,
        )

        val appOkHttp = network.configure(baseClient())
            .protocols(listOf(Protocol.HTTP_2, Protocol.HTTP_1_1))
            .addInterceptor(HeaderInterceptor(session))
            .addInterceptor(TokenInterceptor(session, refresher, onInvalidRefreshToken))
            .apply { if (debug) addLogging() }
            .build()

        // Dispatcher 默认单主机 5 并发：瀑布流每卡含封面+头像且详情页主图与相关图同主机并发，
        // 放宽到 12 并发并配齐 16 连接复用池，避免封面与小头像互相排队或频繁重做 TLS 握手。
        val imageClient = network.configure(OkHttpClient.Builder())
            .dispatcher(Dispatcher().apply { maxRequestsPerHost = 12 })
            .connectionPool(ConnectionPool(16, 5, TimeUnit.MINUTES))
            .connectTimeout(PixivConstants.TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(30L, TimeUnit.SECONDS)
            .writeTimeout(30L, TimeUnit.SECONDS)
            .addInterceptor(ImageInterceptor(network.imageHost))
            .build()

        return PixivClientBundle(
            appApi = retrofit(PixivConstants.APP_API_HOST, Call.Factory { request ->
                // 请求可能在 Dispatcher 队列里跨过一次账号切换，入队时就固定会话。
                appOkHttp.newCall(request.withEnqueueSession(session).onceForWrite())
            }).create(AppApi::class.java),
            webApi = buildWebApi(network, debug, web, session::cookie),
            oauthClient = oauthClient,
            refresher = refresher,
            imageClient = imageClient,
            cancelRequests = {
                appOkHttp.dispatcher.cancelAll()
                web.cancelAll()
                auth.cancelAll()
            },
        )
    }

    fun buildWebApi(
        network: PixivNetwork,
        debug: Boolean = false,
        dispatcher: Dispatcher = Dispatcher(),
        cookie: () -> String,
    ): PixivWebApi {
        val client = network.configure(baseClient()).dispatcher(dispatcher)
            .protocols(listOf(Protocol.HTTP_1_1))
            .addInterceptor(WebHeaderInterceptor(cookie))
            .apply { if (debug) addLogging() }
            .build()
        return retrofit(PixivConstants.WEB_API_HOST, Call.Factory {
            val request = it.newBuilder().tag(WebOwner::class.java, WebOwner(cookie())).build()
            client.newCall(request.onceForWrite())
        }).create(PixivWebApi::class.java)
    }

    private fun baseClient(): OkHttpClient.Builder = OkHttpClient.Builder()
        .connectTimeout(PixivConstants.TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(PixivConstants.TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .writeTimeout(PixivConstants.TIMEOUT_SECONDS, TimeUnit.SECONDS)

    private fun retrofit(baseUrl: String, client: Call.Factory): Retrofit =
        Retrofit.Builder()
            .baseUrl(baseUrl)
            .callFactory(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()

    private fun OkHttpClient.Builder.addLogging() {
        addInterceptor(HttpLoggingInterceptor().apply {
            redactHeader("Authorization")
            redactHeader("Cookie")
            level = HttpLoggingInterceptor.Level.BODY
        })
    }
}

// POST 表单默认可重复发送，需同时关闭 OkHttp 对已发送请求体的透明重试。
internal fun Request.onceForWrite(): Request {
    val source = body ?: return this
    if (source.isOneShot()) return this
    val once = object : RequestBody() {
        override fun contentType() = source.contentType()
        override fun contentLength() = source.contentLength()
        override fun isOneShot() = true
        override fun writeTo(sink: BufferedSink) = source.writeTo(sink)
    }
    return newBuilder().method(method, once).build()
}

internal fun Request.withEnqueueSession(session: SessionManager): Request =
    if (tag(SessionSnapshot::class.java) != null) this
    else newBuilder().tag(SessionSnapshot::class.java, session.snapshot()).build()

data class PixivClientBundle(
    val appApi: AppApi,
    val webApi: PixivWebApi,
    val oauthClient: PixivOAuthClient,
    val refresher: AuthRefresher,
    val imageClient: OkHttpClient,
    val cancelRequests: () -> Unit,
) : AutoCloseable {
    override fun close() {
        cancelRequests()
        imageClient.dispatcher.cancelAll()
        imageClient.connectionPool.evictAll()
    }
}
