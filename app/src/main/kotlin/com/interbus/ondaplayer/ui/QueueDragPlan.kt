package com.interbus.ondaplayer.ui

import kotlin.math.roundToInt

/** Positions refer to occurrences in the displayed queue, including any fixed rows. */
internal data class QueueDragPlan(val keys: List<String>, val slots: List<Int>) {
    fun target(from: Int, displacement: Float, rowPx: Float): Int {
        if (from !in slots) return from
        val desired = from + displacement / rowPx
        val candidate = desired.roundToInt()
        val match = slots.binarySearch(candidate)
        if (match >= 0) return slots[match]
        val insertion = -match - 1
        val before = slots.getOrNull(insertion - 1) ?: return slots.first()
        val after = slots.getOrNull(insertion) ?: return slots.last()
        return if (desired - before <= after - desired) before else after
    }

    fun moved(from: Int, to: Int): List<String>? {
        if (from == to || from !in slots || to !in slots) return null
        return keys.toMutableList().apply { add(to, removeAt(from)) }
    }

    fun previewPosition(index: Int, from: Int, to: Int): Int = when {
        index == from -> to
        from < to && index in (from + 1)..to -> index - 1
        to < from && index in to until from -> index + 1
        else -> index
    }

    fun scrollDelta(
        from: Int,
        displacement: Float,
        pointerY: Float,
        viewportHeight: Int,
        rowPx: Float,
        seconds: Float,
    ): Float {
        if (viewportHeight <= 0 || slots.isEmpty()) return 0f
        val edge = minOf(rowPx, viewportHeight / 3f)
        val top = (1f - pointerY / edge).coerceIn(0f, 1f)
        val bottom = (1f - (viewportHeight - pointerY) / edge).coerceIn(0f, 1f)
        val delta = (bottom * bottom - top * top) * rowPx * 18f * seconds
        val minimum = (slots.first() - from) * rowPx - displacement
        val maximum = (slots.last() - from) * rowPx - displacement
        return delta.coerceIn(minOf(0f, minimum), maxOf(0f, maximum))
    }
}
