package com.perol.asdpl.pixivez.feature.illust

import com.perol.asdpl.pixivez.data.model.TagsBean
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BookmarkSheetTagsTest {
    private val workTags = BookmarkSheetTags(listOf("a", "b"), emptySet(), null)

    @Test
    fun selectAllPicksTheUpperListAndThenClearsIt() {
        val all = workTags.toggleAll()
        assertEquals(setOf("a", "b"), all.selected)
        assertTrue(all.allSelected)
        assertEquals(emptySet<String>(), all.toggleAll().selected)
        assertFalse(all.select("a", false).allSelected)
        assertFalse(BookmarkSheetTags(emptyList(), emptySet(), null).allSelected)
    }

    @Test
    fun clearingKeepsPickedOwnTags() {
        val tags = BookmarkSheetTags(listOf("a"), setOf("a", "mine"), listOf("mine"))
        assertEquals(setOf("mine"), tags.toggleAll().selected)
    }

    @Test
    fun anExistingBookmarkPicksItsTagsAndShowsTheOnesTheWorkLacks() {
        val detail =
            listOf(
                TagsBean("a", true),
                TagsBean("b", false),
                TagsBean("mine", true),
                TagsBean("other", false),
            )
        val merged = workTags.select("b", true).withDetail(detail, applyRegistered = true)
        assertEquals(listOf("a", "b", "mine"), merged.tags)
        assertEquals(setOf("a", "b", "mine"), merged.selected)
        assertEquals(listOf("other"), merged.ownTags)
    }

    @Test
    fun loadingOwnTagsLaterKeepsTheUsersPicks() {
        val picked = workTags.select("a", true)
        val merged = picked.withDetail(listOf(TagsBean("a", false), TagsBean("mine", false)), applyRegistered = false)
        assertEquals(listOf("a", "b"), merged.tags)
        assertEquals(setOf("a"), merged.selected)
        assertEquals(listOf("mine"), merged.ownTags)
    }

    @Test
    fun typedTagsGoFirstPickedAndLeaveTheOwnList() {
        val tags = BookmarkSheetTags(listOf("a"), emptySet(), listOf("mine", "x"))
        val added = tags.add("mine")
        assertEquals(listOf("mine", "a"), added.tags)
        assertEquals(setOf("mine"), added.selected)
        assertEquals(listOf("x"), added.ownTags)
        assertNull(workTags.add("c").ownTags)
        assertEquals(listOf("a", "b"), workTags.add("a").tags)
    }

    @Test
    fun aRestoredDraftKeepsPickedOwnTagsVisible() {
        val tags = BookmarkSheetTags(listOf("a"), setOf("mine"), listOf("mine", "x"))
        assertEquals(listOf("a", "mine"), tags.draftTags)
    }
}
