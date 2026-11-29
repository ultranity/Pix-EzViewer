package com.perol.asdpl.pixivez.feature.download

import org.junit.Assert.assertEquals
import org.junit.Test

class DownloadFolderSplitTest {
    @Test
    fun idRangeFolderUsesLeadingDigits() {
        assertEquals("130xxxxxx", idRangeFolder(130_123_456))
        assertEquals("9xxxxxx", idRangeFolder(9_999_999))
        assertEquals("0xxxxxx", idRangeFolder(999_999))
    }
}
