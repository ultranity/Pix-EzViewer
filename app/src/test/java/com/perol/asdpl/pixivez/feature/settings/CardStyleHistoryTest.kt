package com.perol.asdpl.pixivez.feature.settings

import com.perol.asdpl.pixivez.data.CardPosition
import com.perol.asdpl.pixivez.data.CardStylePreset
import com.perol.asdpl.pixivez.data.WorkColorChoice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CardStyleHistoryTest {
    private val initial = CardStyleEdit(CardStylePreset.DEFAULT.style, WorkColorChoice.THEME, WorkColorChoice.THEME)

    @Test
    fun undoRestoresColorsAndLayoutInReverseOrder() {
        val history = CardStyleHistory(initial)
        val preset = initial.copy(style = CardStylePreset.INFO_BAR.style)
        val custom = preset.copy(style = preset.style.copy(avatarDocked = false, avatarPosition = CardPosition(0.17f, 0.5f)))
        val recolored = custom.copy(bookmarkColor = WorkColorChoice.RED, highlightColor = WorkColorChoice.BLUE)

        history.commit(preset)
        history.commit(custom)
        history.commit(recolored)

        assertTrue(history.canUndo)
        assertNull(CardStylePreset.matching(history.current.style))
        assertEquals(custom, history.undo())
        assertEquals(preset, history.undo())
        assertEquals(CardStylePreset.INFO_BAR, CardStylePreset.matching(history.current.style))
        assertEquals(initial, history.undo())
        assertFalse(history.canUndo)
    }

    @Test
    fun equalEditsDoNotConsumeAnUndoStep() {
        val history = CardStyleHistory(initial)
        history.commit(initial.copy())
        assertFalse(history.canUndo)
        assertEquals(initial, history.undo())
    }
}
