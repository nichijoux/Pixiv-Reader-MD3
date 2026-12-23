package com.pixiv.reader.core.network.di

import android.content.Context
import ceui.pixiv.login.VerifierStore
import com.pixiv.api.auth.SessionManager
import com.pixiv.api.auth.SessionStore
import com.pixiv.api.auth.SimpleSessionManager
import com.pixiv.reader.core.network.session.MmkvSessionStore
import com.pixiv.reader.core.network.session.MmkvVerifierStore
import com.pixiv.reader.core.network.session.PixivRepository
import com.pixiv.reader.core.network.translate.TextTranslator
import com.pixiv.reader.core.network.translate.TranslationSettings
import com.pixiv.reader.core.network.translate.fromJson
import com.pixiv.reader.core.network.translate.toJson
import com.tencent.mmkv.MMKV
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.TimeUnit
import javax.inject.Singleton
import okhttp3.OkHttpClient

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    @Provides
    @Singleton
    fun provideMmkv(@ApplicationContext context: Context): MMKV {
        MMKV.initialize(context)
        return MMKV.defaultMMKV()
    }

    @Provides
    @Singleton
    fun provideSessionStore(mmkv: MMKV): SessionStore = MmkvSessionStore(mmkv)

    @Provides
    @Singleton
    fun provideSessionManager(store: SessionStore): SessionManager =
        SimpleSessionManager(store).also { it.restore() }

    private const val SETTINGS_KEY = "pixiv_translation_v1"

    @Provides
    @Singleton
    fun provideTextTranslator(mmkv: MMKV, pixivRepository: PixivRepository): TextTranslator = TextTranslator(
        initialSettings = TranslationSettings.fromJson(mmkv.decodeString(SETTINGS_KEY)),
        persistSettings = { check(mmkv.encode(SETTINGS_KEY, TranslationSettings.toJson(it))) },
        resolveProxy = { runCatching { pixivRepository.settings.build().proxy }.getOrNull() },
        baseClient = OkHttpClient.Builder().connectTimeout(12, TimeUnit.SECONDS).readTimeout(15, TimeUnit.SECONDS).build(),
        nowMs = System::currentTimeMillis,
    )

    @Provides
    @Singleton
    fun provideVerifierStore(mmkv: MMKV): VerifierStore = MmkvVerifierStore(mmkv)
}
