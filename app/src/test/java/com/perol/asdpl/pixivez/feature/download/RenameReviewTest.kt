package com.perol.asdpl.pixivez.feature.download

import org.junit.Assert.assertEquals
import org.junit.Test

class RenameReviewTest {
    @Test
    fun changedNamesAreSelectedAndUnchangedNamesAreNot() {
        assertEquals(
            listOf(
                RenameDiff("old.jpg", "new.jpg", true),
                RenameDiff("same.jpg", "same.jpg", false),
            ),
            buildRenameReview(listOf("old.jpg" to "new.jpg", "same.jpg" to "same.jpg")),
        )
    }
}
