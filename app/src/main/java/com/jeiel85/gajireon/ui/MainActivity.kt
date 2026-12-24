package com.jeiel85.gajireon.ui

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import com.jeiel85.gajireon.core.Filling
import com.jeiel85.gajireon.core.Board
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sin
import kotlin.random.Random

class MainActivity : ComponentActivity() {
    private lateinit var sound: Sound
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sound = Sound(this)
        val sp = getSharedPreferences("play", Context.MODE_PRIVATE)
        setContent {
            var number by remember { mutableIntStateOf(sp.getInt("board", 1)) }
            var album by rememberSaveable { mutableStateOf(false) }
            var on by remember { mutableStateOf(sp.getBoolean("sound", true)) }
            val filling = remember(number) { Filling(Board(number), sp.getString("log", "").orEmpty()) }
            val hour = if (album) PAPERS[0] else filling.board.paper
            sound.on = on
            LaunchedEffect(hour) { (if (hour.ground.luminance() < .4f) SystemBarStyle.dark(0) else SystemBarStyle.light(0, 0)).let { enableEdgeToEdge(it, it) } }
            MaterialTheme(lightColorScheme(primary = hour.ink, surface = hour.ground, onSurface = hour.ink)) {
                Box(Modifier.fillMaxSize().background(hour.ground)) {
                    if (album) Album(if (filling.done) number else number - 1, hour) { album = false }
                    else key(number) {
                        Play(filling, sound, on, { on = !on; sp.edit { putBoolean("sound", on) } }, { sp.edit { putString("log", it) } }, { album = true }) {
                            sp.edit { putInt("board", number + 1); putString("log", "") }; number++
                        }
                    }
                }
            }
        }
    }
    override fun onDestroy() { sound.release(); super.onDestroy() }
}

private val WORDS = listOf("하나씩 제자리를 찾으면 돼요.", "틀려도 괜찮아요. 지우고 다시 적으면 돼요.", "막히면 작게 적어 두고 다른 칸을 봐요.", "가지런한 판은 보기만 해도 편안해요.", "천천히 채워도 끝은 같아요.")

/** A row, column or box that has just come to hold every number: it glows while [t] goes from 0 to 1. */
private class Glow(val cells: List<Int>) { var t = 0f }
private class Mote(var at: Offset, val speed: Offset, var life: Float, val size: Float, val beat: Float)

