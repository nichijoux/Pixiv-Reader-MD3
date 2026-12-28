package com.pixiv.reader.core.network.novel

import com.pixiv.api.auth.SessionStore
import com.pixiv.api.auth.SimpleSessionManager
import com.pixiv.api.model.Novel
import com.pixiv.api.model.SingleNovelResponse
import com.pixiv.api.network.AppApi
import com.pixiv.api.network.PixivNetwork
import com.pixiv.api.network.PixivWebApi
import com.pixiv.reader.core.network.session.ConnectionOwner
import com.pixiv.reader.core.network.session.PixivWebSession
import com.pixiv.reader.core.network.session.SessionVersion
import java.lang.reflect.Proxy
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.system.measureNanoTime
import kotlinx.coroutines.runBlocking
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Test

class OnlineNovelTest {
    private inline fun <reified T> stub(crossinline call: (String) -> Any): T =
        Proxy.newProxyInstance(javaClass.classLoader, arrayOf(T::class.java)) { _, method, _ -> call(method.name) } as T

    @Test fun changedConnectionCannotPublishConcurrentHtml() = runBlocking {
        val manager = SimpleSessionManager(stub<SessionStore> { error(it) })
        val connected = AtomicBoolean(true)
        val owner = ConnectionOwner(manager, Any(), SessionVersion(manager.snapshot().generation), PixivNetwork(), { connected.get() }) {}
        val app = stub<AppApi> { method ->
            when (method) {
                "getNovel" -> SingleNovelResponse(Novel(71, "潮", page_count = 10))
                "getNovelHtml" -> "<main><p>海</p></main>".toResponseBody()
                else -> error(method)
            }
        }
        owner.use {
            PixivWebSession(owner, app, stub<PixivWebApi> { error(it) }, { "" }).use { web ->
                val failure = runCatching {
                    web.readOnlineNovel(71) {
                        connected.set(false)
                        it.string()
                    }
                }.exceptionOrNull()
                check(!connected.get() && failure is IllegalStateException)
            }
        }
    }

    @Test fun plainChapterUsesOnlyDetailAndHtml() = runBlocking {
        val manager = SimpleSessionManager(stub<SessionStore> { error(it) })
        val owner = ConnectionOwner(manager, Any(), SessionVersion(manager.snapshot().generation), PixivNetwork(), { true }) {}
        val html = "<main>" + "<p>清晨的海岸和灯塔。風の音を聞きながら歩いた。</p>".repeat(400) + "</main>"
        val calls = AtomicInteger()
        val active = AtomicInteger()
        val peak = AtomicInteger()
        val started = CountDownLatch(2)
        // 普通测试用栅栏确认两次请求重叠，计时场景只注入固定的离线延时。
        val measure = System.getenv("PIXIV_NOVEL_PERF") == "1"
        val app = stub<AppApi> { method ->
            calls.incrementAndGet()
            peak.accumulateAndGet(active.incrementAndGet(), ::maxOf)
            try {
                if (!measure) {
                    started.countDown()
                    check(started.await(5, TimeUnit.SECONDS))
                }
                when (method) {
                    "getNovel" -> {
                        if (measure) Thread.sleep(80)
                        SingleNovelResponse(Novel(71, "潮", page_count = 10))
                    }
                    "getNovelHtml" -> {
                        if (measure) Thread.sleep(120)
                        html.toResponseBody()
                    }
                    else -> error(method)
                }
            } finally {
                active.decrementAndGet()
            }
        }
        owner.use {
            PixivWebSession(owner, app, stub<PixivWebApi> { error(it) }, { "" }).use { web ->
                for (round in 0..(if (measure) 5 else 0)) {
                    calls.set(0)
                    peak.set(0)
                    val chapter: LoadedNovel
                    val nanos = measureNanoTime { chapter = web.readOnlineNovel(71) { it.string() } }
                    check(calls.get() == 2 && peak.get() == 2 && chapter.novel?.id == 71L && chapter.document.blocks.size == 400)
                    if (round > 0) println("NOVEL round=$round elapsedMs=${nanos / 1e6} calls=${calls.get()} peak=${peak.get()}")
                }
            }
        }
    }
}
