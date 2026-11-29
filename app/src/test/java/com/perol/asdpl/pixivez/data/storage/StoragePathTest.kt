package com.perol.asdpl.pixivez.data.storage

import com.perol.asdpl.pixivez.feature.download.PictureName
import com.perol.asdpl.pixivez.feature.download.parsePictureName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StoragePathTest {
    @Test
    fun parsesIllustrationAndPageFromSavedNames() {
        assertEquals(PictureName(12345678, null), parsePictureName("12345678(42)_title.jpg"))
        assertEquals(PictureName(12345678, 3), parsePictureName("pid_12345678_p3.png"))
        assertEquals(PictureName(12345678, 12), parsePictureName("12345678_p12.zip"))
        assertEquals(PictureName(12345678, 103), parsePictureName("12345678_p103.jpg"))
    }

    @Test
    fun ignoresNamesWithoutIllustrationId() {
        assertNull(parsePictureName("avatar.png"))
        assertNull(parsePictureName("1234567890.png"))
    }

    @Test
    fun storageRootRequiresPreferenceGrantAndReachableDocument() {
        assertTrue(hasUsableRoot(true, true, true, true))
        assertFalse(hasUsableRoot(false, true, true, true))
        assertFalse(hasUsableRoot(true, false, true, true))
        assertFalse(hasUsableRoot(true, true, false, true))
        assertFalse(hasUsableRoot(true, true, true, false))
    }

    @Test
    fun rejectsStoragePathTraversal() {
        assertTrue(isSafeStoragePath(listOf("Artist", "123.jpg")))
        assertFalse(isSafeStoragePath(listOf("..", "outside.jpg")))
        assertFalse(isSafeStoragePath(listOf("folder/name.jpg")))
    }
}