@Composable
private fun Play(filling: Filling, sound: Sound, soundOn: Boolean, setSound: () -> Unit, save: (String) -> Unit, album: () -> Unit, next: () -> Unit) {
    val board = filling.board; val paper = board.paper; val n = board.side
    val haptic = LocalHapticFeedback.current
    var version by remember { mutableIntStateOf(0) }
    var time by remember { mutableFloatStateOf(0f) }
    var finished by remember { mutableStateOf(filling.done) }
    // The cell that numbers go into, and whether they are written small, as notes.
    var chosen by remember { mutableIntStateOf(-1) }
    var small by remember { mutableStateOf(false) }
    // Numbers just written swell into place; rows, columns and boxes just completed glow.
    val pops = remember { HashMap<Int, Float>() }
    val glows = remember { ArrayList<Glow>() }
    val motes = remember { ArrayList<Mote>() }

    /** Writes [k] in [cell] (0 empties it), and lets what it completes glow. */
    fun write(cell: Int, k: Int): Boolean {
        if (!filling.write(cell, k)) return false
        version++; save(filling.log)
        if (k == 0) { sound.tok(.14f); return true }
        pops[cell] = 0f
        val whole = board.houses(cell).filter { house -> house.map { filling.at(it) }.sorted() == (1..n).toList() }
        for (house in whole) glows += Glow(house)
        if (filling.clash(cell)) sound.tok(.12f) else { sound.place(k - 1 + whole.size * 2); if (whole.isNotEmpty()) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
        return true
    }
    /** A press on the key [k]: into the chosen cell, small when notes are on. The number that stands there already is taken away by its own key. */
    fun key(k: Int) {
        val cell = chosen
        if (cell < 0 || finished || board.given[cell]) { sound.tok(.08f); return }
        if (small) { if (filling.note(cell, k)) { version++; save(filling.log); sound.tok(.12f) } else sound.tok(.08f) }
        else write(cell, if (filling.at(cell) == k) 0 else k)
    }
    /** Empties the chosen cell: its number, or else its notes. */
    fun rub() {
        val cell = chosen
        if (cell < 0 || finished || board.given[cell]) { sound.tok(.08f); return }
        if (filling.at(cell) != 0) { write(cell, 0); return }
        var any = false
        for (k in 1..n) if (filling.noted(cell, k) && filling.note(cell, k)) any = true
        if (any) { version++; save(filling.log); sound.tok(.14f) } else sound.tok(.08f)
    }

    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
        val px = LocalDensity.current.density
        val w = constraints.maxWidth.toFloat(); val h = constraints.maxHeight.toFloat()
        // The bars stand beside the board only where the window is wide enough for a column of them; a window a little wider than tall keeps them above and below.
        val wide = w > h && w >= 500 * px; val bar = 60 * px; val gap = 12 * px; val keys = 58 * px
        val column = if (wide) maxOf(.42f, 300 * px / w).coerceAtMost(.62f) else 1f
        val area = if (wide) Rect(gap, gap, w * (1f - column), h - gap) else Rect(gap, bar, w - gap, h - bar - keys - 4 * px)
        val grid = remember(w, h) { Grid(board, area, 64 * px) }
        val c = grid.cell

        LaunchedEffect(w, h) {
            var last = 0L
            while (true) withFrameNanos { t ->
                val dt = if (last == 0L) 0f else ((t - last) / 1e9f).coerceAtMost(.04f); last = t
                // The board is drawn anew only while something on it moves.
                if (pops.isNotEmpty() || glows.isNotEmpty() || finished || motes.isNotEmpty()) time += dt
                for (cell in pops.keys.toList()) { val v = pops.getValue(cell) + dt / .16f; if (v >= 1f) pops.remove(cell) else pops[cell] = v }
                glows.removeAll { g -> g.t += dt / .7f; g.t >= 1f }
                if (!finished && filling.done && glows.isEmpty()) { finished = true; chosen = -1; sound.bowl(); haptic.performHapticFeedback(HapticFeedbackType.LongPress) }
                motes.removeAll { f -> f.at += f.speed * dt; f.life -= dt * .14f; f.life <= 0 }
                if (finished && motes.size < 26 && Random.nextFloat() < dt * 5) motes += Mote(Offset(Random.nextFloat() * w, h * (.1f + Random.nextFloat() * .7f)), Offset((Random.nextFloat() - .5f) * 24 * px, -(10 + Random.nextFloat() * 22) * px), 1f, (1.8f + Random.nextFloat() * 2.2f) * px, Random.nextFloat() * 6f)
            }
        }

        val saying = if (version >= 0 && finished) "${board.number}번째 판을 가지런히 채웠어요" else "${board.number}번째 판, 가로세로 ${n}칸, 빈칸 ${filling.empty}개"
        Canvas(Modifier.fillMaxSize().semantics { contentDescription = saying }.pointerInput(w, h) {
            awaitEachGesture {
                val down = awaitFirstDown(); if (finished) return@awaitEachGesture
                down.consume(); var taken = false; var up = down.position
                while (true) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    // A touch that the system takes away comes as a lift already used up: nothing is chosen for that.
                    if (!change.pressed && change.isConsumed) taken = true
                    up = change.position; change.consume()
                    if (!change.pressed) break
                }
                // A tap chooses the cell the finger left from; a tap beside the board lets go of the choice.
                if (!taken) { chosen = grid.cellAt(up) ?: -1; version++ }
            }
        }) {
            time; version
            sheet(grid, paper)
            // The row, column and box of the chosen cell are washed lightly, the cells that hold its number more, and the cell itself most.
            if (chosen >= 0) {
                val same = filling.at(chosen)
                for (cell in 0 until board.cells) {
                    val near = cell / n == chosen / n || cell % n == chosen % n || board.box(cell) == board.box(chosen)
                    if (cell == chosen) wash(grid, cell, paper.pencil.copy(alpha = .3f)) else if (same != 0 && filling.at(cell) == same) wash(grid, cell, paper.pencil.copy(alpha = .2f)) else if (near) wash(grid, cell, paper.ink.copy(alpha = .07f))
                }
            }
            for (cell in 0 until board.cells) if (filling.clash(cell)) wash(grid, cell, Color(0xFFE2574C).copy(alpha = .16f))
            for (g in glows) for (cell in g.cells) wash(grid, cell, Color(0xFFFFD45E).copy(alpha = .5f * sin(g.t * 3.1416f)))
            lines(grid, paper)
            for (cell in 0 until board.cells) { val pop = pops[cell]; content(grid, paper, filling, cell, if (pop == null) 1f else .5f + .5f * pop + .25f * sin(pop * 3.1416f)) }
            for (f in motes) { val a = (f.life * 3).coerceAtMost(1f); drawCircle(Color(0xFFFFD45E).copy(alpha = .8f * a), f.size * (.8f + .2f * sin(time * 3f + f.beat)), f.at + Offset(sin(time * 1.3f + f.beat) * 6 * px, 0f)) }
        }
        // The board as a screen reader meets it, cell by cell.
        if (version >= 0 && !finished) for (cell in 0 until board.cells) {
            val k = filling.at(cell); val notes = (1..n).filter { filling.noted(cell, it) }
            val words = "${cell / n + 1}행 ${cell % n + 1}열 " + (if (k == 0) "빈 칸" + (if (notes.isEmpty()) "" else ", 작게 " + notes.joinToString(" ")) else (if (board.given[cell]) "주어진 " else "적은 ") + k + if (filling.clash(cell)) ", 겹침" else "") + if (cell == chosen) ", 고름" else ""
            Box(Modifier.align(androidx.compose.ui.AbsoluteAlignment.TopLeft).absoluteOffset { IntOffset(grid.at(cell).x.roundToInt(), grid.at(cell).y.roundToInt()) }.size((c / px).dp).semantics {
                contentDescription = words
                onClick("고르기") { chosen = cell; version++; true }
            })
        }
        Row(Modifier.align(Alignment.TopEnd).fillMaxWidth(column).height(60.dp).padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("${board.number}번째 판", fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold, color = paper.ink, maxLines = 1, softWrap = false)
                Text(if (version >= 0) "빈칸 ${filling.empty}개 · ${paper.name} ${n}칸 판" else "", color = paper.ink, fontSize = 14.sp, lineHeight = 19.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
            Tool(if (soundOn) Icons.AutoMirrored.Outlined.VolumeUp else Icons.AutoMirrored.Outlined.VolumeOff, if (soundOn) "소리 끄기" else "소리 켜기", paper.ink, setSound)
            Tool(Icons.Outlined.GridView, "다 채운 판 보기", paper.ink, album)
        }
        if (!finished) {
            // The keys: one for every number, with how many of it are still to be written. Beside the board they stand in rows of three.
            val per = if (!wide) n else if (n == 4) 4 else 3
            Column(Modifier.align(if (wide) Alignment.CenterEnd else Alignment.BottomCenter).padding(bottom = if (wide) 0.dp else 60.dp).fillMaxWidth(column).padding(horizontal = 10.dp)) {
                for (row in (1..n).chunked(per)) Row(Modifier.fillMaxWidth().height(58.dp)) {
                    for (k in row) {
                        val left = if (version >= 0) filling.left(k) else 0
                        val words = "숫자 $k, " + if (left > 0) "${left}개 남음" else if (left == 0) "다 적었어요" else "${-left}개 넘침"
                        Surface(onClick = { key(k) }, modifier = Modifier.weight(1f).fillMaxHeight().padding(3.dp).semantics(mergeDescendants = true) { contentDescription = words }, shape = RoundedCornerShape(12.dp), color = paper.sheet.copy(alpha = if (left > 0) 1f else .45f), shadowElevation = if (left > 0) 1.dp else 0.dp) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                                Text("$k", color = paper.pencil.copy(alpha = if (left > 0) 1f else .4f), fontSize = 22.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold)
                                Text(if (left > 0) "$left" else if (left == 0) "·" else "!", color = paper.ink.copy(alpha = .6f), fontSize = 11.sp, lineHeight = 12.sp)
                            }
                        }
                    }
                }
            }
            Row(Modifier.align(if (wide) Alignment.BottomEnd else Alignment.BottomCenter).fillMaxWidth(column).heightIn(min = 60.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.background(if (small) paper.pencil.copy(alpha = .22f) else Color.Transparent, RoundedCornerShape(50))) { Tool(Icons.Outlined.Edit, if (small) "작게 적기 끄기" else "작게 적기 켜기", if (small) paper.pencil else paper.ink) { small = !small; sound.tok(.1f) } }
                Tool(Icons.AutoMirrored.Outlined.Backspace, "고른 칸 지우기", paper.ink) { rub() }
                val clashing = version >= 0 && (0 until board.cells).any { filling.clash(it) }
                Text(if (clashing) "같은 숫자가 겹친 칸이 있어요" else if (small) "작게 적는 중이에요" else if (board.number == 1) "칸을 고르고 숫자를 눌러요. 줄과 굵은 네모마다 숫자는 한 번씩" else if (board.number == 2) "연필을 켜면 작게 적어 둘 수 있어요" else "",
                    Modifier.weight(1f).padding(horizontal = 2.dp), color = paper.ink, fontSize = 14.sp, lineHeight = 19.sp, maxLines = 4, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                Tool(Icons.AutoMirrored.Outlined.Undo, "하나 되돌리기", paper.ink) { if (filling.undo()) { pops.clear(); glows.clear(); version++; save(filling.log); sound.tok(.18f) } }
                Tool(Icons.Outlined.Lightbulb, "한 칸 채워 주기", paper.ink) { filling.hint()?.let { (cell, k) -> chosen = cell; write(cell, k) } }
            }
        }
        // On a wide screen the panel stays under the top bar, so the sound and album buttons can still be pressed; a window too low for both gives the panel all of its height.
        AnimatedVisibility(finished, Modifier.align(if (wide) Alignment.CenterEnd else Alignment.BottomCenter).padding(top = if (wide && h / px >= 360) 60.dp else 0.dp).fillMaxWidth(column), enter = slideInVertically { it / 2 } + fadeIn()) {
            Column(Modifier.verticalScroll(rememberScrollState()).background(paper.ground.copy(alpha = .92f)).padding(24.dp)) {
                Text("빈칸 ${board.given.count { !it }}개를\n가지런히 채웠어요", color = paper.ink, fontSize = 30.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold)
                Text(WORDS[board.number % WORDS.size], Modifier.padding(top = 8.dp, bottom = 20.dp), color = paper.ink, fontSize = 16.sp)
                Button(next, Modifier.widthIn(max = 360.dp).fillMaxWidth().height(56.dp), shape = RoundedCornerShape(28.dp), colors = ButtonDefaults.buttonColors(paper.ink, paper.ground)) { Text("다음 판으로", fontSize = 17.sp, fontWeight = FontWeight.Bold) }
            }
        }
    }
}

