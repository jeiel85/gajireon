package com.jeiel85.gajireon.core

/** One board being filled in: the numbers written and the small notes made so far. [log] is an earlier [Filling.log]. */
class Filling(val board: Board, log: String = "") {
    private val held = IntArray(board.cells)
    private val noted = IntArray(board.cells)
    private val moves = ArrayList<String>()

    init {
        reset()
        // A log is used only when every move in it could have been made.
        val old = log.split(",").filter { it.isNotEmpty() }
        if (!old.all { move ->
                val mark = move.indexOfAny(charArrayOf('=', '~')); val cell = move.take(maxOf(mark, 0)).toIntOrNull(); val n = move.drop(mark + 1).toIntOrNull()
                mark > 0 && cell != null && n != null && if (move[mark] == '=') write(cell, n) else note(cell, n)
            }) reset()
    }

    fun reset() { for (c in held.indices) { held[c] = if (board.given[c]) board.solution[c] else 0; noted[c] = 0 }; moves.clear() }

    /** The number in [cell], 0 when it is empty. */
    fun at(cell: Int) = held[cell]
    /** Whether the small number [n] is noted in [cell]. */
    fun noted(cell: Int, n: Int) = noted[cell] and (1 shl n) != 0
    /** Whether the number in [cell] stands a second time in its row, its column or its box. */
    fun clash(cell: Int) = held[cell] != 0 && board.peers[cell].any { held[it] == held[cell] }
    /** How many times [n] has still to be written before it stands in every row. */
    fun left(n: Int) = board.side - held.count { it == n }
    val log get() = moves.joinToString(",")
    /** How many numbers and notes have been written or taken away. */
    val count get() = moves.size
    /** How many cells are still empty. */
    val empty get() = held.count { it == 0 }
    val done get() = held.indices.all { held[it] == board.solution[it] }

    /**
     * Writes [n] in [cell], or empties it with 0: its number, or else all its notes at once.
     * False when the cell holds a given number, when nothing would change, or when the board is done.
     */
    fun write(cell: Int, n: Int): Boolean {
        if (done || cell !in held.indices || n !in 0..board.side || board.given[cell] || (held[cell] == n && (n != 0 || noted[cell] == 0))) return false
        // A number written takes the notes of its cell away, and its own note from the cells that can no longer hold it.
        held[cell] = n; noted[cell] = 0
        if (n != 0) for (p in board.peers[cell]) noted[p] = noted[p] and (1 shl n).inv()
        moves += "$cell=$n"
        return true
    }

    /** Notes the small number [n] in [cell], or takes that note away. False when the cell holds a number, or when the board is done. */
    fun note(cell: Int, n: Int): Boolean {
        if (done || cell !in held.indices || n !in 1..board.side || held[cell] != 0) return false
        noted[cell] = noted[cell] xor (1 shl n); moves += "$cell~$n"
        return true
    }

    /** Takes the last move back; false when there is none, or the board is done. */
    fun undo(): Boolean {
        if (moves.isEmpty() || done) return false
        val keep = moves.dropLast(1); reset()
        for (move in keep) { val mark = move.indexOfAny(charArrayOf('=', '~')); val cell = move.take(mark).toInt(); val n = move.drop(mark + 1).toInt(); if (move[mark] == '=') write(cell, n) else note(cell, n) }
        return true
    }

    /**
     * A cell and the number that belongs in it: first a cell that holds a wrong number, else the empty cell that the fewest numbers are still possible for.
     * Null when the board is done.
     */
    fun hint(): Pair<Int, Int>? {
        if (done) return null
        held.indices.firstOrNull { held[it] != 0 && held[it] != board.solution[it] }?.let { return it to board.solution[it] }
        val cell = held.indices.filter { held[it] == 0 }.minByOrNull { c -> (1..board.side).count { n -> board.peers[c].none { held[it] == n } } }!!
        return cell to board.solution[cell]
    }
}
