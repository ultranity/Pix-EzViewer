package com.perol.asdpl.pixivez.feature.illust.list

import com.perol.asdpl.pixivez.data.CardPosition
import kotlin.math.roundToInt

/*
 * A [CardPosition] is stored in "inside" coordinates: 0..1 moves the overlay from flush with the
 * start/top edge to flush with the end/bottom edge, so it stays fully on the image for any card
 * size. Values below 0 or above 1 push it past the edge, up to the point where its center sits on
 * the edge; the card outline clips the part outside.
 */

private fun outsideRange(
    length: Int,
    overlay: Int,
): Float = if (length > overlay) overlay / (2f * (length - overlay)) else 0f

internal fun CardPosition.clampToImage(
    width: Int,
    height: Int,
    overlayWidth: Int,
    overlayHeight: Int,
): CardPosition {
    val outsideX = outsideRange(width, overlayWidth)
    val outsideY = outsideRange(height, overlayHeight)
    return CardPosition(x.coerceIn(-outsideX, 1f + outsideX), y.coerceIn(-outsideY, 1f + outsideY))
}

/** Converts an overlay center in image pixels to a [CardPosition], without clamping. */
internal fun cardPositionOf(
    centerX: Float,
    centerY: Float,
    width: Int,
    height: Int,
    overlayWidth: Int,
    overlayHeight: Int,
): CardPosition {
    fun axis(
        center: Float,
        length: Int,
        overlay: Int,
    ) = if (length > overlay) (center - overlay / 2f) / (length - overlay) else 0.5f
    return CardPosition(axis(centerX, width, overlayWidth), axis(centerY, height, overlayHeight))
}

internal data class CardSnap(
    val position: CardPosition,
    val anchor: CardPosition?,
    val dock: CardDock? = null,
)

internal enum class CardDock {
    AVATAR_START,
    BOOKMARK_END,
}

internal data class CardDockTarget(
    val dock: CardDock,
    val center: CardPosition,
)

internal fun CardPosition.snapCenter(
    width: Int,
    height: Int,
    overlayWidth: Int,
    overlayHeight: Int,
    threshold: Int,
    dockTargets: List<CardDockTarget> = emptyList(),
): CardSnap {
    val requested = this
    val center = clampToImage(width, height, overlayWidth, overlayHeight)
    val travelX = (width - overlayWidth).coerceAtLeast(1)
    val travelY = (height - overlayHeight).coerceAtLeast(1)
    var nearest = CardSnap(center, null)
    var distanceLimit = threshold * threshold.toFloat()
    for (target in dockTargets) {
        val dx = (requested.x - target.center.x) * travelX
        val dy = (requested.y - target.center.y) * travelY
        val distance = dx * dx + dy * dy
        if (distance <= distanceLimit) {
            nearest = CardSnap(target.center, null, target.dock)
            distanceLimit = distance
        }
    }
    if (nearest.dock != null) return nearest
    if (requested.x <= 0f || requested.x >= 1f || requested.y <= 0f || requested.y >= 1f) return nearest
    for (anchor in snapAnchors) {
        val dx = (center.x - anchor.x) * travelX
        val dy = (center.y - anchor.y) * travelY
        val distance = dx * dx + dy * dy
        if (distance <= distanceLimit) {
            nearest = CardSnap(anchor, anchor)
            distanceLimit = distance
        }
    }
    return nearest
}

private val snapAnchors =
    listOf(0f, 0.5f, 1f).flatMap { x ->
        listOf(0f, 0.5f, 1f).map { y -> CardPosition(x, y) }
    }

internal data class CardRect(
    val left: Int,
    val top: Int,
    val width: Int,
    val height: Int,
) {
    val right get() = left + width
    val bottom get() = top + height

    fun overlaps(other: CardRect): Boolean = left < other.right && right > other.left && top < other.bottom && bottom > other.top
}

internal fun CardPosition.overlayRect(
    width: Int,
    height: Int,
    size: Int,
): CardRect = overlayRect(width, height, size, size)

internal fun CardPosition.overlayRect(
    width: Int,
    height: Int,
    overlayWidth: Int,
    overlayHeight: Int,
): CardRect {
    val position = clampToImage(width, height, overlayWidth, overlayHeight)
    return CardRect(
        (position.x * (width - overlayWidth)).roundToInt(),
        (position.y * (height - overlayHeight)).roundToInt(),
        overlayWidth,
        overlayHeight,
    )
}

internal fun CardRect.avoidOverlays(
    imageWidth: Int,
    imageHeight: Int,
    gap: Int,
    avatar: CardRect?,
    status: CardRect?,
): CardRect? {
    if (avatar?.overlaps(this) != true && status?.overlaps(this) != true) return this

    // The closest free position lies at the original coordinate or alongside an overlay.
    val xPositions = mutableListOf(left)
    val yPositions = mutableListOf(top)
    for (overlay in listOfNotNull(avatar, status)) {
        xPositions += overlay.left - width - gap
        xPositions += overlay.right + gap
        yPositions += overlay.top - height - gap
        yPositions += overlay.bottom + gap
    }

    var closest: CardRect? = null
    var distanceLimit = Int.MAX_VALUE
    for (y in yPositions) {
        for (x in xPositions) {
            val candidate = copy(left = x, top = y)
            if (x < 0 || y < 0 || candidate.right > imageWidth || candidate.bottom > imageHeight) continue
            if (avatar?.overlaps(candidate) == true || status?.overlaps(candidate) == true) continue
            val dx = x - left
            val dy = y - top
            val distance = dx * dx + dy * dy
            if (distance < distanceLimit) {
                closest = candidate
                distanceLimit = distance
            }
        }
    }
    return closest
}
