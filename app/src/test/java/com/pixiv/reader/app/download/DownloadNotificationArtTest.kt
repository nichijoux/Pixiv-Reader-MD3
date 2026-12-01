package com.pixiv.reader.app.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadNotificationArtTest {

    @Test
    fun `progressSweepAngle 边界与最小可见弧度正确`() {
        assertEquals(0f, DownloadNotificationArt.progressSweepAngle(-5), 0.001f)
        assertEquals(0f, DownloadNotificationArt.progressSweepAngle(0), 0.001f)
        assertEquals(8f, DownloadNotificationArt.progressSweepAngle(1), 0.001f)
        assertEquals(180f, DownloadNotificationArt.progressSweepAngle(50), 0.001f)
        assertEquals(360f, DownloadNotificationArt.progressSweepAngle(100), 0.001f)
        assertEquals(360f, DownloadNotificationArt.progressSweepAngle(150), 0.001f)
    }

    @Test
    fun `milestonePositions 按任务数量生成轨道里程碑`() {
        assertTrue(DownloadNotificationArt.milestonePositions(0).isEmpty())
        assertTrue(DownloadNotificationArt.milestonePositions(1).isEmpty())
        assertEquals(listOf(50), DownloadNotificationArt.milestonePositions(2))
        assertEquals(listOf(25, 50, 75), DownloadNotificationArt.milestonePositions(4))
        assertEquals(listOf(20, 40, 60, 80), DownloadNotificationArt.milestonePositions(5))
        assertEquals(listOf(25, 50, 75), DownloadNotificationArt.milestonePositions(12))
    }
}
