package com.perol.asdpl.pixivez.feature.illust

import com.perol.asdpl.pixivez.data.model.ImageUrlsX
import com.perol.asdpl.pixivez.feature.illust.list.gridTestIllust
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SquareMediumAdapterTest {
    @Test
    fun diffMatchesWorksByIdAndThumbnailUrl() {
        val original = gridTestIllust(id = 10, thumbnail = "thumb-a")
        val sameId = original.copy(meta = listOf(original.meta.first().withThumbnail("thumb-b")))
        val otherId = gridTestIllust(id = 11, thumbnail = "thumb-a")

        assertTrue(SquareMediumAdapter.DIFF.areItemsTheSame(original, sameId))
        assertFalse(SquareMediumAdapter.DIFF.areItemsTheSame(original, otherId))
        assertFalse(SquareMediumAdapter.DIFF.areContentsTheSame(original, sameId))
        assertTrue(SquareMediumAdapter.DIFF.areContentsTheSame(original, otherId.copy(id = original.id)))
    }

    private fun ImageUrlsX.withThumbnail(url: String) = ImageUrlsX(large, medium, original, url)
}
