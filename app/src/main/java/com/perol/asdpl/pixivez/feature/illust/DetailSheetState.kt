package com.perol.asdpl.pixivez.feature.illust

internal enum class DetailSheetState { Hidden, Collapsed, HalfExpanded, Expanded }

/**
 * Image-first rules for the info sheet while the artwork list scrolls. They only apply when the artwork does not fit
 * above the sheet (a long image or several pages); artwork that fits never moves the sheet.
 *
 * - Scrolling down hides the collapsed sheet; an opened sheet stays open.
 * - Scrolling down onto the end of the artwork opens the sheet once, to its half-expanded stop, which for image-first
 *   artwork is the height left below the last picture. After the sheet collapses near the end, it opens
 *   there again only once the user has scrolled back at least [rearmDistance] (one screen of artwork), so looking at
 *   the last picture again does not bring the sheet back over it.
 * - Scrolling back up by at least [collapseDistance] in total collapses a hidden or opened sheet to its header.
 */
internal class DetailSheetScrollRule(
    private val collapseDistance: Int,
) {
    var rearmDistance = Int.MAX_VALUE
    private var upward = 0

    // Net distance scrolled back up since the end was last visible; unknown until the user first reaches it.
    private var fromEnd = Int.MAX_VALUE
    private var endOpens = true

    /** Call when the user starts dragging the sheet, so the collapse distance counts from there. */
    fun reset() {
        upward = 0
    }

    fun onSettled(state: DetailSheetState) {
        upward = 0
        if (state == DetailSheetState.Collapsed && fromEnd < rearmDistance) endOpens = false
    }

    fun next(
        current: DetailSheetState,
        imageFirst: Boolean,
        dy: Int,
        atEnd: Boolean,
    ): DetailSheetState {
        if (dy == 0) return current
        fromEnd =
            when {
                atEnd -> 0
                fromEnd == Int.MAX_VALUE -> fromEnd
                else -> (fromEnd.toLong() - dy).coerceIn(0, Int.MAX_VALUE.toLong() - 1).toInt()
            }
        if (fromEnd != Int.MAX_VALUE && fromEnd >= rearmDistance) endOpens = true
        if (!imageFirst) return current
        if (dy > 0) {
            upward = 0
            return when (current) {
                DetailSheetState.Hidden, DetailSheetState.Collapsed ->
                    when {
                        !atEnd -> DetailSheetState.Hidden
                        endOpens -> {
                            endOpens = false
                            DetailSheetState.HalfExpanded
                        }
                        else -> DetailSheetState.Collapsed
                    }
                DetailSheetState.HalfExpanded, DetailSheetState.Expanded -> current
            }
        }
        upward -= dy
        if (upward < collapseDistance) return current
        upward = 0
        return DetailSheetState.Collapsed
    }
}