@Composable
private fun Tool(icon: ImageVector, name: String, ink: Color, onClick: () -> Unit) = IconButton(onClick) { Icon(icon, name, tint = ink) }

@Composable
private fun Album(done: Int, hour: Paper, back: () -> Unit) {
    BackHandler(onBack = back)
    LazyVerticalGrid(GridCells.Adaptive(150.dp), Modifier.fillMaxSize(), contentPadding = WindowInsets.safeDrawing.add(WindowInsets(16.dp, 0.dp, 16.dp, 24.dp)).asPaddingValues(), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(Modifier.padding(bottom = 8.dp)) {
                IconButton(back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "뒤로", tint = hour.ink) }
                Text(if (done == 0) "아직 다 채운 판이\n없어요" else "다 채운 판\n${done}개", fontSize = 28.sp, lineHeight = 37.sp, fontWeight = FontWeight.Bold, color = hour.ink)
            }
        }
        items(done) { k ->
            val i = done - k
            // Drawn once and off the main thread, so that scrolling only moves pictures.
            val card by produceState<Pair<Board, ImageBitmap>?>(null, i) { value = withContext(Dispatchers.Default) { Board(i).let { it to portrait(it) } } }
            val light = card?.first?.paper ?: hour
            Column(Modifier.clip(RoundedCornerShape(20.dp)).background(if (card == null) hour.ink.copy(alpha = .08f) else lerpGround(light))) {
                Canvas(Modifier.fillMaxWidth().aspectRatio(1f).semantics { contentDescription = "${i}번째 판" }) {
                    card?.let { drawImage(it.second, dstSize = IntSize(size.width.toInt(), size.height.toInt()), filterQuality = FilterQuality.Medium) }
                }
                Text("${i}번째 · ${light.name}", Modifier.padding(start = 14.dp, bottom = 12.dp), color = if (card == null) hour.ink else light.ink, fontSize = 14.sp)
            }
        }
    }
}

/** A card is a little apart from the page it lies on, also when both have the same light. */
private fun lerpGround(hour: Paper) = androidx.compose.ui.graphics.lerp(hour.ground, hour.ink, .07f)
