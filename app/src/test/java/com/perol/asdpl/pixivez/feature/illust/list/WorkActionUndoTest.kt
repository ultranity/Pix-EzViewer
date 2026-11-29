package com.perol.asdpl.pixivez.feature.illust.list

import com.ketch.Status
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkActionUndoTest {
    @Test
    fun newOrRequeuedTasksAreRecorded() {
        assertTrue(wasQueuedByAction(null, null, Status.QUEUED, 2))
        assertTrue(wasQueuedByAction(null, null, Status.SUCCESS, 2))
        assertTrue(wasQueuedByAction(Status.PAUSED, 1, Status.QUEUED, 2))
        assertTrue(wasQueuedByAction(Status.FAILED, 1, Status.PROGRESS, 2))
    }

    @Test
    fun existingActiveAndUnchangedTasksAreNotRecorded() {
        assertFalse(wasQueuedByAction(Status.QUEUED, 1, Status.PROGRESS, 2))
        assertFalse(wasQueuedByAction(Status.STARTED, 1, Status.SUCCESS, 2))
        assertFalse(wasQueuedByAction(Status.PROGRESS, 1, Status.PROGRESS, 2))
        assertFalse(wasQueuedByAction(Status.SUCCESS, 1, Status.SUCCESS, 1))
        assertFalse(wasQueuedByAction(Status.CANCELLED, 1, Status.CANCELLED, 2))
    }

    @Test
    fun undoCancelsOnlyUnfinishedTasks() {
        assertEquals(
            listOf(Status.QUEUED, Status.STARTED, Status.PROGRESS, Status.FAILED, Status.PAUSED),
            Status.entries.filter { it.canCancelForUndo() },
        )
    }
}
