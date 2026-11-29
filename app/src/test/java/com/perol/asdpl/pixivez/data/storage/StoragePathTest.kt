package com.perol.asdpl.pixivez.data.storage

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StoragePathTest {
    @Test
    fun recognizesFilesSavedForWorks() {
        assertTrue(isSavedPicture("1.JPG"))
        assertTrue(isSavedPicture("1.zip"))
        assertFalse(isSavedPicture("1.txt"))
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
