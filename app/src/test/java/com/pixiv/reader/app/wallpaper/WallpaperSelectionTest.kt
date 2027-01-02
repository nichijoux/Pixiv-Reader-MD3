package com.pixiv.reader.app.wallpaper

import com.pixiv.api.model.Illust
import com.pixiv.api.model.ImageUrls
import com.pixiv.api.model.MetaSinglePage
import com.pixiv.api.model.Tag
import com.pixiv.api.model.User
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WallpaperSelectionTest {

    @Test
    fun `prefers matching orientation and skips last applied, R18, ugoira, AI and blocked`() {
        val list = listOf(
            sampleIllust(id = 1, w = 1000, h = 1800, xRestrict = 1), // R-18 skipped
            sampleIllust(id = 2, w = 1000, h = 1800, type = "ugoira"), // ugoira skipped
            sampleIllust(id = 3, w = 1000, h = 1800, aiType = 2), // AI skipped
            sampleIllust(id = 4, w = 1000, h = 1800, userId = 99L), // blocked author skipped
            sampleIllust(id = 5, w = 1000, h = 1800), // last applied skipped
            sampleIllust(id = 6, w = 1920, h = 1080), // landscape
            sampleIllust(id = 7, w = 1080, h = 1920), // portrait match!
        )

        val portrait = selectWallpaperCandidate(
            illusts = list,
            preferPortrait = true,
            hideAi = true,
            blockedUsers = setOf(99L),
            blockedWorks = emptySet(),
            lastAppliedId = 5L,
        )
        assertEquals(7L, portrait?.illustId)
        assertEquals("https://i.pximg.net/orig_7.jpg", portrait?.imageUrl)

        val landscape = selectWallpaperCandidate(
            illusts = list,
            preferPortrait = false,
            hideAi = true,
            blockedUsers = setOf(99L),
            blockedWorks = emptySet(),
            lastAppliedId = 5L,
        )
        assertEquals(6L, landscape?.illustId)
    }

    @Test fun invalidMutedOrInvisibleCandidatesNeverReachTheWallpaperService() {
        val pool = listOf(sampleIllust(0, 1200, 800), sampleIllust(3, 1200, 800).copy(visible = false),
            sampleIllust(4, 1200, 800).copy(is_muted = true), sampleIllust(5, 800, 1200))
        assertEquals(5L, selectWallpaperCandidate(pool, false, false, emptySet(), emptySet())?.illustId)
    }

    @Test fun missingTagNamesUseTheVisibleLabelForMuting() {
        val item = sampleIllust(1, 1000, 800).copy(tags = listOf(Tag(null, " Moon ")))
        assertNull(selectWallpaperCandidate(listOf(item), false, false, emptySet(), emptySet(), mutedTags = setOf("moon")))
    }

    @Test fun filteredTagsAndBlockedWorksAreNotEligibleForFallback() {
        val list = listOf(sampleIllust(11, 800, 600).copy(tags = listOf(Tag(" Moon "))), sampleIllust(12, 800, 600))
        assertNull(selectWallpaperCandidate(list, false, false, emptySet(), setOf("illust:12"), mutedTags = setOf("moon")))
    }

    @Test fun repeatedUrlDoesNotWinByUsingADifferentId() {
        val previous = sampleIllust(11, 1000, 800)
        val pool = listOf(previous, previous.copy(id = 12), sampleIllust(13, 800, 1200))
        assertEquals(13L, selectWallpaperCandidate(pool, false, false, emptySet(), emptySet(), 11)?.illustId)
    }

    @Test
    fun `returns null when no safe candidate exists`() {
        val list = listOf(
            sampleIllust(id = 1, w = 1000, h = 1500, xRestrict = 1),
            sampleIllust(id = 2, w = 1000, h = 1500, type = "ugoira"),
        )
        assertNull(
            selectWallpaperCandidate(
                illusts = list,
                preferPortrait = true,
                hideAi = false,
                blockedUsers = emptySet(),
                blockedWorks = emptySet(),
            ),
        )
    }

    private fun sampleIllust(
        id: Long,
        w: Int,
        h: Int,
        xRestrict: Int = 0,
        type: String = "illust",
        aiType: Int = 1,
        userId: Long = 10L,
    ) = Illust(
        id = id,
        title = "Illust $id",
        type = type,
        image_urls = ImageUrls(large = "https://i.pximg.net/large_$id.jpg"),
        user = User(id = userId, name = "Artist"),
        width = w,
        height = h,
        x_restrict = xRestrict,
        illust_ai_type = aiType,
        meta_single_page = MetaSinglePage(original_image_url = "https://i.pximg.net/orig_$id.jpg"),
    )
}
