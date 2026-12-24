package com.jeiel85.gajireon.ui

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.jeiel85.gajireon.core.Board
import com.jeiel85.gajireon.core.Filling
import kotlin.math.floor

/** The paper a board is drawn on: its light, the sheet, the ink of the given numbers, and the pencil of the written ones. */
class Paper(val name: String, ground: Long, sheet: Long, ink: Long, pencil: Long) { val ground = Color(ground); val sheet = Color(sheet); val ink = Color(ink); val pencil = Color(pencil) }
val PAPERS = listOf(Paper("아침", 0xFFF7F1E6, 0xFFFFFDF7, 0xFF4A3B2E, 0xFF2F7FB8), Paper("한낮", 0xFFEEF5EA, 0xFFFBFEF8, 0xFF2F4A2C, 0xFF8A5FB0), Paper("노을", 0xFFFBEADC, 0xFFFFF9F2, 0xFF5B3520, 0xFF2E8C7E), Paper("달밤", 0xFF182236, 0xFF243352, 0xFFE8EEFA, 0xFFFFC66B))
val Board.paper get() = PAPERS[(number - 1) % PAPERS.size]
private val CLASH = Color(0xFFE2574C)
private fun numerals() = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
/** The paint the screen writes numbers with; a picture made off the screen brings its own. */
private val PAINT = numerals()
private val BOLD: Typeface = Typeface.DEFAULT_BOLD
private val PLAIN: Typeface = Typeface.DEFAULT

/** Where the cells of a board lie in [area]; the same for the screen and the touches. */
class Grid(val board: Board, area: Rect, most: Float) {
    /** A split screen can leave no room at all; the cells are then small, never of no size. */
    val cell = minOf(area.width / (board.side + .3f), area.height / (board.side + .3f), most).coerceAtLeast(4f)
    val left = area.center.x - board.side * cell / 2
    val top = area.center.y - board.side * cell / 2
    val sheet = Rect(left, top, left + board.side * cell, top + board.side * cell)
    /** The top left corner of a cell. */
    fun at(c: Int) = Offset(left + c % board.side * cell, top + c / board.side * cell)
    fun cellAt(p: Offset): Int? {
        val x = floor((p.x - left) / cell).toInt(); val y = floor((p.y - top) / cell).toInt()
        return if (x in 0 until board.side && y in 0 until board.side) y * board.side + x else null
    }
}

/** A number with its middle at [at]. */
fun DrawScope.numeral(n: Int, at: Offset, size: Float, colour: Color, bold: Boolean, paint: Paint = PAINT) {
    paint.textSize = size; paint.color = colour.toArgb(); paint.typeface = if (bold) BOLD else PLAIN
    drawContext.canvas.nativeCanvas.drawText("$n", at.x, at.y - (paint.ascent() + paint.descent()) / 2, paint)
}

/** The sheet under the numbers, with a shade under it. */
fun DrawScope.sheet(grid: Grid, paper: Paper) {
    val rim = grid.cell * .12f; val s = grid.sheet
    drawRoundRect(Color.Black.copy(alpha = .12f), s.topLeft - Offset(rim, rim - grid.cell * .06f), Size(s.width + rim * 2, s.height + rim * 2), CornerRadius(grid.cell * .2f))
    drawRoundRect(paper.sheet, s.topLeft - Offset(rim, rim), Size(s.width + rim * 2, s.height + rim * 2), CornerRadius(grid.cell * .2f))
}

/** A wash of [colour] over one cell. */
fun DrawScope.wash(grid: Grid, cell: Int, colour: Color) = drawRect(colour, grid.at(cell), Size(grid.cell, grid.cell))

/** The lines of the board: thin between cells, heavy between boxes and around it all. */
fun DrawScope.lines(grid: Grid, paper: Paper) {
    val b = grid.board; val c = grid.cell; val s = grid.sheet
    for (k in 0..b.side) {
        val wide = k % b.boxWide == 0; val tall = k % b.boxTall == 0
        drawLine(paper.ink.copy(alpha = if (wide) .85f else .22f), Offset(s.left + k * c, s.top), Offset(s.left + k * c, s.bottom), c * if (wide) .05f else .02f, StrokeCap.Round)
        drawLine(paper.ink.copy(alpha = if (tall) .85f else .22f), Offset(s.left, s.top + k * c), Offset(s.right, s.top + k * c), c * if (tall) .05f else .02f, StrokeCap.Round)
    }
}

/** What stands in [cell]: a given number in ink, a written one in pencil (red where it clashes), or the small notes of an empty cell. [grow] swells a number just written. */
fun DrawScope.content(grid: Grid, paper: Paper, filling: Filling, cell: Int, grow: Float = 1f, paint: Paint = PAINT) {
    val b = grid.board; val c = grid.cell; val mid = grid.at(cell) + Offset(c / 2, c / 2); val n = filling.at(cell)
    if (n != 0) { numeral(n, mid, c * .6f * grow, if (filling.clash(cell)) CLASH else if (b.given[cell]) paper.ink else paper.pencil, b.given[cell], paint); return }
    // The notes stand in a small grid of their own, each number at its place.
    val per = b.boxWide; val rows = (b.side + per - 1) / per
    for (k in 1..b.side) if (filling.noted(cell, k)) numeral(k, grid.at(cell) + Offset(c * ((k - 1) % per + .5f) / per, c * ((k - 1) / per + .5f) / rows), c * .78f / maxOf(per, rows), paper.ink.copy(alpha = .62f), false, paint)
}

/** A board as it is given, as a picture for the album. */
fun portrait(board: Board, side: Int = 420) = ImageBitmap(side, side).also {
    CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(it), Size(side.toFloat(), side.toFloat())) {
        val grid = Grid(board, Rect(0f, 0f, side.toFloat(), side.toFloat()).deflate(side * .05f), side.toFloat()); val paint = numerals(); val start = Filling(board)
        sheet(grid, board.paper); lines(grid, board.paper)
        for (c in 0 until board.cells) content(grid, board.paper, start, c, paint = paint)
    }
}
