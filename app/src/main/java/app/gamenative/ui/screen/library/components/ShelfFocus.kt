package app.gamenative.ui.screen.library.components

/** A Shelf cover's shear and turn in degrees. */
internal data class ShelfCoverPose(val tiltDeg: Float, val turnDeg: Float)

/**
 * The pose of the cover at [index] against the focused one: covers before it take the base values, covers after it
 * the after values (falling back to the base ones), and the focused cover the base values unless [focusedFlat].
 */
internal fun shelfCoverPose(
    index: Int,
    focusIndex: Int,
    tilt: Float,
    tiltAfter: Float?,
    turn: Float,
    turnAfter: Float?,
    focusedFlat: Boolean,
): ShelfCoverPose = when {
    index < focusIndex -> ShelfCoverPose(tilt, turn)
    index > focusIndex -> ShelfCoverPose(tiltAfter ?: tilt, turnAfter ?: turn)
    focusedFlat -> ShelfCoverPose(0f, 0f)
    else -> ShelfCoverPose(tilt, turn)
}

/**
 * Where a cover [itemSize] wide starts, measured from the start of the row's content, with its middle at the middle
 * of a row [layoutSize] wide whose content starts [beforeContentPadding] in.
 */
internal fun shelfCenterSnapPosition(layoutSize: Int, itemSize: Int, beforeContentPadding: Int): Int =
    layoutSize / 2 - itemSize / 2 - beforeContentPadding

/** The list scroll offset that puts that cover at the row's middle; the list clamps it at the row's start and end. */
internal fun shelfCenterScrollOffset(layoutSize: Int, itemSize: Int, beforeContentPadding: Int): Int =
    -shelfCenterSnapPosition(layoutSize, itemSize, beforeContentPadding)
