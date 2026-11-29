package com.perol.asdpl.pixivez.feature.novel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NovelMarkupTest {
    @Test fun chunk_tracks_page_index() {
        val c = chunkNovel("p0[newpage]p1[newpage]p2")
        assertEquals(listOf(0, 1, 2), c.map { it.page })
        assertEquals("p1", (c[1] as NovelChunk.Text).text)
    }

    @Test fun chunk_extracts_images_with_resolved_urls() {
        val c =
            chunkNovel(
                "前文[pixivimage:55]中文[uploadedimage:77]后文",
                resolvePixiv = { if (it == 55) "https://i/m.jpg" else null },
                resolveUploaded = { if (it == "77") "https://i/u.jpg" else null },
            )
        assertEquals(5, c.size)
        val img1 = c[1] as NovelChunk.Image
        assertEquals("https://i/m.jpg", img1.url)
        assertEquals(55, img1.illustId)
        val img2 = c[3] as NovelChunk.Image
        assertEquals("https://i/u.jpg", img2.url)
        assertNull(img2.illustId)
        assertEquals(
            listOf("前文", "中文", "后文"),
            c.filterIsInstance<NovelChunk.Text>().map { it.text },
        )
    }

    @Test fun chunk_keeps_pixivimage_page_suffix_and_unresolved_url() {
        val c = chunkNovel("[pixivimage:55-2]")
        val img = c.single() as NovelChunk.Image
        assertEquals(55, img.illustId) // -页码后缀取基础 id
        assertNull(img.url) // 未解析出 url,由 UI 显示占位
    }

    @Test fun chunk_text_keeps_inline_markers() {
        val c = chunkNovel("[chapter:一][[rb:漢>かん]]正文")
        assertEquals("[chapter:一][[rb:漢>かん]]正文", (c.single() as NovelChunk.Text).text)
    }

    @Test fun chunk_splits_long_page_within_same_page_index() {
        val long = (1..40).joinToString("\n") { "x".repeat(100) }
        val c = chunkNovel("short[newpage]$long")
        assertTrue(c.size > 2)
        assertTrue(c.drop(1).all { it.page == 1 })
    }

    @Test fun chunk_drops_blank_but_keeps_images_of_blank_page() {
        val c = chunkNovel("a[newpage][uploadedimage:1][newpage]b")
        assertEquals(3, c.size)
        assertTrue(c[1] is NovelChunk.Image)
    }

    @Test fun tokenize_plain_only() {
        assertEquals(listOf(NovelToken.Plain("纯文本")), tokenize("纯文本"))
    }

    @Test fun tokenize_all_marker_kinds() {
        val t = tokenize("A[chapter:章]B[[rb:漢>かん]]C[[jumpuri:标>https://e.x]]D[jump:3]E")
        assertEquals(
            listOf(
                NovelToken.Plain("A"),
                NovelToken.Chapter("章"),
                NovelToken.Plain("B"),
                NovelToken.Ruby("漢", "かん"),
                NovelToken.Plain("C"),
                NovelToken.JumpUri("标", "https://e.x"),
                NovelToken.Plain("D"),
                NovelToken.JumpPage(3),
                NovelToken.Plain("E"),
            ),
            t,
        )
    }

    @Test fun tokenize_keeps_malformed_marker_as_plain() {
        assertEquals(listOf(NovelToken.Plain("[chapter:未闭合")), tokenize("[chapter:未闭合"))
    }

    @Test fun artwork_links_support_pixivimage_jumpuri_and_plain_urls() {
        assertEquals(42, parseArtworkId("https://www.pixiv.net/en/artworks/42"))
        assertEquals(43, parseArtworkId("https://www.pixiv.net/member_illust.php?mode=medium&illust_id=43"))
        assertNull(parseArtworkId("https://pixiv.net.example.org/artworks/42"))
        assertNull(parseArtworkId("https://pixiv.net/artworks/999999999999999999999999"))
        assertEquals(
            listOf(NovelToken.ArtworkLink("作品", 44)),
            tokenize("[[jumpuri:作品>https://www.pixiv.net/artworks/44]]"),
        )
        assertEquals(
            listOf(NovelToken.ArtworkLink("https://www.pixiv.net/artworks/45", 45), NovelToken.Plain("，继续阅读")),
            tokenize("https://www.pixiv.net/artworks/45，继续阅读"),
        )
    }

    @Test fun plain_artwork_url_leaves_punctuation_and_adjacent_prose() {
        val url = "https://www.pixiv.net/en/artworks/45?ref=novel"
        assertEquals(
            listOf(NovelToken.ArtworkLink(url, 45), NovelToken.Plain("続き")),
            tokenize(url + "続き"),
        )
        val legacy = "https://www.pixiv.net/member_illust.php?mode=medium&illust_id=46"
        assertEquals(
            listOf(NovelToken.ArtworkLink(legacy, 46), NovelToken.Plain(".")),
            tokenize("$legacy."),
        )
        assertEquals(listOf(NovelChunk.Text(0, "[pixivimage:999999999999]")), chunkNovel("[pixivimage:999999999999]"))
    }

    @Test fun plain_headings_use_rendered_character_offsets() {
        val chapters = extractNovelChapters(chunkNovel("[[rb:前文>ぜんぶん]]\r\n  第2话 故事\n内容\nChapter 3 Ending"))
        assertEquals(listOf("第2话 故事", "Chapter 3 Ending"), chapters.map { it.title })
        assertEquals("前文(ぜんぶん)\r\n  ".length, chapters.first().textOffset)
    }

    @Test fun chapter_extraction_keeps_multiple_targets_in_one_chunk() {
        val chapters = extractNovelChapters(chunkNovel("前文\n[chapter:第一章]\n内容\n[chapter:第二章]\n结束"))
        assertEquals(listOf("第一章", "第二章"), chapters.map { it.title })
        assertTrue(chapters[1].textOffset > chapters[0].textOffset)
        val repeated = extractNovelChapters(chunkNovel("[chapter:同名][chapter:同名]"))
        assertEquals(2, repeated.size)
        assertTrue(repeated[1].textOffset > repeated[0].textOffset)
        assertEquals(emptyList<NovelChapter>(), extractNovelChapters(chunkNovel("正文第2章不是独立标题")))
        assertEquals(emptyList<NovelChapter>(), extractNovelChapters(chunkNovel("[[rb:注>章]]第2章内联")))
    }

    @Test fun chapter_span_is_aligned_when_heading_follows_text() {
        val before = "前文"
        val append =
            chapterSpanAppend(
                existingLength = before.length,
                existingEndsWithNewline = before.endsWith('\n'),
                title = "章节",
            )
        val rendered = before + append.text

        assertEquals("前文\n章节\n", rendered)
        assertEquals('\n', rendered[append.start - 1])
        assertEquals('\n', rendered[append.endExclusive])
    }

    @Test fun chapter_span_does_not_add_duplicate_leading_newline() {
        val before = "前文\n"
        val append =
            chapterSpanAppend(
                existingLength = before.length,
                existingEndsWithNewline = before.endsWith('\n'),
                title = "章节",
            )
        val rendered = before + append.text

        assertEquals("前文\n章节\n", rendered)
        assertEquals('\n', rendered[append.start - 1])
        assertEquals('\n', rendered[append.endExclusive])
    }
}
