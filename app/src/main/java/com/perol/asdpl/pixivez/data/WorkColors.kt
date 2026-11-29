package com.perol.asdpl.pixivez.data

import android.content.Context
import com.google.android.material.color.MaterialColors
import com.perol.asdpl.pixivez.R

internal object WorkColorChoice {
    const val THEME = "theme"
    const val RED = "red"
    const val ORANGE = "orange"
    const val YELLOW = "yellow"
    const val GREEN = "green"
    const val BLUE = "blue"
    const val PURPLE = "purple"

    val choices = listOf(THEME, RED, ORANGE, YELLOW, GREEN, BLUE, PURPLE)

    fun resolve(
        choice: String,
        themeColor: Int,
        primaryColor: Int,
    ): Int {
        val swatch =
            when (choice) {
                RED -> 0xFFD32F2F.toInt()
                ORANGE -> 0xFFE65100.toInt()
                YELLOW -> 0xFFF9A825.toInt()
                GREEN -> 0xFF2E7D32.toInt()
                BLUE -> 0xFF1565C0.toInt()
                PURPLE -> 0xFF6A1B9A.toInt()
                else -> return themeColor
            }
        return MaterialColors.harmonize(swatch, primaryColor)
    }
}

internal fun Context.workHighlightColor(choice: String = appSettings.workHighlightColor): Int =
    WorkColorChoice.resolve(
        choice,
        MaterialColors.getColor(this, com.google.android.material.R.attr.badgeTextColor, "workHighlightColor"),
        MaterialColors.getColor(this, androidx.appcompat.R.attr.colorPrimary, "workHighlightColor"),
    )

internal fun Context.workBookmarkColor(choice: String = appSettings.workBookmarkColor): Int =
    WorkColorChoice.resolve(
        choice,
        MaterialColors.getColor(this, R.attr.workBookmarkColor, "workBookmarkColor"),
        MaterialColors.getColor(this, androidx.appcompat.R.attr.colorPrimary, "workBookmarkColor"),
    )
