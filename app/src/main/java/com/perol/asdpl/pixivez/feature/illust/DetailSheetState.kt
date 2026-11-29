package com.perol.asdpl.pixivez.feature.illust

import kotlin.math.abs
import kotlin.math.sign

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

/** A vertical swipe on the artwork that the artwork list could not scroll. */
internal enum class ArtworkSwipe {
    /** The finger moved down, toward the start of the artwork. */
    Down,

    /** The finger moved up, toward the end of the artwork. */
    Up,
}

/**
 * Classifies a finished touch on the artwork. Only a mostly vertical drag past [touchSlop] that either travelled
 * [distance] or was released at [minimumFlingVelocity] counts, and only in a direction the list could not scroll when
 * the touch began. Taps, long presses and horizontal swipes (the pager between works) return `null`.
 */
internal fun artworkSwipe(
    dx: Float,
    dy: Float,
    velocityY: Float,
    touchSlop: Int,
    distance: Int,
    minimumFlingVelocity: Int,
    couldScrollUp: Boolean,
    couldScrollDown: Boolean,
): ArtworkSwipe? {
    if (abs(dy) <= touchSlop || abs(dy) <= abs(dx)) return null
    val flung = abs(velocityY) >= minimumFlingVelocity && sign(velocityY) == sign(dy)
    if (abs(dy) < distance && !flung) return null
    return if (dy > 0) {
        ArtworkSwipe.Down.takeUnless { couldScrollUp }
    } else {
        ArtworkSwipe.Up.takeUnless { couldScrollDown }
    }
}

/**
 * Sheet state after an unscrolled swipe on the artwork. For artwork that fits, any vertical swipe dismisses an opened
 * sheet back to its resting peek. Image-first artwork only reacts to a downward swipe at its start, the same request as
 * scrolling back up; an upward swipe at the end leaves the sheet that reaching the end opened.
 */
internal fun detailSheetAfterArtworkSwipe(
    current: DetailSheetState,
    imageFirst: Boolean,
    swipe: ArtworkSwipe,
): DetailSheetState =
    when {
        imageFirst && swipe == ArtworkSwipe.Up -> current
        current == DetailSheetState.HalfExpanded || current == DetailSheetState.Expanded -> DetailSheetState.Collapsed
        imageFirst && current == DetailSheetState.Hidden -> DetailSheetState.Collapsed
        else -> current
    }
