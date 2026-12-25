package com.pixiv.reader.core.network.model

import com.google.gson.Gson
import com.pixiv.api.model.Illust
import com.pixiv.api.model.ImageUrls
import com.pixiv.api.model.MetaPage
import com.pixiv.api.model.Novel
import com.pixiv.api.model.UserPreview
import com.pixiv.reader.core.common.config.ThumbImageQuality
import com.pixiv.reader.core.common.config.coverAspectRatio
import com.pixiv.reader.core.common.model.cardFields
import com.pixiv.reader.core.common.model.previewIllusts
import com.pixiv.reader.core.common.model.squareCover
import com.pixiv.reader.core.common.model.toCardData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CardProjectionTest {
    private val gson = Gson()

    @Test fun oldArtUsesTheSameRatioForBothCoverQualitiesAndKeepsTheFullSource() {
        val raw = """{"id":7,"tags":[null,{"name":" ","translated_name":"sea"}],"width":720,"height":960,
            "image_urls":{"medium":" ","square_medium":"square","large":"large","original":"original"},
            "user":{"profile_image_urls":{"url":"","px_170x170":"author"}}}"""
        val image = gson.fromJson(raw, Illust::class.java)
        val normal = image.cardFields()
        val large = image.cardFields(ThumbImageQuality.LARGE)
        assertEquals(normal.copy(cover = "large"), large)
        assertEquals("square", normal.cover)
        assertEquals(listOf("sea"), normal.tags)
        assertEquals(1, normal.pageCount)
        assertEquals("author", normal.authorAvatar)
        assertEquals(0.75f, coverAspectRatio(image.width, image.height))
        assertEquals("original", image.image_urls?.original)
        assertNull(Illust().cardFields().cover)
        assertEquals("first", Illust(meta_pages = listOf(MetaPage(ImageUrls(medium = "first")))).cardFields().cover)
    }

    @Test fun missingAndRestrictedPreviewImagesCannotDisplaceVisibleOnes() {
        val preview = gson.fromJson("""{"illusts":[null,{},{"visible":false,"image_urls":{"medium":"hidden"}},
            {"is_muted":true,"image_urls":{"medium":"muted"}},{"image_urls":{"square_medium":"a","medium":"b"}},
            {"image_urls":{"medium":"c"}},{"image_urls":{"large":"d"}},{"image_urls":{"large":"e"}}]}""",
            UserPreview::class.java)
        assertEquals(listOf("a", "c", "d"), preview.previewIllusts().map { it.image_urls?.squareCover() })
        assertTrue(gson.fromJson("""{"illusts":null}""", UserPreview::class.java).previewIllusts().isEmpty())
        val novel = gson.fromJson("""{"image_urls":{"medium":"m","square_medium":""},
            "tags":[null,{"translated_name":"","name":"sky"}]}""", Novel::class.java).toCardData()
        assertEquals("m", novel.coverUrl)
        assertEquals(listOf("sky"), novel.tags)
    }
}
