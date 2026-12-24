package com.jeiel85.gajireon

import com.jeiel85.gajireon.core.Board
import com.jeiel85.gajireon.core.Filling
import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class CoreTest {
    private val boards = (1..36).map { Board(it) }
    private fun Filling.held() = IntArray(board.cells) { at(it) }
    /** The rows, columns and boxes of a board, each as its cells, worked out here from the size of its boxes. */
    private fun houses(b: Board): List<List<Int>> {
        val s = b.side
        return (0 until s).map { r -> (0 until s).map { r * s + it } } + (0 until s).map { c -> (0 until s).map { it * s + c } } +
            (0 until s / b.boxTall).flatMap { by -> (0 until s / b.boxWide).map { bx -> (0 until b.boxTall).flatMap { y -> (0 until b.boxWide).map { x -> (by * b.boxTall + y) * s + bx * b.boxWide + x } } } }
    }
    /** In how many ways [held] can be filled, counted to two: every empty cell in turn, every number that stands nowhere in its houses. */
    private fun ways(b: Board, held: IntArray, of: List<List<Int>>): Int {
        val cell = held.indices.filter { held[it] == 0 }.minByOrNull { c -> (1..b.side).count { n -> of.filter { c in it }.none { h -> h.any { held[it] == n } } } } ?: return 1
        var found = 0
        for (n in 1..b.side) { if (of.filter { cell in it }.any { h -> h.any { held[it] == n } }) continue; held[cell] = n; found += ways(b, held, of); held[cell] = 0; if (found >= 2) break }
        return found
    }

    @Test fun `every board has one way to be filled, the same each time`() {
        val told = StringBuilder()
        for (board in boards) {
            val s = board.side; val of = houses(board)
            assertEquals(3 * s, of.size); assertTrue(of.all { it.size == s })
            // What is to stand in the cells holds every number once in every row, column and box.
            for (h in of) assertEquals((1..s).toList(), h.map { board.solution[it] }.sorted())
            for (c in 0 until board.cells) assertEquals(of.filter { c in it }.flatten().toSet() - c, board.peers[c].toSet())
            // What is given leaves one way and no other; with any one more number taken away it would still be a board, but need not be.
            val shown = IntArray(board.cells) { if (board.given[it]) board.solution[it] else 0 }
            assertEquals("board ${board.number}", 1, ways(board, shown.copyOf(), of)); assertEquals(1, board.ways(shown.copyOf(), 2))
            val again = Board(board.number); assertArrayEquals(board.solution, again.solution); assertArrayEquals(board.given, again.given)
            told.append("${board.number}:${s}x$s ${board.given.count { it }}; ")
        }
        println(told)
        assertEquals(listOf(4, 6, 9), boards.map { it.side }.distinct()); assertEquals(2 to 2, boards[0].boxWide to boards[0].boxTall); assertEquals(3 to 2, boards[5].boxWide to boards[5].boxTall); assertEquals(3 to 3, boards[20].boxWide to boards[20].boxTall)
        // Later boards of a size give fewer numbers; none gives so few that it is a chore, or so many that nothing is left to do.
        for (b in boards) { val shown = b.given.count { it }; assertTrue("board ${b.number} gives $shown", shown in when (b.side) { 4 -> 5..8; 6 -> 12..20; else -> 30..46 }) }
        assertTrue(boards[0].given.count { it } >= boards[3].given.count { it }); assertTrue(boards[4].given.count { it } > boards[13].given.count { it }); assertTrue(boards[14].given.count { it } > boards[35].given.count { it })
    }

    @Test fun `a number can be written in any cell that is not given, and clashes are told`() {
        var written = 0; var refused = 0; var clashes = 0
        for (board in boards.filter { it.number % 3 == 1 }) {
            val f = Filling(board); val random = Random(board.number); val of = houses(board)
            repeat(500) {
                val cell = random.nextInt(-1, board.cells + 1); val n = random.nextInt(-1, board.side + 2); val was = f.held(); val count = f.count
                val can = cell in 0 until board.cells && n in 0..board.side && !board.given[cell] && was[cell] != n
                assertEquals(can, f.write(cell, n))
                if (can) { written++; assertEquals(was.mapIndexed { c, v -> if (c == cell) n else v }, f.held().toList()); assertEquals(count + 1, f.count) } else { refused++; assertArrayEquals(was, f.held()); assertEquals(count, f.count) }
                // A cell clashes when its number stands a second time in its row, column or box.
                for (c in 0 until board.cells) { val twice = f.at(c) != 0 && of.filter { c in it }.any { h -> h.count { f.at(it) == f.at(c) } > 1 }; assertEquals(twice, f.clash(c)); if (twice) clashes++ }
                for (k in 1..board.side) assertEquals(board.side - f.held().count { it == k }, f.left(k))
                assertEquals(f.held().count { it == 0 }, f.empty)
            }
            for (c in 0 until board.cells) if (board.given[c]) assertEquals(board.solution[c], f.at(c))
        }
        assertTrue("$written written, $refused refused, $clashes clashes seen", written > 1500 && refused > 800 && clashes > 5000)
    }

    @Test fun `small notes come and go, and a number written takes them away where they no longer hold`() {
        val board = boards[20]; val f = Filling(board); val open = (0 until board.cells).filter { !board.given[it] }
        val a = open[0]; val given = (0 until board.cells).first { board.given[it] }
        assertTrue(f.note(a, 3)); assertTrue(f.noted(a, 3)); assertFalse(f.noted(a, 4)); assertTrue(f.note(a, 4)); assertTrue(f.note(a, 3)); assertFalse(f.noted(a, 3)); assertTrue(f.noted(a, 4))
        assertEquals(0, f.at(a)); assertEquals(3, f.count); assertEquals("$a~3,$a~4,$a~3", f.log)
        // No note in a given cell, none in a cell that holds a number, none of a number the board does not have.
        assertFalse(f.note(given, 1)); assertFalse(f.note(a, 0)); assertFalse(f.note(a, board.side + 1)); assertFalse(f.note(-1, 1)); assertFalse(f.note(board.cells, 1))
        // Every open peer of a is noted with 5, and so is a cell that is no peer; writing 5 in a takes the note from the peers alone, and all notes from a.
        val peers = board.peers[a].filter { !board.given[it] }; val far = open.first { it != a && it !in board.peers[a] }
        for (p in peers + far) assertTrue(f.note(p, 5)); assertTrue(f.note(a, 5))
        assertTrue(f.write(a, 5))
        assertTrue((1..board.side).none { f.noted(a, it) }); assertTrue(peers.none { f.noted(it, 5) }); assertTrue(f.noted(far, 5))
        assertFalse(f.note(a, 2)); assertTrue(f.write(a, 0)); assertTrue(f.note(a, 2)); assertTrue(peers.none { f.noted(it, 5) })
        // Emptying a cell that holds no number takes all its notes away as one move, which one taking back returns; with no notes it does nothing.
        assertTrue(f.note(a, 7)); assertTrue(f.note(a, 9)); val before = f.count
        assertTrue(f.write(a, 0)); assertEquals(before + 1, f.count); assertTrue(f.log.endsWith(",$a=0")); assertTrue((1..board.side).none { f.noted(a, it) }); assertTrue(f.noted(far, 5))
        assertFalse(f.write(a, 0)); assertEquals(before + 1, f.count)
        assertTrue(f.undo()); assertEquals(listOf(2, 7, 9), (1..board.side).filter { f.noted(a, it) }); assertEquals(before, f.count)
        assertEquals(f.log, Filling(board, f.log).log)
    }

    @Test fun `a board is done when every cell holds its number, and not before`() {
        for (board in listOf(boards[0], boards[7], boards[25])) {
            val f = Filling(board); val open = (0 until board.cells).filter { !board.given[it] }
            assertFalse(f.done); assertEquals(open.size, f.empty)
            // All but the last cell right, the last one wrong: full, and not done. Its clash says where to look.
            for (c in open.dropLast(1)) assertTrue(f.write(c, board.solution[c]))
            val last = open.last(); val wrong = board.solution[last] % board.side + 1
            assertTrue(f.write(last, wrong)); assertEquals(0, f.empty); assertFalse(f.done); assertTrue(f.clash(last))
            assertTrue(f.write(last, board.solution[last])); assertTrue(f.done); assertTrue((0 until board.cells).none { f.clash(it) })
            // Nothing more is written on a board that is done.
            assertFalse(f.write(last, 0)); assertFalse(f.note(last, 1)); assertFalse(f.undo()); assertNull(f.hint()); assertEquals(open.size + 1, f.count)
        }
    }

    @Test fun `help fills every board, and first puts right what is wrong`() {
        for (board in boards) {
            val f = Filling(board); val open = (0 until board.cells).filter { !board.given[it] }
            // Two wrong numbers first: help puts them right before it fills anything else.
            val wrong = open.take(2); for (c in wrong) assertTrue(f.write(c, board.solution[c] % board.side + 1))
            for (c in wrong) { val (cell, n) = f.hint()!!; assertEquals(c, cell); assertEquals(board.solution[c], n); assertTrue(f.write(cell, n)) }
            var presses = 0
            while (!f.done && presses < 100) { val (cell, n) = f.hint()!!; assertEquals(0, f.at(cell)); assertEquals(board.solution[cell], n); assertTrue(f.write(cell, n)); presses++ }
            assertTrue(f.done); assertEquals(open.size - 2, presses)
        }
    }

    @Test fun `taking back returns the board move by move`() {
        val board = boards[9]; val f = Filling(board); val open = (0 until board.cells).filter { !board.given[it] }; val seen = ArrayList<Triple<List<Int>, List<Boolean>, String>>()
        fun state() = Triple(f.held().toList(), (0 until board.cells).flatMap { c -> (1..board.side).map { f.noted(c, it) } }, f.log)
        assertFalse(f.undo())
        for ((k, c) in open.take(12).withIndex()) { seen += state(); if (k % 3 == 0) f.note(open[(k + 5) % open.size], 1 + k % board.side) else f.write(c, 1 + (k * 5) % board.side) }
        seen += state(); assertTrue(f.write(open[1], 0))
        for (was in seen.reversed()) { assertTrue(f.undo()); assertEquals(was, state()) }
        assertFalse(f.undo()); assertEquals(0, f.count)
    }

    @Test fun `a board comes back from its log, and a log that could not have been written is not used`() {
        val board = boards[16]; val f = Filling(board); val open = (0 until board.cells).filter { !board.given[it] }; val given = (0 until board.cells).first { board.given[it] }
        for ((k, c) in open.take(10).withIndex()) if (k % 4 == 3) f.note(c, 2) else f.write(c, board.solution[c])
        val back = Filling(board, f.log)
        assertEquals(f.log, back.log); assertArrayEquals(f.held(), back.held()); assertEquals((0 until board.cells).map { f.noted(it, 2) }, (0 until board.cells).map { back.noted(it, 2) }); assertEquals(10, back.count)
        val fresh = Filling(board)
        for (bad in listOf("x", "=3", "5", "${open[0]}=10", "${open[0]}~0", "$given=1", "${board.cells}=1", "${open[0]}=${board.solution[open[0]]},${open[0]}=${board.solution[open[0]]}", "${open[0]}-3", "${f.log},q")) {
            val made = Filling(board, bad); assertEquals("log $bad", "", made.log); assertArrayEquals(fresh.held(), made.held())
        }
        val whole = Filling(board); while (!whole.done) whole.hint()!!.let { (c, n) -> whole.write(c, n) }
        assertTrue(Filling(board, whole.log).done); assertEquals("", Filling(board, whole.log + ",${open[0]}=0").log)
    }
}
