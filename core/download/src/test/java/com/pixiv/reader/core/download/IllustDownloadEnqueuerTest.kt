package com.pixiv.reader.core.download

import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class IllustDownloadEnqueuerTest {
    @Test fun newPagesUseSeparateKeysAndLegacySnapshotsStayReadable() {
        val entry = completed(temporary.newFolder(), 3)
        val records = listOf(entry.forNewPage(null), entry.forNewPage(0), entry.forNewPage(1))
        val tags = records.map { DownloadQueue.workTag(it.targetType, it.targetId, it.format, it.scopeKey) }
        org.junit.Assert.assertEquals(listOf("pixiv_download:illust:1::", "pixiv_download:illust:1::page:0",
            "pixiv_download:illust:1::page:1"), tags)
        org.junit.Assert.assertEquals(listOf(null, 0, 1), records.map {
            DownloadQueue.retryPageIndex(it.payloadJson, it.scopeKey)
        })
        org.junit.Assert.assertEquals(1, DownloadQueue.retryPageIndex(records.last().payloadJson, ""))
        assertTrue(runCatching { DownloadQueue.retryPageIndex(records.last().payloadJson, "page:0") }.isFailure)
        assertTrue(runCatching { entry.forNewPage(3) }.isFailure)
        File(entry.localPath, "p_2.jpg").writeBytes(byteArrayOf(1))
        assertTrue(isCompleteIllustArtifact(records.last(), 3, 1))
        assertFalse(isCompleteIllustArtifact(records.last(), 3, 0))
        assertFalse(isCompleteIllustArtifact(records.last(), 3))
    }

    @get:Rule val temporary = TemporaryFolder()

    @Test
    fun `查看器单页写入 done 不能阻止多选下载完整作品`() {
        val dir = temporary.newFolder()
        File(dir, "p_1.jpg").writeBytes(byteArrayOf(1))
        val entry = completed(dir, pageCount = 3)

        assertFalse(isCompleteIllustArtifact(entry, 3))
        File(dir, "p_2.jpg").writeBytes(byteArrayOf(2))
        File(dir, "p_3.jpg").writeBytes(byteArrayOf(3))
        assertTrue(isCompleteIllustArtifact(entry, 3))
    }

    @Test
    fun `缺失空页和 part 残留均不得跳过入队`() {
        val dir = temporary.newFolder()
        val entry = completed(dir, pageCount = 1)
        assertFalse(isCompleteIllustArtifact(entry, 1))
        val page = File(dir, "p_1.jpg").apply { createNewFile() }
        assertFalse(isCompleteIllustArtifact(entry, 1))
        page.writeBytes(byteArrayOf(1))
        val part = File(dir, "p_1.jpg.part").apply { createNewFile() }
        assertFalse(isCompleteIllustArtifact(entry, 1))
        part.delete()
        assertTrue(isCompleteIllustArtifact(entry, 1))
    }

    @Test
    fun `列表缺少页数信息时仍按已保存的作品页数检查`() {
        val dir = temporary.newFolder()
        File(dir, "p_1.jpg").writeBytes(byteArrayOf(1))
        val entry = completed(dir, pageCount = 3)

        assertFalse(isCompleteIllustArtifact(entry, 0))
        assertFalse(isCompleteIllustArtifact(entry, 1))
    }

    @Test
    fun `动图仅在完成产物为非空普通文件时跳过入队`() {
        val dir = temporary.newFolder()
        val file = File(dir, "animation.mp4")
        val entry = completed(file, targetType = "ugoira")
        assertFalse(isCompleteIllustArtifact(entry, 1))
        file.createNewFile()
        assertFalse(isCompleteIllustArtifact(entry, 1))
        file.writeBytes(byteArrayOf(1, 2, 3))
        assertTrue(isCompleteIllustArtifact(entry, 1))
        assertFalse(isCompleteIllustArtifact(entry.copy(localPath = dir.path), 1))
        assertFalse(isCompleteIllustArtifact(entry.copy(status = DownloadEntryEntity.STATUS_PENDING), 1))
    }

    @Test
    fun `无记录和空路径不得判断已经下载`() {
        assertFalse(isCompleteIllustArtifact(null, 1))
        assertFalse(isCompleteIllustArtifact(completed(temporary.root).copy(localPath = ""), 1))
    }

    private fun completed(file: File, pageCount: Int = 1, targetType: String = "illust") = DownloadEntryEntity(
        targetId = 1L,
        targetType = targetType,
        status = DownloadEntryEntity.STATUS_DONE,
        localPath = file.path,
        pageCount = pageCount,
    )
}
