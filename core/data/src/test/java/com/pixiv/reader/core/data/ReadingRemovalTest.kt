package com.pixiv.reader.core.data

import com.pixiv.reader.core.database.dao.ProgressTimestamp
import com.pixiv.reader.core.database.dao.ReadingProgressDao
import com.pixiv.reader.core.database.entity.ReadingProgressEntity
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadingRemovalTest {
    private val first = ReadingProgressEntity(1, seriesId = 7, updatedAt = 10)
    private val second = first.copy(novelId = 2)
    private val local = first.copy(sourceKey = "TXT:series")
    private val standalone = first.copy(novelId = 3, seriesId = 0)
    private val rows = mutableListOf(first, second, standalone, local)
    private val dao = object : ReadingProgressDao {
        override suspend fun getByNovel(novelId: Long, sourceKey: String) =
            rows.find { it.novelId == novelId && it.sourceKey == sourceKey }

        override suspend fun upsert(entity: ReadingProgressEntity) {
            rows.removeAll { it.novelId == entity.novelId && it.sourceKey == entity.sourceKey }
            rows.add(entity)
        }

        override suspend fun upsertAll(entities: List<ReadingProgressEntity>) = entities.forEach { upsert(it) }
        override suspend fun getAllOnline() = rows.filter { it.sourceKey.isEmpty() }
        override suspend fun getOnlineBySeries(seriesId: Long) = getAllOnline().filter { it.seriesId == seriesId }
        override suspend fun onlineTimestamps(ids: List<Long>) =
            getAllOnline().filter { it.novelId in ids }.map { ProgressTimestamp(it.novelId, it.updatedAt) }
        override suspend fun clearOnlineProgress() { rows.removeAll(getAllOnline()) }
        override suspend fun deleteOnlineByNovel(novelId: Long) { rows.remove(getByNovel(novelId)) }
        override suspend fun deleteOnlineBySeries(seriesId: Long) { rows.removeAll(getOnlineBySeries(seriesId)) }
        override suspend fun delete(entity: ReadingProgressEntity) = error("unexpected delete")
        override fun observeAll() = error("unused")
        override fun observeRecentUnfinished(limit: Int) = error("unused")
    }

    @Test
    fun undoSeriesRemovalPreservesLocalAndNewerProgress() = runTest {
        val snapshot = dao.takeOnlineProgress(first)
        assertEquals(listOf(standalone, local), rows)
        val latest = second.copy(updatedAt = 20)
        dao.upsert(latest)
        dao.mergeOnlineProgress(snapshot)
        assertEquals(setOf(first, latest, standalone, local), rows.toSet())
    }

    @Test
    fun singleAndClearOnlyRemoveOnlineRows() = runTest {
        assertTrue(dao.takeOnlineProgress(local).isEmpty())
        assertEquals(listOf(standalone), dao.takeOnlineProgress(standalone))
        assertEquals(listOf(first, second), dao.takeOnlineProgress(null))
        assertEquals(listOf(local), rows)
    }
}
