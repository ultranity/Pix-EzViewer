package com.perol.asdpl.pixivez.feature.illust.list

import com.perol.asdpl.pixivez.data.model.IllustX
import com.perol.asdpl.pixivez.data.model.ImageUrlsX
import com.perol.asdpl.pixivez.data.model.ProfileImageUrls
import com.perol.asdpl.pixivez.data.model.Tag
import com.perol.asdpl.pixivez.data.model.UserX
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FilterStateTest {
    @Test
    fun blockedWorkIsHiddenOrMarkedWhenShowBlockedIsEnabled() {
        val item = illust(tags = listOf(Tag("blocked", null)))
        val hidden = FilterState(blockTags = setOf("blocked"))
        val visible = hidden.copy(showBlocked = true)

        assertNull(hidden.evaluate(item, isDownloaded = false))
        assertEquals(WorkVisibility.Blocked, visible.evaluate(item, isDownloaded = false))
    }

    @Test
    fun downloadedFilterUsesTheProvidedDownloadState() {
        val item = illust()

        assertNull(
            FilterState(showDownloaded = false).evaluate(item, isDownloaded = true),
        )
        assertEquals(
            WorkVisibility.Normal,
            FilterState(showDownloaded = false).evaluate(item, isDownloaded = false),
        )
    }

    @Test
    fun aiFilterCountsUnmarkedWorksAsNotAI() {
        val unmarked = illust(aiType = 0)
        val notAI = illust(aiType = 1)
        val aiGenerated = illust(aiType = 2)
        val onlyAI = FilterState(showNotAI = false)
        val noAI = FilterState(showAI = false)

        assertNull(onlyAI.evaluate(unmarked, isDownloaded = false))
        assertNull(onlyAI.evaluate(notAI, isDownloaded = false))
        assertEquals(WorkVisibility.Normal, onlyAI.evaluate(aiGenerated, isDownloaded = false))
        assertEquals(WorkVisibility.Normal, noAI.evaluate(unmarked, isDownloaded = false))
        assertEquals(WorkVisibility.Normal, noAI.evaluate(notAI, isDownloaded = false))
        assertNull(noAI.evaluate(aiGenerated, isDownloaded = false))
    }

    @Test
    fun workRowsUseWorkIdsAsSelectionKeysAndExcludeBlockedWorks() {
        val item = illust(id = 123)

        assertEquals(123L, WorkRow(item, WorkVisibility.Normal).selectionId)
        assertEquals(123L, WorkRow(item, WorkVisibility.Blurred).selectionId)
        assertNull(WorkRow(item, WorkVisibility.Blocked).selectionId)
    }

    @Test
    fun localSortKeepsTheExistingAscendingOrder() {
        val items = listOf(illust(id = 2), illust(id = 1))

        assertEquals(listOf(1, 2), items.sortedWith(LocalSort.IllustId.comparator).map { it.id })
    }

    private fun illust(
        id: Int = 1,
        tags: List<Tag> = emptyList(),
        aiType: Int = 0,
    ) = IllustX(
        id = id,
        title = "work $id",
        type = "illust",
        caption = "",
        restrict = 0,
        user = UserX(10, "user", "account", ProfileImageUrls("")),
        tags = tags,
        tools = emptyList(),
        create_date = "2026-01-01",
        page_count = 1,
        width = 100,
        height = 100,
        sanity_level = 0,
        x_restrict = 0,
        series = null,
        meta = listOf(ImageUrlsX("", "", "", "")),
        total_view = 0,
        total_bookmarks = 0,
        visible = true,
        is_muted = false,
        illust_ai_type = aiType,
        illust_book_style = 0,
    )
}
