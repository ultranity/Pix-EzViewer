package com.perol.asdpl.pixivez.feature.download

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadNotificationPermissionTest {
    @Test
    fun requestsPermissionOnFirstDownloadFromAndroid13() {
        assertFalse(shouldRequestDownloadNotifications(32, false, false))
        assertTrue(shouldRequestDownloadNotifications(33, false, false))
        assertTrue(shouldRequestDownloadNotifications(35, false, false))
    }

    @Test
    fun skipsPromptWhenGrantedOrPreviouslyRequested() {
        assertFalse(shouldRequestDownloadNotifications(35, true, false))
        assertFalse(shouldRequestDownloadNotifications(35, false, true))
    }
}
