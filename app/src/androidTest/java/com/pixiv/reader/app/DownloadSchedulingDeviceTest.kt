package com.pixiv.reader.app

import android.content.Context
import android.content.ContextWrapper
import com.pixiv.reader.core.common.config.StartupHost
import com.pixiv.reader.core.common.config.canStartBackgroundWork
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.pixiv.api.auth.SessionStore
import com.pixiv.api.auth.SimpleSessionManager
import com.pixiv.api.model.AccountResponse
import com.pixiv.api.model.User
import com.pixiv.reader.core.common.download.novelScopeKey
import com.pixiv.reader.core.database.PixivDatabase
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import com.pixiv.reader.core.download.DownloadClaimRegistry
import com.pixiv.reader.core.download.DownloadCoordinator
import com.pixiv.reader.core.download.DownloadDeleteResult
import com.pixiv.reader.core.download.DownloadQueue
import com.pixiv.reader.feature.novel.data.NovelExportWorker
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadSchedulingDeviceTest {
    @Test fun restoredWorkersConsultTheApplicationBeforeProcessing() = runBlocking {
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        assertTrue(target.applicationContext is StartupHost)
        val consent = MutableStateFlow(false)
        val application = object : ContextWrapper(target), StartupHost {
            override val accepted = consent
        }
        val worker = object : ContextWrapper(target) {
            override fun getApplicationContext(): Context = application
        }
        assertFalse(worker.canStartBackgroundWork())
        consent.value = true
        assertTrue(worker.canStartBackgroundWork())
    }

    @Test fun competingSeriesAnchorsCancelAndRetryOnePersistentWorkName() = runBlocking<Unit> {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, PixivDatabase::class.java).build()
        val dao = db.downloadEntryDao()
        val manager = WorkManager.getInstance(context)
        val session = SimpleSessionManager(object : SessionStore {
            override fun loadAccount(): AccountResponse? = null
            override fun saveAccount(account: AccountResponse) = Unit
            override fun getCookie() = ""
            override fun clear() = Unit
        })
        val owner = 723L
        val account = AccountResponse(user = User(owner), access_token = "offline-fixture")
        session.saveSession(account)
        val generation = session.snapshot().generation
        val id = System.nanoTime().coerceAtLeast(1_000_000_000)
        val legacy = DownloadEntryEntity(id, "novel", format = "EPUB", seriesId = 33, scopeKey = "partial",
            payloadJson = """{"chapterIds":[1,2]}""", status = "failed")
        val tag = DownloadQueue.workTag("novel", id, "EPUB", "partial")
        val group = "isolated-series-$id"
        fun jobs() = manager.getWorkInfosByTag(group).get(20, TimeUnit.SECONDS)
        fun coordinator() = DownloadCoordinator(context, dao, db.downloadListDao(), DownloadClaimRegistry(), session) { entry, uid ->
            // 用真实调度和测试专属分组。请求无业务输入且推迟一天，测试内取消，绝不访问服务。
            OneTimeWorkRequestBuilder<NovelExportWorker>()
                .setInitialDelay(1, TimeUnit.DAYS)
                .addTag(DownloadQueue.workTag(entry.targetType, entry.targetId, entry.format, entry.scopeKey))
                .addTag(DownloadQueue.ownerTag(uid))
                .addTag(group)
                .build()
        }
        try {
            dao.upsert(legacy)
            val scheduler = coordinator()
            val pending = legacy.copy(status = "pending", scopeKey = novelScopeKey(33, listOf(2L, 1L)))
            val accepted = List(12) { n ->
                async(Dispatchers.IO) { scheduler.enqueueNovel(pending.copy(targetId = id + n + 1), owner) }
            }.awaitAll().filterNotNull()
            assertEquals(listOf("partial"), accepted)
            val first = jobs().single()
            assertEquals(WorkInfo.State.ENQUEUED, first.state)
            assertTrue(tag in first.tags && NovelExportWorker::class.java.name in first.tags)
            val resumed = coordinator()
            resumed.reconcileOnStartup()
            val active = dao.activeStandaloneEntries().single()
            assertEquals(id, active.targetId)
            assertEquals("pending", active.status)
            assertEquals(DownloadDeleteResult.DELETED, resumed.cancelOrDelete(active, generation))
            assertEquals(WorkInfo.State.CANCELLED, jobs().single().state)
            val cancelled = requireNotNull(dao.get("novel", id, "EPUB", "partial"))
            assertEquals("cancelled", cancelled.status)
            assertEquals(legacy.payloadJson, cancelled.payloadJson)
            session.saveSession(AccountResponse(user = User(724L), access_token = "second-fixture"))
            assertEquals(null, scheduler.enqueueNovel(pending, owner))
            session.saveSession(account)
            assertFalse(resumed.retry(cancelled, generation))
            val fresh = session.snapshot().generation
            assertTrue(resumed.retry(cancelled, fresh))
            assertFalse(resumed.retry(cancelled, fresh))
            assertEquals(DownloadDeleteResult.BUSY, resumed.cancelOrDelete(active, generation))
            val running = jobs().single { !it.state.isFinished }
            assertTrue(tag in running.tags && running.id != first.id)
            assertEquals(listOf(id), dao.activeStandaloneEntries().map { it.targetId })
        } finally {
            manager.cancelAllWorkByTag(group).result.get(20, TimeUnit.SECONDS)
            db.close()
        }
    }
}
