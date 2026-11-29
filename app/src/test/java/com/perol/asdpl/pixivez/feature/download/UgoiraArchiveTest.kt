package com.perol.asdpl.pixivez.feature.download

import com.perol.asdpl.pixivez.data.model.FramesBean
import com.perol.asdpl.pixivez.feature.download.UgoiraResolution.Large
import com.perol.asdpl.pixivez.feature.download.UgoiraResolution.Medium
import com.perol.asdpl.pixivez.feature.download.UgoiraResolution.Original
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UgoiraArchiveTest {
    @Test
    fun downloadSourceFollowsQualityAndTheLargeZipBound() {
        // Pixiv fits frames inside 1920×1080: a portrait 1080×1920 work is larger than its 1920×1080 ZIP.
        val cases =
            listOf(
                Triple(0, 3000 to 3000, Medium),
                Triple(1, 3000 to 3000, Large),
                Triple(2, 1920 to 1080, Large),
                Triple(2, 1080 to 1080, Large),
                Triple(2, 1080 to 1920, Original),
                Triple(2, 1921 to 500, Original),
                Triple(2, 1800 to 1273, Original),
            )
        for ((quality, size, expected) in cases) {
            assertEquals("$quality $size", expected, ugoiraDownloadResolution(quality, size.first, size.second))
        }
    }

    @Test
    fun playbackStaysOnPixivZips() {
        assertEquals(Medium, ugoiraPlaybackResolution(0))
        assertEquals(Large, ugoiraPlaybackResolution(1))
        assertEquals(Large, ugoiraPlaybackResolution(2))
    }

    @Test
    fun originalsAreOfferedOnlyBeyondTheLargeZip() {
        assertEquals(listOf(Medium, Large), ugoiraResolutions(1920, 1080))
        assertEquals(listOf(Medium, Large, Original), ugoiraResolutions(1240, 2000))
    }

    @Test
    fun playbackPlaysCachedSourcesAndFetchesOnlyWhatIsMissing() {
        assertEquals(UgoiraPlaybackPlan(null, Large), planUgoiraPlayback(Large, emptySet()))
        assertEquals(UgoiraPlaybackPlan(Large, null), planUgoiraPlayback(Large, setOf(Large, Medium)))
        // A better cached source plays without a fetch; original frames only when chosen or the only ones there.
        assertEquals(UgoiraPlaybackPlan(Large, null), planUgoiraPlayback(Medium, setOf(Large)))
        assertEquals(UgoiraPlaybackPlan(Original, null), planUgoiraPlayback(Large, setOf(Original)))
        assertEquals(UgoiraPlaybackPlan(Medium, Large), planUgoiraPlayback(Large, setOf(Medium, Original)))
        assertEquals(UgoiraPlaybackPlan(Original, null), planUgoiraPlayback(Original, setOf(Original, Large)))
        // A smaller one plays while the requested one loads.
        assertEquals(UgoiraPlaybackPlan(Medium, Large), planUgoiraPlayback(Large, setOf(Medium)))
        assertEquals(UgoiraPlaybackPlan(Large, Original), planUgoiraPlayback(Original, setOf(Medium, Large)))
    }

    @Test
    fun cacheKeysSeparateSources() {
        assertEquals("123_600x600.zip", UgoiraKey(123, Medium).zipName)
        assertEquals("123_1920x1080.zip.part", UgoiraKey(123, Large).partName)
        assertEquals("123_original.zip", UgoiraKey(123, Original).zipName)
    }

    @Test
    fun frameUrlsCountFromTheFirstOriginal() {
        val first = "https://i.pximg.net/img-original/img/2026/11/28/20/04/27/152594195_ugoira0.png"
        assertEquals(
            "https://i.pximg.net/img-original/img/2026/11/28/20/04/27/152594195_ugoira12.png",
            ugoiraFrameUrl(first, 12),
        )
    }

    @Test
    fun sourceUrlsAreThePixivZipsOrTheWorkPage() {
        val first = "https://i.pximg.net/img-original/img/2014/11/04/02/25/15/46907945_ugoira0.jpg"
        assertEquals(
            "https://i.pximg.net/img-zip-ugoira/img/2014/11/04/02/25/15/46907945_ugoira1920x1080.zip",
            ugoiraSourceUrl(46907945, first, Large),
        )
        assertEquals(
            "https://i.pximg.net/img-zip-ugoira/img/2014/11/04/02/25/15/46907945_ugoira600x600.zip",
            ugoiraSourceUrl(46907945, first, Medium),
        )
        assertEquals("https://www.pixiv.net/artworks/46907945", ugoiraSourceUrl(46907945, first, Original))
        assertEquals(true, isUgoiraSaveUrl(ugoiraSourceUrl(46907945, first, Large)))
        assertEquals(true, isUgoiraSaveUrl(ugoiraSourceUrl(46907945, first, Original)))
        assertEquals(false, isUgoiraSaveUrl("https://i.pximg.net/img-original/img/2014/11/04/02/25/15/46907945_p0.jpg"))
    }

    @Test
    fun partialZipsContinueOnlyFromTheSameUrlWithAValidator() {
        val url = "https://i.pximg.net/img-zip-ugoira/img/x/1_ugoira600x600.zip"
        val info = UgoiraPartInfo(url, "Mon, 03 Nov 2014 17:22:47 GMT")
        assertEquals(info, decodeUgoiraPartInfo(encodeUgoiraPartInfo(info)))
        assertEquals("Mon, 03 Nov 2014 17:22:47 GMT", ugoiraIfRange(info, url))
        assertNull(ugoiraIfRange(info, url.replace("600x600", "1920x1080")))
        assertNull(ugoiraIfRange(UgoiraPartInfo(url, null), url))
        assertNull(ugoiraIfRange(null, url))
        assertNull(decodeUgoiraPartInfo("broken"))
    }

    @Test
    fun animationJsonRoundTripsAndNamesItsSource() {
        val frames = listOf(FramesBean("000000.png", 40), FramesBean("000001.png", 120))
        val src = "https://i.pximg.net/img-zip-ugoira/img/2014/11/04/02/25/15/46907945_ugoira1920x1080.zip"
        val text = encodeUgoiraAnimation(src, frames)
        val decoded = decodeUgoiraAnimation(text)!!

        assertEquals(listOf("000000.png" to 40, "000001.png" to 120), decoded.frames.map { it.file to it.delay })
        assertEquals("image/png", decoded.mime_type)
        assertEquals(Large, UgoiraResolution.ofSource(decoded.src))
    }

    @Test
    fun animationJsonReadsPixivUtil2AndGalleryDlShapes() {
        val pixivUtil2 =
            """{"src":"https://i.pximg.net/img-zip-ugoira/img/x/1_ugoira600x600.zip","originalSrc":"x","mime_type":"image/jpeg",""" +
                """"frames":[{"file":"000000.jpg","delay":50}],"zipSize":10}"""
        assertEquals(Medium, UgoiraResolution.ofSource(decodeUgoiraAnimation(pixivUtil2)!!.src))
        val galleryDl = """[{"file":"000000.jpg","delay":70},{"file":"000001.jpg","delay":80}]"""
        assertEquals(listOf(70, 80), decodeUgoiraAnimation(galleryDl)!!.frames.map { it.delay })
        assertNull(decodeUgoiraAnimation("""{"frames":[]}"""))
        assertNull(decodeUgoiraAnimation("not json"))
        assertEquals(Original, UgoiraResolution.ofSource("https://i.pximg.net/img-original/img/x/1_ugoira0.jpg"))
    }

    @Test
    fun resumeContinuesOnlyWhereTheServerDoes() {
        assertEquals(UgoiraResume.Append, ugoiraResume(100, 206, "bytes 100-199/200"))
        assertEquals(UgoiraResume.Restart, ugoiraResume(100, 206, "bytes 0-199/200"))
        // The server ignored the range and sent the whole file.
        assertEquals(UgoiraResume.Overwrite, ugoiraResume(100, 200, null))
        assertEquals(UgoiraResume.Overwrite, ugoiraResume(0, 200, null))
        assertEquals(UgoiraResume.Complete, ugoiraResume(200, 416, "bytes */200"))
        assertEquals(UgoiraResume.Restart, ugoiraResume(300, 416, "bytes */200"))
        assertNull(ugoiraResume(0, 404, null))
        assertEquals("bytes=100-", ugoiraRangeHeader(100))
        assertNull(ugoiraRangeHeader(0))
    }

    @Test
    fun evictionDropsLeastRecentlyUsedOverTheLimitAndKeepsActiveFiles() {
        val files =
            listOf(
                UgoiraCacheFile("old.zip", 40, 1),
                UgoiraCacheFile("running.zip.part", 40, 2),
                UgoiraCacheFile("middle.zip", 40, 3),
                UgoiraCacheFile("new.zip", 40, 4),
            )
        assertEquals(listOf("old.zip", "middle.zip"), planUgoiraEviction(files, 80, keep = setOf("running.zip.part")))
        assertEquals(emptyList<String>(), planUgoiraEviction(files, 160, keep = emptySet()))
    }

    @Test
    fun localFramesMatchTheMetadataOnlyWhenComplete() {
        val frames = listOf(FramesBean("000000.jpg", 50), FramesBean("000001.jpg", 60), FramesBean("000002.jpg", 70))
        // Old versions saved originals one by one under their pixiv names.
        val folder = listOf("152207209_ugoira1.jpg", "152207209_ugoira0.jpg", "152207209_ugoira2.jpg", "cover.jpg")
        assertEquals(
            listOf("152207209_ugoira0.jpg", "152207209_ugoira1.jpg", "152207209_ugoira2.jpg"),
            matchUgoiraFrames(152207209, folder, frames),
        )
        // Pixiv's ZIP names, and the same names with the originals' extension.
        assertEquals(
            listOf("000000.jpg", "000001.jpg", "000002.jpg"),
            matchUgoiraFrames(1, listOf("000002.jpg", "000000.jpg", "000001.jpg"), frames),
        )
        assertEquals(
            listOf("000000.png", "000001.png", "000002.png"),
            matchUgoiraFrames(1, listOf("000000.png", "000001.png", "000002.png"), frames),
        )
        // A missing frame, or another work's frames, means the data is not used.
        assertNull(matchUgoiraFrames(152207209, folder - "152207209_ugoira2.jpg", frames))
        assertNull(matchUgoiraFrames(1234567, folder, frames))
        assertNull(matchUgoiraFrames(1, emptyList(), emptyList()))
    }

    @Test
    fun localFrameSizeTellsTheSource() {
        // A portrait work larger than the 1920×1080 bound: pixiv's ZIPs scale it down.
        assertEquals(Original, ugoiraResolutionOfFrames(1080, 1920, 1080, 1920))
        assertEquals(Large, ugoiraResolutionOfFrames(608, 1080, 1080, 1920))
        assertEquals(Medium, ugoiraResolutionOfFrames(338, 600, 1080, 1920))
        assertEquals(Large, ugoiraResolutionOfFrames(1528, 1080, 1800, 1273))
        // A small work has the same frames in every ZIP: the best source counts.
        assertEquals(Large, ugoiraResolutionOfFrames(500, 500, 500, 500))
        // Unknown work size: the bounds alone decide.
        assertEquals(Original, ugoiraResolutionOfFrames(2000, 1240, 0, 0))
        assertEquals(Large, ugoiraResolutionOfFrames(1200, 800, 0, 0))
        assertEquals(Medium, ugoiraResolutionOfFrames(600, 400, 0, 0))
    }

    @Test
    fun fittingNeverEnlarges() {
        assertEquals(608 to 1080, fitInside(1080, 1920, 1920, 1080))
        assertEquals(500 to 500, fitInside(500, 500, 600, 600))
    }

    @Test
    fun sourcePathsComeFromTheSaveStem() {
        val source = UgoiraSource("https://i.pximg.net/img-original/img/x/1_ugoira0.jpg", listOf("xRestrict", "1(title)"), 10, 10)
        assertEquals(listOf("xRestrict", "1(title).zip"), source.zipPath)
    }
}
