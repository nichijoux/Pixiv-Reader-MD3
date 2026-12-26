package com.pixiv.reader.app.navigation

import kotlinx.serialization.KSerializer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DestinationContractTest {
    @Test
    fun signedOutRestorationKeepsOnlyLoginAndItsNetworkSettings() {
        assertFalse(shouldResetNavigation(0L, 0L, ROUTE_AUTH, null, null))
        assertFalse(shouldResetNavigation(0L, 0L, ROUTE_SETTINGS, ROUTE_AUTH, "network"))
        assertTrue(shouldResetNavigation(0L, 0L, ROUTE_SETTINGS, ROUTE_AUTH, "privacy"))
        assertTrue(shouldResetNavigation(0L, 0L, ROUTE_SETTINGS, ROUTE_AUTH, null))
        assertTrue(shouldResetNavigation(0L, 0L, ROUTE_SETTINGS, ROUTE_ADD_ACCOUNT, "network"))
        assertTrue(shouldResetNavigation(0L, 0L, ROUTE_DOWNLOADS, ROUTE_AUTH, null))
    }

    @Test
    fun loginLogoutAndAccountSwitchDiscardThePreviousStack() {
        assertTrue(shouldResetNavigation(0L, 7L, ROUTE_SETTINGS, ROUTE_AUTH, "network"))
        assertTrue(shouldResetNavigation(7L, 0L, ROUTE_SETTINGS, ROUTE_AUTH, "network"))
        assertTrue(shouldResetNavigation(7L, 9L, ROUTE_DOWNLOADS, ROUTE_MAIN, null))
        assertFalse(shouldResetNavigation(7L, 7L, ROUTE_DOWNLOADS, ROUTE_MAIN, null))
        assertTrue(shouldResetNavigation(7L, 7L, ROUTE_DOWNLOADS, ROUTE_MAIN, null, newSession = true))
    }

    @Test
    fun detailAndProfilePathsKeepTheirSavedStateKeys() {
        checkRoute(IllustDestination.serializer(), "illust", "illustId")
        checkRoute(LocalIllustDestination.serializer(), "local_illust", "illustId")
        checkRoute(LocalIllustPageDestination.serializer(), "local_illust_page", "illustId", "scopeKey")
        checkRoute(NovelDestination.serializer(), "novel", "novelId")
        checkRoute(UserDestination.serializer(), "user", "userId")
        checkRoute(UserWorksDestination.serializer(), "user_works", "userId", "contentType")
        checkRoute(NovelSeriesDestination.serializer(), "novel_series", "seriesId")
        checkRoute(MangaSeriesDestination.serializer(), "illust_series", "seriesId")
        checkRoute(BookmarkUsersDestination.serializer(), "illust_bookmark_users", "illustId")
        checkRoute(UserBookmarksDestination.serializer(), "user_bookmarks", "userId")
        checkRoute(UserFollowingDestination.serializer(), "user_following", "userId")
    }

    @Test
    fun optionalArgumentsKeepExistingDefaultsAndStayOutOfThePath() {
        checkRoute(ReaderDestination.serializer(), "reader", "novelId", optional = listOf("toEnd"))
        checkRoute(LocalDocumentDestination.serializer(), "local_document", "documentUri")
        checkRoute(LocalReaderDestination.serializer(), "local_reader", "novelId", "format", optional = listOf("scope", "resumeKey"))
        checkRoute(ViewerDestination.serializer(), "viewer", "illustId", optional = listOf("page"))
        assertEquals(ReaderDestination(42, false), ReaderDestination(42))
        assertEquals(LocalReaderDestination(42, "epub", ""), LocalReaderDestination(42, "epub"))
        assertEquals(ViewerDestination(42, 0), ViewerDestination(42))
    }

    @Test
    fun resumeUsesOriginalDownloadScopeAndChecksFullReadingKey() {
        for (scope in listOf("", "series", "partial_0123456789", "partial:oldhash")) {
            val key = "EPUB:$scope"
            val target = LocalReaderDestination.resume(123, key)
            assertEquals(123L, target.novelId)
            assertEquals("EPUB", target.format)
            assertEquals(scope.substringBefore(':'), target.scope)
            assertEquals(key, target.resumeKey)
        }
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
