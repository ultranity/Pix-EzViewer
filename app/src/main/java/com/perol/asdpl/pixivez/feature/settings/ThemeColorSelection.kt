package com.perol.asdpl.pixivez.feature.settings

internal object ThemeColorSelection {
    fun presetIndex(
        selection: String,
        presetCount: Int,
    ): Int = selection.toIntOrNull()?.coerceIn(0, presetCount - 1) ?: 0
}
