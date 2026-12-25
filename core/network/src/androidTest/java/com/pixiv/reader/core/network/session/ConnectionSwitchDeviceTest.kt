package com.pixiv.reader.core.network.session

import androidx.test.platform.app.InstrumentationRegistry
import com.pixiv.reader.core.network.di.NetworkModule
import com.pixiv.reader.testing.ConnectionSamples
import com.tencent.mmkv.MMKV
import java.net.Proxy
import java.util.UUID
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Test

class ConnectionSwitchDeviceTest {
    @Test fun restoredProfileSharesAccountChangesAndVerifierSurvivesOnce() {
        MMKV.initialize(InstrumentationRegistry.getInstrumentation().targetContext)
        val id = "profile-test-${UUID.randomUUID()}"
        val storage = MMKV.mmkvWithID(id)
        try {
            fun restore() = NetworkModule.provideSessionManager(NetworkModule.provideSessionStore(storage))
            ConnectionSamples.assertAccountChanges(restore())
            assertEquals(listOf(82L), restore().savedAccounts().map { it.id })
            MmkvVerifierStore(storage).save("one-attempt")
            assertEquals("one-attempt", MmkvVerifierStore(storage).load())
            MmkvVerifierStore(storage).clear()
            assertEquals(null, MmkvVerifierStore(storage).load())
        } finally {
            storage.close()
            MMKV.removeStorage(id)
        }
    }

    @Test fun switchRebuildsClientsWithoutReplacingTheSession() {
        MMKV.initialize(InstrumentationRegistry.getInstrumentation().targetContext)
        val id = "network-test-${UUID.randomUUID()}"
        val storage = MMKV.mmkvWithID(id)
        try {
            val session = NetworkModule.provideSessionManager(NetworkModule.provideSessionStore(storage))
            fun create() = PixivRepository(session, MmkvVerifierStore(storage), SessionEvents(), storage)
            val repository = create()
            repository.applyNetwork(ConnectionSamples.http)
            val first = repository.pixivApi
            val images = repository.imageClient
            assertEquals(Proxy.Type.HTTP, images.proxy?.type())
            repository.applyNetwork(ConnectionSamples.socks)
            assertNotSame(first, repository.pixivApi)
            assertNotSame(images, repository.imageClient)
            assertSame(session, repository.pixivApi.session)
            assertEquals(Proxy.Type.SOCKS, repository.imageClient.proxy?.type())
            assertEquals(Proxy.Type.HTTP, images.proxy?.type())
            assertEquals("one.example.org", imageHost(images))
            assertEquals("two.example.org", imageHost(repository.imageClient))
            val active = repository.pixivApi
            val invalid = ConnectionSamples.socks.copy(proxyPort = "65536")
            assertThrows(IllegalArgumentException::class.java) { repository.applyNetwork(invalid) }
            assertSame(active, repository.pixivApi)
            assertEquals(ConnectionSamples.socks, create().settings)
        } finally {
            storage.close()
            MMKV.removeStorage(id)
        }
    }

    // 在生产镜像拦截器之后直接返回响应，不发起网络连接。
    private fun imageHost(client: OkHttpClient): String {
        val offline = client.newBuilder().addInterceptor { chain ->
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(200).message("OK").body("".toResponseBody()).build()
        }.build()
        val request = Request.Builder().url("https://i.pximg.net/test.jpg").build()
        return offline.newCall(request).execute().use { it.request.url.host }
    }
}
