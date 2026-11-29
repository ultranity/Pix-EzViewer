package com.perol.asdpl.pixivez.feature.illust.list

import com.perol.asdpl.pixivez.data.CardPosition
import kotlin.math.roundToInt

internal fun CardPosition.clampCenter(
    width: Int,
    height: Int,
    size: Int,
): CardPosition {
    val minX = (size / (2f * width)).coerceAtMost(0.5f)
    val minY = (size / (2f * height)).coerceAtMost(0.5f)
    return CardPosition(x.coerceIn(minX, 1f - minX), y.coerceIn(minY, 1f - minY))
}

internal data class CardSnap(
    val position: CardPosition,
    val anchor: CardPosition?,
)

internal fun CardPosition.snapCenter(
    width: Int,
    height: Int,
    size: Int,
    threshold: Int,
): CardSnap {
    val center = clampCenter(width, height, size)
    var nearest = CardSnap(center, null)
    var distanceLimit = threshold * threshold.toFloat()
    for (anchor in snapAnchors) {
        val target = anchor.clampCenter(width, height, size)
        val dx = (center.x - target.x) * width
        val dy = (center.y - target.y) * height
        val distance = dx * dx + dy * dy
        if (distance <= distanceLimit) {
            nearest = CardSnap(target, anchor)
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
): CardRect {
    val center = clampCenter(width, height, size)
    return CardRect(
        ((center.x * width) - (size / 2f)).roundToInt(),
        ((center.y * height) - (size / 2f)).roundToInt(),
        size,
        size,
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
