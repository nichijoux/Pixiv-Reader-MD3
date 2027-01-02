package com.pixiv.reader.app.widget

import com.pixiv.api.model.Illust
import com.pixiv.api.model.ImageUrls
import com.pixiv.api.model.Tag
import com.pixiv.api.model.User
import com.pixiv.reader.core.common.config.LocalFilters
import com.pixiv.reader.core.common.config.WidgetSource
import com.pixiv.reader.core.datastore.DeviceSettings
import com.pixiv.reader.core.datastore.PreferencesBackupSnapshot
import com.pixiv.reader.core.datastore.SettingsSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DailyRankingSelectionTest {

    private fun illust(id: Long, userId: Long = id) = Illust(
        id = id,
        user = User(id = userId),
        image_urls = ImageUrls(large = "large:$id"),
    )

    @Test fun selectionUsesNormalizedVisibleTagsAndIgnoresUnrelatedSettings() {
        val state = DeviceSettings(local = LocalFilters(tags = listOf(" Moon ")))
        val (source, filters) = state.widgetSelection()
        val rows = listOf(null, illust(1).copy(tags = listOf(Tag("MOON"))),
            illust(2).copy(tags = listOf(Tag(null, "moon"))), illust(3))
        val items = selectWidgetRanking(rows, false, emptySet(), emptySet(), mutedTags = filters.mutedTags)
        assertEquals(listOf(4), items.map { it.rank })
        assertTrue(state.widgetSelection() != DeviceSettings().widgetSelection())
        assertEquals(source to filters, state.copy(appLockEnabled = true).widgetSelection())
    }

    @Test fun lateCoversMustMatchTheLatestSelectionEvenOnTheSameAccount() {
        val requested = DeviceSettings().widgetSelection()
        fun current(fields: PreferencesBackupSnapshot) = DeviceSettings(SettingsSnapshot(fields)).widgetSelection()
        assertTrue(current(PreferencesBackupSnapshot(hideAi = true)) != requested)
        assertTrue(current(PreferencesBackupSnapshot(widgetSource = WidgetSource.RECOMMENDED.value)) != requested)
        assertEquals(requested, current(PreferencesBackupSnapshot(widgetShowInfo = false)))
    }

    @Test
    fun hiddenAndServerMutedEntriesNeverReachTheHomeScreen() {
        val list = listOf(illust(1).copy(visible = false), illust(2).copy(is_muted = true), illust(3))
        val selected = selectWidgetRanking(list, false, emptySet(), emptySet())
        assertEquals(listOf(3), selected.map { it.rank })
    }

    @Test
    fun `filtered candidates retain their original ranking positions`() {
        val items = selectWidgetRanking(
            illusts = listOf(
                illust(1).copy(x_restrict = 1),
                illust(2).copy(illust_ai_type = 2),
                illust(3, userId = 30),
                illust(4),
                illust(5),
            ),
            hideAi = true,
            blockedUsers = setOf(30),
            blockedWorks = setOf("illust:4"),
        )

        assertEquals(listOf(5L), items.map { it.illust.id })
        assertEquals(listOf(5), items.map { it.rank })
    }

    @Test
    fun `blank large cover falls back to medium and missing covers are skipped`() {
        val items = selectWidgetRanking(
            illusts = listOf(
                illust(1).copy(image_urls = ImageUrls(large = "  ", medium = "medium:1")),
                illust(2).copy(image_urls = ImageUrls()),
                illust(3).copy(image_urls = null),
            ),
            hideAi = false,
            blockedUsers = emptySet(),
            blockedWorks = emptySet(),
        )

        assertEquals(listOf("medium:1"), items.map { it.coverUrl })
        assertEquals(listOf(1), items.map { it.rank })
    }

    @Test
    fun `disabled AI filtering retains AI works and limit stops scanning early`() {
        var accesses = 0
        val source = object : AbstractList<Illust>() {
            override val size = 100_000
            override fun get(index: Int): Illust {
                accesses++
                return illust(index.toLong()).copy(illust_ai_type = 2)
            }
        }
        val items = selectWidgetRanking(source, false, emptySet(), emptySet())

        assertEquals(20, items.size)
        assertEquals(20, accesses)
        assertEquals((1..20).toList(), items.map { it.rank })
        assertTrue(selectWidgetRanking(emptyList(), false, emptySet(), emptySet()).isEmpty())
    }
}
