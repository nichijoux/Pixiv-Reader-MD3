package com.pixiv.reader.core.network.di

import android.content.Context
import ceui.pixiv.login.VerifierStore
import com.pixiv.api.auth.SessionManager
import com.pixiv.api.auth.SessionStore
import com.pixiv.api.auth.SimpleSessionManager
import com.pixiv.reader.core.network.session.MmkvSessionStore
import com.pixiv.reader.core.network.session.MmkvVerifierStore
import com.tencent.mmkv.MMKV
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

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

    @Provides
    @Singleton
    fun provideVerifierStore(mmkv: MMKV): VerifierStore = MmkvVerifierStore(mmkv)
}
