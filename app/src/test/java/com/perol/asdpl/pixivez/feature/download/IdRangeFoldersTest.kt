package com.perol.asdpl.pixivez.feature.download

import org.junit.Assert.assertEquals
import org.junit.Test

class IdRangeFoldersTest {
    @Test
    fun movesOnlyRecognisedRootPicturesIntoTheirWorkIdFolders() {
        val files =
            listOf(
                IndexRecord("130123456_p0.jpg", "doc:1", PictureName(130123456, 0)),
                IndexRecord("99000001(5_a)_t_[x]_1.png", "doc:2", PictureName(99000001, 1)),
                IndexRecord("ugoira.zip", "doc:3", PictureName(12345678, null)),
                IndexRecord("IMG_20231115_123456.jpg", "doc:4", PictureName(20231115, null, guessed = true)),
                IndexRecord("notes.jpg", "doc:5", null),
                IndexRecord("R-18/130000001_p0.jpg", "doc:6", PictureName(130000001, 0)),
                IndexRecord("Artist_42/88000000_p0.jpg", "doc:7", PictureName(88000000, 0)),
                IndexRecord("12345678/12345678_ugoira0.jpg", "doc:8", PictureName(12345678, null, guessed = true)),
            )

        assertEquals(
            listOf(
                FolderMove("130123456_p0.jpg", "doc:1", "130xxxxxx"),
                FolderMove("99000001(5_a)_t_[x]_1.png", "doc:2", "99xxxxxx"),
                FolderMove("ugoira.zip", "doc:3", "12xxxxxx"),
            ),
            planIdRangeMoves(files),
        )
    }
}
