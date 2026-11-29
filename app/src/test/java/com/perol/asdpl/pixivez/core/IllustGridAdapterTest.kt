package com.perol.asdpl.pixivez.core

import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.data.model.Illust
import com.perol.asdpl.pixivez.data.model.IllustX
import com.perol.asdpl.pixivez.data.model.ImageUrlsX
import com.perol.asdpl.pixivez.data.model.ProfileImageUrls
import com.perol.asdpl.pixivez.data.model.UserX
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IllustGridAdapterTest {
    @Test
    fun authorAndButtonsSelectTheExistingFourLayouts() {
        assertEquals(R.layout.view_recommand_item_s, IllustGridConfig(false, false).layout)
        assertEquals(R.layout.view_ranking_item_s, IllustGridConfig(true, false).layout)
        assertEquals(R.layout.view_recommand_item, IllustGridConfig(false, true).layout)
        assertEquals(R.layout.view_ranking_item, IllustGridConfig(true, true).layout)
    }

    @Test
    fun identityUsesWorkIdAndReplacementsReachTheHolder() {
        val work = gridTestIllust()
        val replacement = work.copy()
        assertTrue(IllustGridDiff.areItemsTheSame(work, replacement))
        assertFalse(IllustGridDiff.areItemsTheSame(work, work.copy(id = 2)))
        assertTrue(IllustGridDiff.areContentsTheSame(work, work))
        assertFalse(IllustGridDiff.areContentsTheSame(work, replacement))
        assertEquals(GridPayload.WorkReference, IllustGridDiff.getChangePayload(work, replacement))
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun bookmarkAndFollowChangesOnlyRebindActions() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val work = gridTestIllust()
            val bookmarked = work.copy().apply { is_bookmarked = true }
            val followed = work.copy(user = work.user.copy().apply { is_followed = true })

            assertFalse(IllustGridDiff.areContentsTheSame(work, bookmarked))
            assertFalse(IllustGridDiff.areContentsTheSame(work, followed))
            assertEquals(GridPayload.Actions, IllustGridDiff.getChangePayload(work, bookmarked))
            assertEquals(GridPayload.Actions, IllustGridDiff.getChangePayload(work, followed))
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun thumbnailTitleAndLayoutChangesRequestAFullBind() {
        val work = gridTestIllust()
        assertNull(IllustGridDiff.getChangePayload(work, gridTestIllust(thumbnail = "other")))
        assertNull(IllustGridDiff.getChangePayload(work, work.copy(title = "other title")))
        assertNull(IllustGridDiff.getChangePayload(work, work.copy(width = 400)))
        assertNull(IllustGridDiff.getChangePayload(work, work.copy(meta = work.meta + work.meta)))
    }
}

internal fun gridTestIllust(id: Int = 1, thumbnail: String = "thumb"): Illust = IllustX(
    id = id,
    title = "work $id",
    type = "illust",
    caption = "",
    restrict = 0,
    user = UserX(10, "user", "account", ProfileImageUrls("avatar")),
    tags = emptyList(),
    tools = emptyList(),
    create_date = "2026-01-01",
    page_count = 1,
    width = 100,
    height = 100,
    sanity_level = 0,
    x_restrict = 0,
    series = null,
    meta = listOf(ImageUrlsX("", thumbnail, "", thumbnail)),
    total_view = 0,
    total_bookmarks = 0,
    visible = true,
    is_muted = false,
    illust_ai_type = 0,
    illust_book_style = 0,
)
