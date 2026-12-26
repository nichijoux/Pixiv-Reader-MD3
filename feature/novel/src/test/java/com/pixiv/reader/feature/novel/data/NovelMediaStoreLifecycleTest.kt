package com.pixiv.reader.feature.novel.data

import com.pixiv.reader.core.common.download.publishOrRollback
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NovelMediaStoreLifecycleTest {

    @Test
    fun `替换成功后仅清理不同的旧 content uri`() {
        val deleted = mutableListOf<String>()
        val cleaned = cleanupReplacedMediaStoreEntry(
            oldPath = "content://media/external/downloads/old",
            newPath = "content://media/external/downloads/new",
            delete = { deleted += it; 1 },
        )

        assertTrue(cleaned)
        assertEquals(listOf("content://media/external/downloads/old"), deleted)
    }

    @Test
    fun `相同或非 MediaStore 路径不触发删除`() {
        val deleted = mutableListOf<String>()
        assertTrue(
            cleanupReplacedMediaStoreEntry("content://media/external/downloads/same", "content://media/external/downloads/same") {
                deleted += it
                1
            },
        )
        assertTrue(cleanupReplacedMediaStoreEntry("/files/old.txt", "content://media/external/downloads/new") {
            deleted += it
            1
        })
        assertTrue(cleanupReplacedMediaStoreEntry("content://saf/tree/old", "content://media/external/downloads/new") {
            deleted += it
            1
        })
        assertTrue(deleted.isEmpty())
    }

    @Test
    fun `旧行删除失败不抹掉新导出结果`() {
        val cleaned = cleanupReplacedMediaStoreEntry(
            oldPath = "content://media/external/downloads/old",
            newPath = "content://media/external/downloads/new",
            delete = { 0 },
        )

        assertFalse(cleaned)
    }

    @Test
    fun `发布失败回滚新建条目并保留原始异常`() {
        var rolledBack = false
        val failure = IllegalStateException("publish failed")
        val thrown = runCatching {
            publishOrRollback<Int>(
                publish = { throw failure },
                rollback = { rolledBack = true },
            )
        }.exceptionOrNull()

        assertTrue(rolledBack)
        assertTrue(thrown === failure)
    }

    @Test
    fun `发布成功不会执行回滚`() {
        var rolledBack = false
        val value = publishOrRollback(
            publish = { "content://downloads/new" },
            rollback = { rolledBack = true },
        )

        assertEquals("content://downloads/new", value)
        assertFalse(rolledBack)
    }
}
