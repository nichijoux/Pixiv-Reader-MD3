package com.pixiv.reader.app

import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.pixiv.api.model.AccountResponse
import com.pixiv.api.model.User
import com.pixiv.reader.core.database.di.DatabaseModule
import com.pixiv.reader.core.database.entity.BrowseHistoryEntity
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import com.pixiv.reader.core.database.entity.ReadingProgressEntity
import com.pixiv.reader.core.database.entity.ReadLaterEntity
import com.pixiv.reader.core.network.illust.IllustDownloadWorker
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 只在显式启动的隔离模拟器演练中写入合成数据；常规设备测试只验证生产标识。 */
class UpgradeContractTest {
    @Test
    fun keepInstalledStateAcrossUpdates() = runBlocking {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as PixivApp
        assertEquals("com.pixiv.reader", app.packageName)
        val phase = InstrumentationRegistry.getArguments().getString("upgradePhase") ?: return@runBlocking
        require(phase in setOf("seed", "candidate", "recovery"))
        check(android.os.Build.FINGERPRINT.contains("generic") || android.os.Build.MODEL.contains("sdk_gphone"))
        val database = DatabaseModule.provideDatabase(app)
        val id = 92821015L
        val history = database.browseHistoryDao()
        val later = database.readLaterDao()
        val session = app.sessionRepository.get().session
        val first = 93241001L
        val second = 93241002L
        val part = File(app.filesDir, "Downloads/pixiv_$id/p_1.jpg.part")
        val chunk = byteArrayOf(31, 47, 59, 71)
        val progress = database.readingProgressDao()
        val downloads = database.downloadEntryDao()
        val prefs = app.userPreferences.get()
        val work = WorkManager.getInstance(app)
        val tag = "upgrade_test_pending"
        val scope = "EPUB:partial:sample"
        val payload = """{"width":760,"height":1140}"""
        try {
            if (phase == "seed") {
                check(session.savedAccounts().isEmpty() && !session.isLoggedIn)
                check(history.get("illust", id) == null && later.get("novel", id) == null && !part.exists())
                for (uid in listOf(first, second)) {
                    session.saveSession(AccountResponse(user = User(uid, name = "fixture-$uid"),
                        access_token = "offline-fixture-$uid", refresh_token = "not-a-login-$uid"))
                }
                check(part.parentFile?.mkdirs() == true || part.parentFile?.isDirectory == true)
                part.writeBytes(chunk)
                history.replaceTop(BrowseHistoryEntity(targetType = "illust", targetId = id, payloadJson = payload))
                later.replaceTop(ReadLaterEntity(targetType = "novel", targetId = id, title = "novel-$id"))
                progress.upsert(ReadingProgressEntity(id, charOffset = 130))
                progress.upsert(ReadingProgressEntity(id, sourceKey = scope, charOffset = 410))
                for (key in listOf("", "series", "partial")) {
                    downloads.upsert(DownloadEntryEntity(id, "novel", status = "failed", format = "EPUB", scopeKey = key))
                }
                prefs.editReader { it.copy(fontSize = 23f) }
                val pending = OneTimeWorkRequestBuilder<IllustDownloadWorker>()
                    .setInitialDelay(1, TimeUnit.DAYS).addTag(tag).build()
                work.enqueue(pending).result.get(20, TimeUnit.SECONDS)
            }
            assertEquals(setOf(first, second), session.savedAccounts().map { it.id }.toSet())
            assertEquals(if (phase == "recovery") first else second, session.loggedInUid)
            assertArrayEquals(if (phase == "recovery") chunk + byteArrayOf(83) else chunk, part.readBytes())
            assertEquals("novel-$id", later.get("novel", id)?.title)
            assertEquals(payload, history.get("illust", id)?.payloadJson)
            assertEquals(130, progress.getByNovel(id)?.charOffset)
            assertEquals(if (phase == "recovery") 530 else 410, progress.getByNovel(id, scope)?.charOffset)
            for (key in listOf("", "series", "partial")) {
                assertEquals(key, downloads.get("novel", id, "EPUB", key)?.scopeKey)
            }
            assertEquals(23f, prefs.readerSettings.first().fontSize, 0f)
            val info = work.getWorkInfosByTag(tag).get(20, TimeUnit.SECONDS).single()
            assertEquals(WorkInfo.State.ENQUEUED, info.state)
            assertTrue(IllustDownloadWorker::class.java.name in info.tags)
            if (phase == "candidate") {
                progress.upsert(ReadingProgressEntity(id, sourceKey = scope, charOffset = 530))
                assertTrue(session.switchAccount(first))
                part.appendBytes(byteArrayOf(83))
            }
            if (phase == "recovery") {
                work.cancelWorkById(info.id).result.get(20, TimeUnit.SECONDS)
                assertEquals(WorkInfo.State.CANCELLED, work.getWorkInfoById(info.id).get(20, TimeUnit.SECONDS)?.state)
            }
        } finally {
            database.close()
        }
    }
}
