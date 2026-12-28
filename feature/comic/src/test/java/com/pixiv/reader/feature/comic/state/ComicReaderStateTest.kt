package com.pixiv.reader.feature.comic.state

import com.pixiv.api.model.ComicPage
import com.pixiv.api.model.ComicReadEpisode
import java.io.File
import org.junit.Assert.assertSame
import org.junit.Test

class ComicReaderStateTest {
    @Test fun retryAndLatePagesStayWithTheirChapter() {
        val episode = ComicReadEpisode(pages = List(3) { ComicPage() })
        val old = ComicReaderUiState.Ready(episode)
        val current = ComicReaderUiState.Ready(episode)
        val pages = current.pages
        val last = ComicPageUi.Ready(File("last"), 300, 400)
        current.updatePage(2, last)
        current.updatePage(1, ComicPageUi.Failed)
        assertSame(ComicPageUi.Failed, pages[1].value)
        current.updatePage(1, ComicPageUi.Loading)
        old.updatePage(0, last)
        assertSame(ComicPageUi.Loading, pages[0].value)
        assertSame(ComicPageUi.Loading, pages[1].value)
        assertSame(last, pages[2].value)
        assertSame(pages, current.pages)
    }
}
