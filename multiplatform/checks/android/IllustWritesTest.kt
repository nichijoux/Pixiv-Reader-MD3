package com.pixiv.reader.core.download

import android.content.Context
import com.pixiv.api.model.Illust
import com.pixiv.api.model.ImageUrls
import com.pixiv.api.model.MetaPage
import com.pixiv.api.model.Tag
import com.pixiv.api.model.User
import com.pixiv.reader.core.database.dao.DownloadEntryDao
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import com.pixiv.reader.core.network.session.PixivRepository
import java.io.File
import java.lang.reflect.Proxy
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.mockito.Mockito
import org.mockito.stubbing.Answer

class IllustWritesTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun multiPageWrites() = runBlocking {
        val payload = ByteArray(4096) { it.toByte() }
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(200).message("OK").body(payload.toResponseBody()).build()
        }.build()
        val context = Mockito.mock(Context::class.java)
        val repository = Mockito.mock(PixivRepository::class.java)
        val gallery = Mockito.mock(IllustGalleryExporter::class.java)
        val config = object : IllustDownloadConfigProvider {
            override suspend fun current() = IllustDownloadConfig()
        }
        for (round in 1..5) for (pages in listOf(4, 100)) {
            val root = temporary.newFolder()
            Mockito.`when`(context.filesDir).thenReturn(root)
            val work = Illust(
                71, "星空与海", type = "manga", caption = "风吹过的夜晚", width = 1200, height = 1800,
                user = User(37, "Sora"), page_count = pages, tags = listOf(Tag("夜空"), Tag("海边")),
                image_urls = ImageUrls(medium = "https://i.pximg.net/img-master/71.jpg"),
                meta_pages = List(pages) { MetaPage(ImageUrls(original = "https://i.pximg.net/img-original/71_p$it.jpg")) },
            )
            var current: DownloadEntryEntity? = null
            var scope = ""
            var interruptAt = -1
            var progress = 0
            var writes = 0
            var jsonBytes = 0L
            val dao = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(DownloadEntryDao::class.java)) { _, method, args ->
                when (method.name) {
                    "get" -> current
                    "upsert" -> {
                        val row = args[0] as DownloadEntryEntity
                        check(row.targetId == work.id && row.scopeKey == scope && row.pageCount == pages)
                        check(row.progress >= (current?.progress ?: 0))
                        current = row
                        writes++
                        jsonBytes += requireNotNull(row.payloadJson).toByteArray().size
                        Unit
                    }
                    "updateProgress" -> {
                        val percent = args[3] as Int
                        val before = checkNotNull(current)
                        check(before.status == "downloading" && percent >= before.progress)
                        check(args[4] == scope && args[5] == before.activeBatchId)
                        if (percent == interruptAt) error("中断下载")
                        current = before.copy(progress = percent)
                        progress++
                        Unit
                    }
                    else -> error(method.name)
                }
            } as DownloadEntryDao
            val downloader = IllustPageDownloader(context, ProgressDownloader(File(root, "Downloads"), client))
            val executor = IllustWorkExecutor(context, repository, downloader, dao, config, gallery, DownloadClaimRegistry())
            var snapshots = 0
            var serialized = 0L
            // 同一份快照可能多次写入，分别统计实际序列化和 DAO 收到的载荷。
            val observe = Answer<Any?> { call ->
                call.callRealMethod().also {
                    if (call.method.name == "snapshotPayload") {
                        snapshots++
                        serialized += (it as String).toByteArray().size
                    }
                }
            }
            Mockito.mockStatic(Class.forName("com.pixiv.reader.core.network.model.IllustExtKt"), observe).use {
                executor.downloadById(work.id, cached = work)
            }
            check(snapshots == 1 && writes == 2 && progress == pages)
            check(jsonBytes == serialized * 2)
            val done = checkNotNull(current)
            check(done.status == "done" && done.progress == 100)
            for (page in 1..pages) check(File(done.localPath, "p_$page.jpg").readBytes().contentEquals(payload))
            println("ILLUST round=$round pages=$pages upserts=$writes progress=$progress jsonBytes=$jsonBytes " +
                "snapshots=$snapshots serialized=$serialized")
            // 所有页已存在时没有字节回调，页边界仍需更新，最后一页由整行确认。
            current = null
            progress = 0
            writes = 0
            executor.downloadById(work.id, cached = work)
            check(writes == 2 && progress == pages - 1 && current?.status == "done")
            if (round != 1 || pages != 4) continue
            val published = current
            var confirmed: DownloadEntryEntity? = null
            executor.downloadById(work.id, cached = work, batch = BatchPublication(37) { confirmed = it })
            check(confirmed?.status == "done" && current === published && writes == 2 && progress == pages - 1)

            current = null
            interruptAt = 50
            val failure = runCatching { executor.downloadById(work.id, cached = work) }.exceptionOrNull()
            check(failure?.message == "中断下载" && current?.status == "downloading" && current?.progress == 25)
            interruptAt = -1
            current = null
            executor.downloadById(work.id, cached = work)
            check(current?.status == "done")
            for (key in listOf("", "page:0", "page:2")) {
                current = null
                scope = key
                val index = if (key == "page:2") 2 else 0
                executor.downloadById(work.id, pageIndex = index, scopeKey = key, cached = work)
                val page = checkNotNull(current)
                check(page.status == "done" && DownloadQueue.retryPageIndex(page.payloadJson, key) == index)
            }
        }
    }
}
