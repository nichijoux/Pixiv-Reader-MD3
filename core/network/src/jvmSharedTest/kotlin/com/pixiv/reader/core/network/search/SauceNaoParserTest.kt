package com.pixiv.reader.core.network.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class SauceNaoParserTest {
    @Test
    fun explicitNullFieldsAreTreatedAsMissing() {
        assertEquals(0, SauceNaoParser.parse("""{"header":null,"results":null}""").matches.size)
        assertEquals(0, SauceNaoParser.parse("""{"results":[null,{"header":null,"data":null}]}""").matches.size)
    }

    @Test
    fun `parses pixiv and non-pixiv matches sorted by similarity`() {
        val json = """
            {
              "header": {
                "status": 0,
                "short_remaining": 3,
                "long_remaining": 95
              },
              "results": [
                {
                  "header": {
                    "similarity": "64.25",
                    "thumbnail": "https://img1.saucenao.com/res/a.jpg",
                    "index_name": "Index #9: Danbooru - 12345.jpg"
                  },
                  "data": {
                    "source": "https://www.pixiv.net/artworks/98765432",
                    "creator": ["artist_a", "artist_b"],
                    "ext_urls": ["https://www.pixiv.net/artworks/98765432"]
                  }
                },
                {
                  "header": {
                    "similarity": "93.80",
                    "thumbnail": "https://img1.saucenao.com/res/b.jpg",
                    "index_name": "Index #5: Pixiv Images - 12345678_p0.jpg"
                  },
                  "data": {
                    "title": "Blue Sky",
                    "pixiv_id": 12345678,
                    "member_name": "TestArtist",
                    "member_id": 555666,
                    "ext_urls": ["https://www.pixiv.net/member_illust.php?mode=medium&illust_id=12345678"]
                  }
                }
              ]
            }
        """.trimIndent()

        val result = SauceNaoParser.parse(json)
        assertEquals(3, result.shortRemaining)
        assertEquals(95, result.longRemaining)
        assertEquals(2, result.matches.size)

        val first = result.matches[0]
        assertEquals(93.80, first.similarity, 0.001)
        assertEquals("Pixiv Images", first.indexName)
        assertEquals("Blue Sky", first.title)
        assertEquals("TestArtist", first.authorName)
        assertEquals(12345678L, first.pixivId)
        assertEquals(555666L, first.memberId)

        val second = result.matches[1]
        assertEquals(64.25, second.similarity, 0.001)
        assertEquals("Danbooru", second.indexName)
        assertEquals("artist_a, artist_b", second.authorName)
        assertEquals(98765432L, second.pixivId)
        assertNull(second.memberId)
    }

    @Test
    fun `negative status throws SauceNaoApiException`() {
        val json = """
            {
              "header": {
                "status": -2,
                "message": "Search Rate Too High"
              }
            }
        """.trimIndent()

        val ex = assertThrows(SauceNaoApiException::class.java) {
            SauceNaoParser.parse(json)
        }
        assertEquals(-2, ex.status)
        assertEquals("Search Rate Too High", ex.message)
    }
}
