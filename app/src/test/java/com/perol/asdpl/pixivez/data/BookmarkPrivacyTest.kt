package com.perol.asdpl.pixivez.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BookmarkPrivacyTest {
    @Test
    fun defaultsToPrivateOnlyForR18WhenSettingIsEnabled() {
        assertTrue(resolveBookmarkPrivacy(isR18 = true, privateAdultBookmarks = true, `private` = null))
        assertFalse(resolveBookmarkPrivacy(isR18 = true, privateAdultBookmarks = false, `private` = null))
        assertFalse(resolveBookmarkPrivacy(isR18 = false, privateAdultBookmarks = true, `private` = null))
    }

    @Test
    fun explicitVisibilityOverridesTheDefault() {
        assertFalse(resolveBookmarkPrivacy(isR18 = true, privateAdultBookmarks = true, `private` = false))
        assertTrue(resolveBookmarkPrivacy(isR18 = false, privateAdultBookmarks = false, `private` = true))
    }
}
