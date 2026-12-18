package com.example.deckbridge.ui.hardware

import kotlin.math.roundToInt

/** Divide in pixels so independently rounded gaps cannot shrink the last row or column. */
internal fun squarePadSide(
    width: Int,
    height: Int,
    columns: Int,
    rows: Int,
    gap: Int,
    minimum: Int,
    maximum: Int,
): Int {
    require(columns > 0 && rows > 0 && gap >= 0 && minimum > 0 && maximum >= minimum)
    val across = (width - (columns - 1) * gap) / columns
    val down = (height - (rows - 1) * gap) / rows
    return minOf(across, down).coerceIn(minimum, maximum)
}

internal fun padDropIndex(index: Int, columns: Int, rows: Int, stride: Int, dx: Float, dy: Float): Int? {
    val x = index % columns + (dx / stride).roundToInt()
    val y = index / columns + (dy / stride).roundToInt()
    return if (x in 0 until columns && y in 0 until rows) y * columns + x else null
}
