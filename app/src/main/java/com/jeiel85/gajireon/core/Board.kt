package com.jeiel85.gajireon.core

import kotlin.random.Random

/**
 * Board [number]: a square of [side] rows and columns, cut into boxes, in which every row, every column and every box is to hold each number from 1 to [side] once.
 * Some numbers are [given]; the rest follow from them in exactly one way.
 * The number seeds everything, so a board is the same for everyone.
 */
class Board(val number: Int) {
    val side = if (number <= 4) 4 else if (number <= 14) 6 else 9
    /** A box is this many cells wide and tall. */
    val boxWide = if (side == 4) 2 else 3
    val boxTall = if (side == 9) 3 else 2
    val cells get() = side * side
    /** The number every cell is to hold, and whether it is shown from the start. */
    val solution = IntArray(side * side)
    val given = BooleanArray(side * side) { true }
    /** For every cell the other cells of its row, its column and its box. */
    val peers: Array<IntArray> = Array(side * side) { c -> (0 until side * side).filter { it != c && (it / side == c / side || it % side == c % side || box(it) == box(c)) }.toIntArray() }

    /** The box [cell] lies in: boxes are counted row by row from the top left, as cells are. */
    fun box(cell: Int) = cell / side / boxTall * (side / boxWide) + cell % side / boxWide

    /** The row, the column and the box of [cell], each as its cells. */
    fun houses(cell: Int) = listOf((0 until cells).filter { it / side == cell / side }, (0 until cells).filter { it % side == cell % side }, (0 until cells).filter { box(it) == box(cell) })

    init {
        val random = Random(number * 7919L + 113)
        check(fill(0, random))
        // Numbers are taken away one by one, in a mixed order, for as long as what is left can be filled in one way only.
        val keep = when (side) { 4 -> 8 - (number - 1) / 2; 6 -> 20 - (number - 5) * 2 / 3; else -> (46 - (number - 15) / 2).coerceAtLeast(32) }
        var shown = cells
        for (c in (0 until cells).shuffled(random)) {
            if (shown <= keep) break
            given[c] = false
            if (ways(IntArray(cells) { if (given[it]) solution[it] else 0 }, 2) == 1) shown-- else given[c] = true
        }
    }

    /** Fills [solution] from [cell] on, trying the numbers in a mixed order. */
    private fun fill(cell: Int, random: Random): Boolean {
        if (cell == cells) return true
        for (n in (1..side).shuffled(random)) {
            if (peers[cell].any { solution[it] == n }) continue
            solution[cell] = n
            if (fill(cell + 1, random)) return true
        }
        solution[cell] = 0
        return false
    }

    /** In how many ways [held] (0 for an empty cell) can be filled, counted no further than [most]. */
    fun ways(held: IntArray, most: Int): Int {
        // The empty cell with the fewest numbers still possible is tried first.
        var best = -1; var least = side + 1; var open = 0
        for (c in 0 until cells) {
            if (held[c] != 0) continue
            var mask = 0; for (p in peers[c]) mask = mask or (1 shl held[p])
            val can = side - Integer.bitCount(mask and ((2 shl side) - 2))
            if (can < least) { least = can; best = c; open = mask }
        }
        if (best < 0) return 1
        var found = 0
        for (n in 1..side) {
            if (open and (1 shl n) != 0) continue
            held[best] = n; found += ways(held, most - found); held[best] = 0
            if (found >= most) break
        }
        return found
    }
}
