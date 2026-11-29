package com.perol.asdpl.pixivez.feature.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class RestrictFolderPathTest {
    @Test
    fun blankInputUsesDefaultFolder() {
        assertEquals("xRestrict/", normalizeRestrictFolderPath(""))
        assertEquals("xRestrict/", normalizeRestrictFolderPath("  "))
    }

    @Test
    fun customFolderKeepsNestedPathWithOneTrailingSlash() {
        assertEquals("custom/nested/", normalizeRestrictFolderPath("/custom/nested/"))
        assertEquals("custom/", normalizeRestrictFolderPath("custom"))
    }
}
