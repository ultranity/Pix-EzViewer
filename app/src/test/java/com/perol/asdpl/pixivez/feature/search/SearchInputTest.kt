package com.perol.asdpl.pixivez.feature.search

import com.perol.asdpl.pixivez.app.PixivLink
import com.perol.asdpl.pixivez.app.PixivTarget
import org.junit.Assert.assertEquals
import org.junit.Test

class SearchInputTest {
    @Test
    fun classifiesBlankDigitsAndText() {
        assertEquals(SearchInput.Empty, classifySearchInput(" \t "))
        assertEquals(SearchInput.Digits("00123"), classifySearchInput(" 00123 "))
        assertEquals(SearchInput.Digits("123456789123"), classifySearchInput("123456789123"))
        assertEquals(SearchInput.Text("blue 42"), classifySearchInput(" blue 42 "))
    }

    @Test
    fun classifiesPixivLinksByTarget() {
        assertEquals(SearchInput.Link(PixivTarget.Work(12)), classifySearchInput(" https://www.pixiv.net/en/artworks/12 "))
        assertEquals(SearchInput.Link(PixivTarget.Artist(34)), classifySearchInput("pixiv://users/34"))
        assertEquals(SearchInput.Link(PixivLink.InvalidId), classifySearchInput("pixiv://users/nope"))
        assertEquals(SearchInput.Link(PixivTarget.Novel(56)), classifySearchInput("https://www.pixiv.net/novel/show.php?id=56"))
        assertEquals(SearchInput.Text("https://example.com/artworks/12"), classifySearchInput("https://example.com/artworks/12"))
    }

    @Test
    fun recognizesClipboardTargets() {
        assertEquals(PixivTarget.Work(123), clipboardTarget("123"))
        assertEquals(PixivTarget.Artist(123), clipboardTarget("pixiv://users/123"))
        assertEquals(null, clipboardTarget("100 cats"))
        assertEquals(null, clipboardTarget("0"))
    }

    @Test
    fun replacesOnlyLastWord() {
        assertEquals("初音ミク", replaceLastSearchWord("初", "初音ミク"))
        assertEquals("猫  blue eyes", replaceLastSearchWord("猫  bl", "blue eyes"))
        assertEquals("猫 風景", replaceLastSearchWord("猫 ", "風景"))
        assertEquals("猫\t風景", replaceLastSearchWord("  猫\t風", "風景"))
        assertEquals("風", lastSearchWord("猫\t風"))
        assertEquals("", lastSearchWord("猫 "))
    }
}
