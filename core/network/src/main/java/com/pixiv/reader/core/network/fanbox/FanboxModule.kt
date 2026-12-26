package com.pixiv.reader.core.network.fanbox

import com.pixiv.reader.core.network.SiteEndpoint
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import com.pixiv.api.network.FanboxApi
import java.util.concurrent.TimeUnit
import javax.inject.Singleton
import okhttp3.OkHttpClient

/** FANBOX 独立网络装配：走 Cookie 体系，不挂 pixiv OAuth/签名拦截器。 */
@Module
@InstallIn(SingletonComponent::class)
object FanboxModule {

    @Provides
    @Singleton
    fun provideFanboxApi(): FanboxApi {
        val client = OkHttpClient.Builder()
            .connectTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .writeTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .followRedirects(false)
            .addInterceptor(FanboxHeaderInterceptor())
            .build()
        return SiteEndpoint.FANBOX.service(client, FanboxApi::class.java)
    }

    private const val TIMEOUT_SECONDS = 10L
}
