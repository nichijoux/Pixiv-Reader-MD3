package com.pixiv.reader.app.navigation

import kotlinx.serialization.KSerializer
import org.junit.Assert.assertEquals
import org.junit.Test

class DestinationContractTest {
    @Test
    fun detailAndProfilePathsKeepTheirSavedStateKeys() {
        checkRoute(IllustDestination.serializer(), "illust", "illustId")
        checkRoute(NovelDestination.serializer(), "novel", "novelId")
        checkRoute(UserDestination.serializer(), "user", "userId")
        checkRoute(NovelSeriesDestination.serializer(), "novel_series", "seriesId")
        checkRoute(MangaSeriesDestination.serializer(), "illust_series", "seriesId")
        checkRoute(BookmarkUsersDestination.serializer(), "illust_bookmark_users", "illustId")
        checkRoute(UserBookmarksDestination.serializer(), "user_bookmarks", "userId")
        checkRoute(UserFollowingDestination.serializer(), "user_following", "userId")
    }

    @Test
    fun optionalArgumentsKeepExistingDefaultsAndStayOutOfThePath() {
        checkRoute(ReaderDestination.serializer(), "reader", "novelId", optional = listOf("toEnd"))
        checkRoute(LocalReaderDestination.serializer(), "local_reader", "novelId", "format", optional = listOf("scope"))
        checkRoute(ViewerDestination.serializer(), "viewer", "illustId", optional = listOf("page"))
        assertEquals(ReaderDestination(42, false), ReaderDestination(42))
        assertEquals(LocalReaderDestination(42, "epub", ""), LocalReaderDestination(42, "epub"))
        assertEquals(ViewerDestination(42, 0), ViewerDestination(42))
    }

    private fun checkRoute(
        serializer: KSerializer<*>,
        name: String,
        vararg required: String,
        optional: List<String> = emptyList(),
    ) {
        val descriptor = serializer.descriptor
        assertEquals(name, descriptor.serialName)
        val (query, path) = (0 until descriptor.elementsCount).partition(descriptor::isElementOptional)
        assertEquals(required.toList(), path.map(descriptor::getElementName))
        assertEquals(optional, query.map(descriptor::getElementName))
    }
}
