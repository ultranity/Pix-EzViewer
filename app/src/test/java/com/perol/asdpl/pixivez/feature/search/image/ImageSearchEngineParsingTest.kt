package com.perol.asdpl.pixivez.feature.search.image

import com.perol.asdpl.pixivez.app.PixivTarget
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageSearchEngineParsingTest {
    @Test
    fun iqdbParsesTheRealMatchRowsAndSimilarity() {
        val result = parseIqdbResponse(fixture("iqdb.html"), "https://iqdb.org/")

        assertTrue(result.items.isNotEmpty())
        assertEquals("https://danbooru.donmai.us/posts/4885675", result.items.first().sourceUrl)
        assertEquals(91.0, result.items.first().similarity!!, 0.0)
    }

    @Test
    fun traceMoeParsesAnimeMetadataAndSceneTime() {
        val result = parseTraceMoeResponse(fixture("tracemoe.json"))
        val first = result.items.first()

        assertEquals("IRODUKU: The World in Colors", first.title)
        assertEquals("13", first.episode)
        assertEquals(68.9754201851639, first.similarity!!, 0.0001)
        assertEquals(1122.87, first.fromSeconds!!, 0.001)
    }

    @Test
    fun sauceNaoJsonTreatsAnAnonymousApiRejectionAsAnInvalidKey() {
        val failure = runCatching { parseSauceNaoResponse(fixture("saucenao.json"), 403) }.exceptionOrNull()

        assertTrue(failure is ImageSearchFailure)
        assertEquals(SearchProblem.SAUCE_INVALID_KEY, (failure as ImageSearchFailure).problem)
    }

    @Test
    fun sauceNaoParsesTheRealAnonymousResponse() {
        val result = parseSauceNaoHtml(fixture("saucenao.html"), "https://saucenao.com/search.php".toHttpUrl(), 200).validateUrls()
        val (visible, folded) = result.splitBySimilarity(ImageSearchEngineId.SAUCE_NAO)
        val pixiv = visible.first()

        assertEquals(3, visible.size)
        assertEquals(4, folded.size)
        assertEquals(PixivTarget.Work(94165837), pixiv.pixivTarget)
        assertEquals(91.13, pixiv.similarity!!, 0.0)
        assertEquals("いたずら", pixiv.title)
        assertEquals("SyHan__", pixiv.author)
        assertEquals("https://img1.saucenao.com/res/pixiv/9416/94165837_p0_master1200.jpg?auth=redacted&exp=0", pixiv.thumbnailUrl)
        assertEquals(PixivTarget.Work(94165837), visible[1].pixivTarget)
        assertEquals("idolmaster", visible[1].title)
        assertEquals("syhan", visible[1].author)
        assertEquals("https://twitter.com/SyHan__/status/1455439388393963521", visible[2].sourceUrl)
        assertEquals(PixivTarget.Work(49426415), folded.first().pixivTarget)
        assertEquals("https://img1.saucenao.com/res/pixiv/4942/manga/49426415_p17.jpg?auth=redacted&exp=0", folded.first().thumbnailUrl)
        assertTrue(folded.last().thumbnailUrl!!.startsWith("https://img1.saucenao.com/rsz/"))
        assertEquals("https://saucenao.com/search.php?url=https%3A%2F%2Fsaucenao.com%2Fuserdata%2Fsample.jpg.png", result.browserUrl)
    }

    @Test
    fun sauceNaoHtmlUsesTheSiteGroupingIndependentlyOfTheScore() {
        val html = fixture("saucenao.html").replace("91.13%", "65%").replace("47.20%", "85%")
        val result = parseSauceNaoHtml(html, "https://saucenao.com/search.php".toHttpUrl(), 200)
        val (visible, folded) = result.splitBySimilarity(ImageSearchEngineId.SAUCE_NAO)

        assertEquals(65.0, visible.first().similarity!!, 0.0)
        assertEquals(85.0, folded.first().similarity!!, 0.0)
    }

    @Test
    fun sauceNaoHtmlDetectsQuotaMessagesAndGeneric429() {
        val url = "https://saucenao.com/search.php".toHttpUrl()

        assertEquals(SearchProblem.SAUCE_DAILY_LIMIT, sauceHtmlFailure("<h1>Daily Search Limit Exceeded.</h1>", url, 200))
        assertEquals(SearchProblem.SAUCE_SHORT_LIMIT, sauceHtmlFailure("<h1>Search Rate Too High</h1>", url, 403))
        assertEquals(SearchProblem.RATE_LIMIT, sauceHtmlFailure("Too Many Requests", url, 429))
        assertEquals(SearchProblem.INVALID_RESPONSE, sauceHtmlFailure("<html>Unexpected response</html>", url, 200))
    }

    @Test
    fun sauceNaoParsesSuccessfulPixivItemsAndBrowserSearchUrl() {
        val body =
            """
            {
              "header": {"status": 0, "query_image_display": "/data/sample.jpg"},
              "results": [
                {
                  "header": {"similarity": "96.4", "thumbnail": "https://img.example/thumb.jpg"},
                  "data": {"pixiv_id": "12345678", "title": "Sample work", "member_name": "Artist"}
                }
              ]
            }
            """.trimIndent()

        val result = parseSauceNaoResponse(body)
        val first = result.items.single()

        assertEquals("https://www.pixiv.net/artworks/12345678", first.sourceUrl)
        assertEquals(96.4, first.similarity!!, 0.0)
        assertEquals("Sample work", first.title)
        assertEquals("https://saucenao.com/search.php?url=https%3A%2F%2Fsaucenao.com%2Fdata%2Fsample.jpg", result.browserUrl)
    }

    @Test
    fun sauceNaoQuotaResponsesAreSpecificAndAnonymous429RemainsActionable() {
        val daily = """{"header":{"status":-1,"long_remaining":0,"message":"Daily limit reached"}}"""
        val short = """{"header":{"status":-1,"short_remaining":0,"message":"30 seconds limit reached"}}"""

        assertEquals(SearchProblem.SAUCE_DAILY_LIMIT, sauceFailure(daily, 429))
        assertEquals(SearchProblem.SAUCE_SHORT_LIMIT, sauceFailure(short, 429))
        assertEquals(SearchProblem.RATE_LIMIT, sauceFailure("Too Many Requests", 429))
    }

    @Test
    fun ascii2dCloudflarePageIsReportedAsChallenge() {
        val failure =
            runCatching {
                parseAscii2dResponse(fixture("ascii2d-cloudflare.html"), "https://ascii2d.net/search/color/abc")
            }.exceptionOrNull()

        assertTrue(failure is ImageSearchFailure)
        val searchFailure = failure as ImageSearchFailure
        assertEquals(SearchProblem.CLOUDFLARE, searchFailure.problem)
        assertEquals("https://ascii2d.net/search/color/abc", searchFailure.browserUrl)
    }

    @Test
    fun ascii2dParsesWorkAndAuthorFromAnItemBox() {
        val html =
            """
            <div class="row item-box">
              <img src="/thumbnail.jpg">
              <div class="detail-box gray-link">
                <a href="https://www.pixiv.net/artworks/123">Work</a>
                <a href="https://www.pixiv.net/users/456">Artist</a>
              </div>
            </div>
            """.trimIndent()
        val item = parseAscii2dResponse(html, "https://ascii2d.net/color/sample").items.single()

        assertEquals(PixivTarget.Work(123), item.pixivTarget)
        assertEquals("Artist", item.author)
        assertEquals("https://ascii2d.net/thumbnail.jpg", item.thumbnailUrl)
    }

    @Test
    fun eHentaiEmptyResultPageProducesNoGalleryRows() {
        val result = parseEHentaiResponse(fixture("ehentai.html"), "https://e-hentai.org/?f_shash=sample")

        assertTrue(result.items.isEmpty())
        assertFalse(result.handoff)
    }

    @Test
    fun eHentaiParsesGalleryLinksAndRejectsUnexpectedMarkup() {
        val html =
            """
            <table class="itg"><tbody><tr><td>
              <a href="/g/123/abc/"><div><div class="glink">Sample gallery</div></div></a>
              <div class="glthumb"><img src="/thumb.jpg"></div>
              <span class="cs">Doujinshi</span>
            </td></tr></tbody></table>
            """.trimIndent()
        val result = parseEHentaiResponse(html, "https://e-hentai.org/")

        assertEquals("https://e-hentai.org/g/123/abc/", result.items.single().sourceUrl)
        assertEquals("https://e-hentai.org/thumb.jpg", result.items.single().thumbnailUrl)
        assertEquals("Sample gallery", result.items.single().title)
        val failure =
            runCatching { parseEHentaiResponse("<html><title>Unexpected</title></html>", "https://e-hentai.org/") }
                .exceptionOrNull()
        assertTrue(failure is ImageSearchFailure)
        assertEquals(SearchProblem.INVALID_RESPONSE, (failure as ImageSearchFailure).problem)
    }

    @Test
    fun resultLinksReusePixivTargetParsing() {
        val item = ImageSearchItem("https://www.pixiv.net/artworks/12345678")

        assertEquals(PixivTarget.Work(12345678), item.pixivTarget)
    }

    private fun fixture(name: String): String = javaClass.getResource("/imagesearch/$name")!!.readText()

    private fun sauceFailure(
        body: String,
        httpCode: Int,
    ): SearchProblem = (runCatching { parseSauceNaoResponse(body, httpCode) }.exceptionOrNull() as ImageSearchFailure).problem

    private fun sauceHtmlFailure(
        body: String,
        url: okhttp3.HttpUrl,
        httpCode: Int,
    ): SearchProblem =
        org.junit.Assert
            .assertThrows(ImageSearchFailure::class.java) { parseSauceNaoHtml(body, url, httpCode) }
            .problem
}
