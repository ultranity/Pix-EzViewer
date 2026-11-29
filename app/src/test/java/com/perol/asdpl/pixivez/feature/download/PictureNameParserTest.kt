package com.perol.asdpl.pixivez.feature.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PictureNameParserTest {
    private val archive = PictureNameParser("{illustid}({userid}_{name})_{title}_[{tags}]_{part}{type}")

    @Test
    fun defaultArchiveFormatWithAndWithoutPage() {
        assertEquals(PictureName(12345678, 3), archive.parse("12345678(42_name)_title_[tag#tag2]_3.png"))
        assertEquals(PictureName(12345678, 3), archive.parse("12345678(42_name)_title_[tag#tag2]_03.png"))
        assertEquals(PictureName(12345678, null), archive.parse("12345678(42_name)_title_[tag#tag2].jpg"))
        assertEquals(PictureName(12345678, null), archive.parse("12345678(42_name)_title_[tag#tag2].zip"))
    }

    @Test
    fun otherLongNumbersInTitleOrTagsAreNotTheWorkId() {
        assertEquals(
            PictureName(12345678, 2),
            archive.parse("12345678(42_name_9876543)_No.7654321 2024_1_[1234567#tag_5]_2.jpg"),
        )
    }

    @Test
    fun userIdFirstFormat() {
        val parser = PictureNameParser("{userid}_{illustid}_p{part}{type}")

        assertEquals(PictureName(87654321, 2), parser.parse("1234567_87654321_p2.png"))
        assertEquals(PictureName(87654321, null), parser.parse("1234567_87654321.png"))
    }

    @Test
    fun foldersInTheFormatAreNotPartOfTheName() {
        val parser = PictureNameParser("{userid}/{illustid}_{part}{type}")

        assertEquals(PictureName(87654321, 1), parser.parse("87654321_1.jpg"))
        assertEquals(PictureName(87654321, null), parser.parse("87654321.jpg"))
    }

    @Test
    fun pixivOriginalNamesWhenTheFormatDoesNotMatch() {
        assertEquals(PictureName(87654321, 4), archive.parse("87654321_p4.jpg"))
        assertEquals(PictureName(87654321, 0), archive.parse("87654321_p0_master1200.jpg"))
    }

    @Test
    fun legacyNamesFallBackToTheHeuristic() {
        assertEquals(PictureName(12345678, null, guessed = true), archive.parse("12345678(42)_title.jpg"))
        assertEquals(PictureName(12345678, 3, guessed = true), archive.parse("pid_12345678_p3.png"))
        assertEquals(PictureName(12345678, 103, guessed = true), archive.parse("x_12345678_p103.jpg"))
        assertEquals(
            PictureName(12345678, 5, guessed = true),
            PictureNameParser("{title}_{part}{type}").parse("t_12345678_5.jpg"),
        )
    }

    @Test
    fun photosAndScreenshotsAreOnlyGuessesWithoutHugePages() {
        assertEquals(PictureName(20240101, null, guessed = true), archive.parse("Screenshot_20240101_1700000000.png"))
        assertEquals(PictureName(20231115, null, guessed = true), archive.parse("IMG_20231115_123456.jpg"))
        assertEquals(PictureName(20231115, 12, guessed = true), archive.parse("IMG_20231115_12.jpg"))
    }

    @Test
    fun pagesOutsideTheLimitRejectFormatAndPixivMatches() {
        val parser = PictureNameParser("{illustid}_{part}{type}")

        assertEquals(PictureName(87654321, 999), parser.parse("87654321_999.jpg"))
        assertEquals(PictureName(87654321, null, guessed = true), parser.parse("87654321_1000.jpg"))
        assertEquals(PictureName(87654321, null, guessed = true), archive.parse("87654321_p1700000000.jpg"))
        assertEquals(PictureName(87654321, 0), archive.parse("87654321_p0000.jpg"))
    }

    @Test
    fun avatarsAndNamesWithoutWorkIdAreSkipped() {
        assertNull(archive.parse("user_12345678_abc.jpg"))
        assertNull(archive.parse("avatar.png"))
        assertNull(archive.parse("1234567890.png"))
    }
}
