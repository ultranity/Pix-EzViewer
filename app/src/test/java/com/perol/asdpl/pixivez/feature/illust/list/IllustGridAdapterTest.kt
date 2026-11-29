package com.perol.asdpl.pixivez.feature.illust.list

import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.data.model.Illust
import com.perol.asdpl.pixivez.data.model.IllustX
import com.perol.asdpl.pixivez.data.model.ImageUrlsX
import com.perol.asdpl.pixivez.data.model.ProfileImageUrls
import com.perol.asdpl.pixivez.data.model.UserX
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
        val row = WorkRow(work, WorkVisibility.Normal)
        val replacement = row.copy(illust = work.copy())
        assertTrue(IllustGridDiff.areItemsTheSame(row, replacement))
        assertFalse(IllustGridDiff.areItemsTheSame(row, row.copy(illust = work.copy(id = 2))))
        assertTrue(IllustGridDiff.areContentsTheSame(row, row))
        assertFalse(IllustGridDiff.areContentsTheSame(row, replacement))
        assertEquals(GridPayload.WorkReference, IllustGridDiff.getChangePayload(row, replacement))
    }

    @Test
    fun bookmarkAndFollowChangesOnlyRebindActionsForTheSameCachedWork() {
        val work = gridTestIllust()
        val before = WorkRow(work, WorkVisibility.Normal)
        work.is_bookmarked = true
        val bookmarked = WorkRow(work, WorkVisibility.Normal)
        work.user.is_followed = true
        val followed = WorkRow(work, WorkVisibility.Normal)

        assertFalse(IllustGridDiff.areContentsTheSame(before, bookmarked))
        assertFalse(IllustGridDiff.areContentsTheSame(bookmarked, followed))
        assertEquals(GridPayload.Actions, IllustGridDiff.getChangePayload(before, bookmarked))
        assertEquals(GridPayload.Actions, IllustGridDiff.getChangePayload(bookmarked, followed))
    }

    @Test
    fun visibilityChangeRebindsTheImage() {
        val row = WorkRow(gridTestIllust(), WorkVisibility.Normal)
        val blocked = row.copy(visibility = WorkVisibility.Blocked)
        assertEquals(GridPayload.Visibility, IllustGridDiff.getChangePayload(row, blocked))
        assertNull(IllustGridDiff.getChangePayload(row, blocked.copy(bookmarked = true)))
    }

    @Test
    fun thumbnailTitleAndLayoutChangesRequestAFullBind() {
        val work = gridTestIllust()
        val row = WorkRow(work, WorkVisibility.Normal)
        assertNull(IllustGridDiff.getChangePayload(row, row.copy(illust = gridTestIllust(thumbnail = "other"))))
        assertNull(IllustGridDiff.getChangePayload(row, row.copy(illust = work.copy(title = "other title"))))
        assertNull(IllustGridDiff.getChangePayload(row, row.copy(illust = work.copy(width = 400))))
        assertNull(IllustGridDiff.getChangePayload(row, row.copy(illust = work.copy(meta = work.meta + work.meta))))
    }
}

internal fun gridTestIllust(
    id: Int = 1,
    thumbnail: String = "thumb",
): Illust =
    IllustX(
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
