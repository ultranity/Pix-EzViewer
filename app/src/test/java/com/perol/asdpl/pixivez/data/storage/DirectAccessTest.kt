package com.perol.asdpl.pixivez.data.storage

import org.junit.Assert.assertEquals
import org.junit.Test

class DirectAccessTest {
    @Test
    fun fileSystemOnlyWhenChosenPermittedAndMapped() {
        assertEquals(DirectAccess.ACTIVE, directAccess(chosen = true, permitted = true, folderMapped = true))
        assertEquals(DirectAccess.OFF, directAccess(chosen = false, permitted = true, folderMapped = true))
        assertEquals(DirectAccess.NO_PERMISSION, directAccess(chosen = true, permitted = false, folderMapped = true))
        assertEquals(DirectAccess.NO_PERMISSION, directAccess(chosen = true, permitted = false, folderMapped = false))
        assertEquals(DirectAccess.UNSUPPORTED_FOLDER, directAccess(chosen = true, permitted = true, folderMapped = false))
    }
}
