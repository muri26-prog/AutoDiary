package com.muri.carlog.core

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * Puts recognised text lines back into the rows of the page, so a table row ("VILICA, D+L ...
 * 403,16") is one line for the parser even when the recognizer returns it column by column.
 *
 * A photo of a sheet is rarely straight: the page is tilted and a folded sheet bends. Rows are
 * therefore found after undoing the page's tilt (the median slope of the lines), and a line joins the
 * row whose centre is nearest, not merely the line read before it.
 */
object OcrLayout {

    /** One recognised line: its text and its four corners (top left, top right, bottom right, bottom left). */
    data class Line(val text: String, val corners: List<Pair<Float, Float>>) {
        val left get() = corners.minOf { it.first }
        val height get() = abs(corners[3].second - corners[0].second).coerceAtLeast(abs(corners[2].second - corners[1].second))
        val slope get() = atan2(corners[1].second - corners[0].second, corners[1].first - corners[0].first)
        val centerX get() = corners.map { it.first }.average().toFloat()
        val centerY get() = corners.map { it.second }.average().toFloat()
    }

    fun rows(lines: List<Line>): String {
        val usable = lines.filter { it.text.isNotBlank() && it.corners.size == 4 }
        if (usable.isEmpty()) return ""
        // Tilt of the page from lines wide enough to measure it.
        val wide = usable.filter { abs(it.corners[1].first - it.corners[0].first) > 3 * it.height }
        val angle = (wide.ifEmpty { usable }).map { it.slope }.sorted().let { it[it.size / 2] }.toDouble()
        val c = cos(-angle).toFloat()
        val s = sin(-angle).toFloat()
        fun straightY(l: Line) = l.centerX * s + l.centerY * c
        val lineHeight = usable.map { it.height }.sorted()[usable.size / 2].coerceAtLeast(1f)

        class Row(var y: Float, val lines: MutableList<Line>)
        val rows = mutableListOf<Row>()
        for (line in usable.sortedBy(::straightY)) {
            val y = straightY(line)
            val tolerance = minOf(line.height, lineHeight) * 0.55f
            val row = rows.filter { abs(it.y - y) < tolerance && it.lines.none { other -> overlaps(other, line) } }.minByOrNull { abs(it.y - y) }
            if (row != null) {
                row.lines += line
                row.y = row.lines.map(::straightY).average().toFloat()
            } else {
                rows += Row(y, mutableListOf(line))
            }
        }
        return rows.sortedBy { it.y }.joinToString("\n") { row -> row.lines.sortedBy { it.left }.joinToString("   ") { it.text } }
    }

    /** Two lines side by side in one row never overlap across; if they do, they are in different rows. */
    private fun overlaps(a: Line, b: Line): Boolean {
        val a0 = a.corners.minOf { it.first }; val a1 = a.corners.maxOf { it.first }
        val b0 = b.corners.minOf { it.first }; val b1 = b.corners.maxOf { it.first }
        return minOf(a1, b1) - maxOf(a0, b0) > 0.3f * minOf(a1 - a0, b1 - b0)
    }
}
