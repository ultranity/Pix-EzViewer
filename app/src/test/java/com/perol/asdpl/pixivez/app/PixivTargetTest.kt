package com.perol.asdpl.pixivez.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PixivTargetTest {
    @Test
    fun parsesExistingPixivLinkForms() {
        assertEquals(PixivTarget.Work(123), parsePixivTarget("https://www.pixiv.net/artworks/123"))
        assertEquals(PixivTarget.Work(123), parsePixivTarget("www.pixiv.net/en/artworks/%31%32%33?ref=abc"))
        assertEquals(PixivTarget.Artist(123), parsePixivTarget("https://www.pixiv.net/users/123"))
        assertEquals(PixivTarget.Artist(123), parsePixivTarget("https://www.pixiv.net/u/123"))
        assertEquals(PixivTarget.Work(123), parsePixivTarget("https://www.pixiv.net/i/123"))
        assertEquals(PixivTarget.Work(123), parsePixivTarget("https://www.pixiv.net/member_illust.php?mode=medium&illust_id=123"))
        assertEquals(PixivTarget.Artist(123), parsePixivTarget("https://www.pixiv.net/member.php?id=123"))
        assertEquals(PixivTarget.Artist(123), parsePixivTarget("pixiv://users/123"))
        assertEquals(PixivTarget.Work(123), parsePixivTarget("pixiv://illusts/123"))
        assertEquals(PixivTarget.Artist(123), parsePixivTarget("https://www.pixiv.net/fanbox/creator/123"))
        assertEquals(PixivTarget.Artist(123), parsePixivTarget("https://alice.fanbox.cc/fanbox/creator/123"))
    }

    @Test
    fun parsesNovelAndPixivMeLinks() {
        assertEquals(PixivTarget.Novel(456), parsePixivTarget("https://www.pixiv.net/novel/show.php?id=456"))
        assertEquals(PixivTarget.Novel(456), parsePixivTarget("pixiv://novels/456"))
        assertEquals(
            PixivTarget.Profile("https://pixiv.me/artist"),
            parsePixivTarget("https://pixiv.me/artist"),
        )
    }

    @Test
    fun rejectsNonPixivLinksAndInvalidIds() {
        assertNull(parsePixivTarget("https://example.com/artworks/123"))
        assertNull(parsePixivTarget("https://www.pixiv.net/artworks/not-a-number"))
        assertNull(parsePixivTarget("https://www.pixiv.net/novel/show.php?id=nope"))
        assertNull(parsePixivTarget("not a link"))
        assertNull(parsePixivTarget("https://pixiv.net.example.com/artworks/123"))
        assertEquals(PixivLink.InvalidId, parsePixivLink("pixiv://users/999999999999"))
        assertEquals(PixivLink.InvalidId, parsePixivLink("https://www.pixiv.net/member.php?id=-1"))
    }
}
