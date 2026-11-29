package com.perol.asdpl.pixivez.feature.settings

import androidx.lifecycle.ViewModel
import com.perol.asdpl.pixivez.data.CardStyle
import com.perol.asdpl.pixivez.data.appSettings

internal data class CardStyleEdit(
    val style: CardStyle,
    val bookmarkColor: String,
    val highlightColor: String,
)

internal class CardStyleHistory(
    initial: CardStyleEdit,
) {
    private val past = ArrayDeque<CardStyleEdit>()
    var current = initial
        private set

    val canUndo get() = past.isNotEmpty()

    fun commit(edit: CardStyleEdit) {
        if (edit == current) return
        past.addLast(current)
        current = edit
    }

    fun undo(): CardStyleEdit {
        past.removeLastOrNull()?.let { current = it }
        return current
    }
}

internal class CardStyleEditorState : ViewModel() {
    val history =
        CardStyleHistory(
            CardStyleEdit(appSettings.cardStyle.value, appSettings.workBookmarkColor, appSettings.workHighlightColor),
        )
    var bookmarked = true
    var followed = true
    var downloaded = false
}
