package com.perol.asdpl.pixivez.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CardStylePresetTest {
    @Test
    fun defaultUsesTheDefaultCardStyle() {
        assertEquals(CardStyle(), CardStylePreset.DEFAULT.style)
    }

    @Test
    fun minimalKeepsOnlyASmallBookmarkButton() {
        assertEquals(
            CardStyle(avatarVisible = false, badgeVisible = false, bookmarkSize = CardSize.SMALL),
            CardStylePreset.MINIMAL.style,
        )
    }

    @Test
    fun infoBarShowsBothTextLinesAndDocksTheAvatarAndBookmark() {
        assertEquals(
            CardStyle(authorVisible = true, titleVisible = true, avatarDocked = true, bookmarkDocked = true),
            CardStylePreset.INFO_BAR.style,
        )
    }

    @Test
    fun matchingRequiresTheWholeStyleToEqualAPreset() {
        for (preset in CardStylePreset.entries) {
            assertEquals(preset, CardStylePreset.matching(preset.style.copy()))
            assertNull(CardStylePreset.matching(preset.style.copy(avatarPosition = CardPosition(0.25f, 0.5f))))
            assertNull(CardStylePreset.matching(preset.style.copy(bookmarkOpacity = 75)))
        }
        assertNull(CardStylePreset.matching(CardStylePreset.INFO_BAR.style.copy(avatarDocked = false)))
        assertEquals(CardStylePreset.DEFAULT, CardStylePreset.matching(CardStyle(avatarVisible = false).copy(avatarVisible = true)))
    }
}
