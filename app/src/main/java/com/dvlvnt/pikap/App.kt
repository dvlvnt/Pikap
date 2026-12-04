package com.dvlvnt.pikap

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.exp
import kotlinx.coroutines.launch
import kotlin.math.hypot

val Plex = FontFamily(Font(R.font.plex_semibold, FontWeight.SemiBold), Font(R.font.plex_bold, FontWeight.Bold))
private val BG = Color(0xFF08080C)

/** Işık dalgası: basılan tuştan dışarı yayılır */
private class Ripple(val r: Int, val c: Int, val t0: Long, val color: Color)

@Composable
fun PikapApp(engine: Engine, scale0: Scale, oct0: Int, save: (String, Int) -> Unit) {
    var scale by remember { mutableStateOf(scale0) }
    var oct by remember { mutableIntStateOf(oct0) }
    var ready by remember { mutableStateOf(engine.loaded >= 24) }
    DisposableEffect(Unit) { engine.onReady = { ready = true }; onDispose { engine.onReady = null } }

    val held = remember { mutableStateMapOf<Int, Int>() }  // tuş → basan parmak sayısı
    val ripples = remember { mutableStateListOf<Ripple>() }
    var now by remember { mutableLongStateOf(System.nanoTime()) }
    LaunchedEffect(Unit) { while (true) withFrameNanos { t -> now = System.nanoTime(); ripples.removeAll { (now - it.t0) > 1_600_000_000L } } }

    var mode by remember { mutableStateOf("play") } // play | song
    var songIdx by remember { mutableIntStateOf(0) }
    var pos by remember { mutableIntStateOf(0) }
    var mistakes by remember { mutableIntStateOf(0) }
    var t0 by remember { mutableLongStateOf(0L) }
    var done by remember { mutableStateOf<String?>(null) }
    var demo by remember { mutableStateOf(false) }
    var wrong by remember { mutableStateOf<Pair<Int, Long>?>(null) }
    val major = SCALES.first { it.id == "major" }
    val useScale = if (mode == "song") major else scale
    val notes = remember(useScale) { noteMidis(useScale) }
    val useOct = if (mode == "song") 0 else oct
    val song = SONGS[songIdx]
    // şarkıdaki notanın tuşu
    fun padOf(midi: Int): Int { val i = notes.indexOf(midi + 12 * 0); if (i < 0) return -1; return (3 - i / COLS) * COLS + i % COLS }
    val target = if (mode == "song" && done == null && !demo) padOf(song.notes.getOrNull(pos)?.first ?: -1) else -1
    val nextHint = if (mode == "song" && done == null && !demo) padOf(song.notes.getOrNull(pos + 1)?.first ?: -1) else -1
    val scope = rememberCoroutineScope()
    var demoJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    val view = LocalView.current
    val tm = rememberTextMeasurer()

    fun pad(row: Int, col: Int): Pad {
        val s = padIndexToSound(row, col)
        val color = ROW_COLORS[row]
        return when {
            s < NOTE_PADS -> { val (n, o) = midiName(notes[s] + useOct * 12); Pad(n, o, color) }
            s < NOTE_PADS + 4 -> FX[s - NOTE_PADS].let { Pad(it.first, it.second, color) }
            else -> DRUMS[s - NOTE_PADS - 4].let { Pad(it.first, it.second, color) }
        }
    }

    fun press(i: Int) {
        val row = i / COLS; val col = i % COLS
        if (mode == "song" && demo) { demoJob?.cancel(); demo = false }
        if (mode == "song" && done == null && row < 4) {
            if (i == target) {
                if (pos == 0) t0 = System.nanoTime()
                pos++
                if (pos >= song.notes.size) {
                    val sec = (System.nanoTime() - t0) / 1_000_000_000L
                    done = if (mistakes == 0) "Kusursuz! $sec saniye" else "$mistakes hata · $sec saniye"
                    for (rr in 0 until 4) for (cc in 0 until COLS) ripples += Ripple(rr, cc, System.nanoTime() + (rr + cc) * 60_000_000L, ROW_COLORS[rr])
                }
            } else { mistakes++; wrong = i to System.nanoTime() }
        }
        engine.play(padIndexToSound(row, col), useOct)
        held[i] = (held[i] ?: 0) + 1
        ripples += Ripple(row, col, System.nanoTime(), ROW_COLORS[row])
        if (ripples.size > 40) ripples.removeAt(0)
        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
    }
    val pressRef = rememberUpdatedState<(Int) -> Unit> { i -> press(i) }
    fun restart() { pos = 0; mistakes = 0; done = null; demoJob?.cancel(); demo = false }
    fun playDemo() {
        restart(); demo = true
        demoJob = scope.launch {
            val beat = 60_000L / song.tempo
            for ((m, b) in song.notes) {
                val p = padOf(m)
                if (p >= 0) { engine.play(padIndexToSound(p / COLS, p % COLS), 0); ripples += Ripple(p / COLS, p % COLS, System.nanoTime(), ROW_COLORS[p / COLS]) }
                kotlinx.coroutines.delay((b * beat).toLong())
            }
            demo = false
        }
    }
    fun release(i: Int) { val n = (held[i] ?: 1) - 1; if (n <= 0) held.remove(i) else held[i] = n }

    Column(Modifier.fillMaxSize().background(BG).padding(horizontal = 10.dp, vertical = 12.dp)) {
        // üst çubuk
        Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = 2.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("PIKAP", style = TextStyle(fontFamily = Plex, fontWeight = FontWeight.Bold, fontSize = 20.sp, letterSpacing = 4.sp), color = Color.White, modifier = Modifier.weight(1f))
            Seg(mode == "play", "Çal") { if (mode != "play") { mode = "play"; restart(); engine.setScale(scale) } }
            Spacer(Modifier.width(6.dp))
            Seg(mode == "song", "Şarkı") { if (mode != "song") { mode = "song"; restart(); engine.setScale(major) } }
        }
        if (mode == "play") Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = 2.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (!ready) Text("sesler hazırlanıyor", style = TextStyle(fontFamily = Plex, fontSize = 12.sp), color = Color(0xFF8A8AA0))
            Spacer(Modifier.weight(1f))
            TopBtn(scale.name) {
                scale = SCALES[(SCALES.indexOf(scale) + 1) % SCALES.size]; engine.setScale(scale); save(scale.id, oct)
            }
            Spacer(Modifier.width(8.dp))
            TopBtn("−") { if (oct > -1) { oct--; save(scale.id, oct) } }
            Text(if (oct > 0) "+$oct" else "$oct", style = TextStyle(fontFamily = Plex, fontWeight = FontWeight.Bold, fontSize = 16.sp), color = Color.White, modifier = Modifier.width(34.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            TopBtn("+") { if (oct < 1) { oct++; save(scale.id, oct) } }
        } else Column(Modifier.fillMaxWidth().padding(horizontal = 6.dp).padding(bottom = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TopBtn("‹") { songIdx = (songIdx + SONGS.size - 1) % SONGS.size; restart() }
                Text(song.name, style = TextStyle(fontFamily = Plex, fontWeight = FontWeight.Bold, fontSize = 16.sp), color = Color.White, maxLines = 1,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.weight(1f))
                TopBtn("›") { songIdx = (songIdx + 1) % SONGS.size; restart() }
                Spacer(Modifier.width(8.dp))
                TopBtn(if (demo) "Durdur" else "Dinle") { if (demo) { demoJob?.cancel(); demo = false } else playDemo() }
            }
            Spacer(Modifier.height(8.dp))
            Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(Color(0xFF1C1C26))) {
                Box(Modifier.fillMaxWidth((pos.toFloat() / song.notes.size).coerceIn(0f, 1f)).height(6.dp).background(Brush.horizontalGradient(ROW_COLORS.take(4))))
            }
            Text(
                done?.let { "Bitti! $it" } ?: if (demo) "Dinle, sonra sen çal" else if (pos == 0) "Parlayan tuşa bas" else "${pos} / ${song.notes.size}" + (if (mistakes > 0) " · $mistakes hata" else ""),
                style = TextStyle(fontFamily = Plex, fontWeight = FontWeight.SemiBold, fontSize = 13.sp), color = if (done != null) Color(0xFF2EF29A) else Color(0xFF9A9AB0),
                modifier = Modifier.padding(top = 6.dp),
            )
            if (done != null) Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TopBtn("Tekrar") { restart() }
                TopBtn("Sonraki şarkı") { songIdx = (songIdx + 1) % SONGS.size; restart() }
            }
        }
        // tuşlar
        Canvas(
            Modifier.fillMaxWidth().weight(1f).pointerInput(Unit) {
                val active = HashMap<PointerId, Int>()
                val gap = 8.dp.toPx()
                fun at(o: Offset): Int {
                    val cw = (size.width + gap) / COLS; val ch = (size.height + gap) / ROWS
                    val c = (o.x / cw).toInt(); val r = (o.y / ch).toInt()
                    if (c !in 0 until COLS || r !in 0 until ROWS) return -1
                    if (o.x - c * cw > cw - gap || o.y - r * ch > ch - gap) return -2 // boşluk
                    return r * COLS + c
                }
                awaitPointerEventScope {
                    while (true) {
                        val ev = awaitPointerEvent()
                        ev.changes.forEach { ch ->
                            val prev = active[ch.id]
                            if (ch.pressed) {
                                val i = at(ch.position)
                                if (i == -2) { ch.consume(); return@forEach } // tuşlar arası boşlukta: değişiklik yok
                                if (i != prev) {
                                    if (prev != null && prev >= 0) release(prev)
                                    if (i >= 0) { pressRef.value(i); active[ch.id] = i } else active.remove(ch.id)
                                }
                            } else if (prev != null) { if (prev >= 0) release(prev); active.remove(ch.id) }
                            ch.consume()
                        }
                    }
                }
            },
        ) {
            val gap = 8.dp.toPx()
            val cw = (size.width - gap * (COLS - 1)) / COLS
            val ch = (size.height - gap * (ROWS - 1)) / ROWS
            val rad = CornerRadius(14.dp.toPx())
            for (r in 0 until ROWS) for (c in 0 until COLS) {
                val i = r * COLS + c
                val col = ROW_COLORS[r]
                var lit = if (held.containsKey(i)) 1f else 0f
                ripples.forEach { rp ->
                    val age = (now - rp.t0) / 1e9f
                    if (age < 0f) return@forEach
                    val d = hypot((r - rp.r).toFloat(), (c - rp.c).toFloat())
                    if (d == 0f) lit = maxOf(lit, exp(-age * 5f))
                    else { val front = age * 7f; lit = maxOf(lit, exp(-(d - front) * (d - front) / 0.35f) * exp(-age * 2.6f) * 0.75f) }
                }
                val x = c * (cw + gap); val y = r * (ch + gap)
                // ışık halesi
                if (lit > 0.05f) {
                    val g = 10.dp.toPx() * lit
                    drawRoundRect(col.copy(alpha = 0.25f * lit), Offset(x - g, y - g), Size(cw + 2 * g, ch + 2 * g), CornerRadius(rad.x + g))
                }
                val base = lerp(col.copy(alpha = 0.16f).compositeOver(BG), col, lit)
                drawRoundRect(Brush.verticalGradient(listOf(lerp(base, Color.White, 0.18f * lit), base), startY = y, endY = y + ch), Offset(x, y), Size(cw, ch), rad)
                drawRoundRect(col.copy(alpha = 0.55f + 0.45f * lit), Offset(x, y), Size(cw, ch), rad, style = Stroke(1.5.dp.toPx()))
                // şarkı modu: sıradaki tuş nabız gibi atar
                if (i == target) {
                    val pulse = 0.5f + 0.5f * kotlin.math.sin(now / 1e9f * 7f)
                    drawRoundRect(Color.White.copy(alpha = 0.55f + 0.45f * pulse), Offset(x, y), Size(cw, ch), rad, style = Stroke((3 + 3 * pulse).dp.toPx()))
                    drawRoundRect(col.copy(alpha = 0.35f * pulse), Offset(x, y), Size(cw, ch), rad)
                } else if (i == nextHint) {
                    drawRoundRect(Color.White.copy(alpha = 0.25f), Offset(x, y), Size(cw, ch), rad, style = Stroke(2.dp.toPx()))
                }
                wrong?.let { (wi, wt) ->
                    val a = (now - wt) / 1e9f
                    if (wi == i && a < 0.4f) drawRoundRect(Color(0xFFFF2D3D).copy(alpha = 0.6f * (1 - a / 0.4f)), Offset(x, y), Size(cw, ch), rad)
                }
                // yazı
                val p = pad(r, c)
                val tc = if (lit > 0.5f) Color(0xFF0B0B12) else col.copy(alpha = 0.95f)
                val t1 = tm.measure(p.label, TextStyle(fontFamily = Plex, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = tc))
                val t2 = tm.measure(p.sub, TextStyle(fontFamily = Plex, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, color = tc.copy(alpha = 0.7f)))
                drawText(t1, topLeft = Offset(x + 12.dp.toPx(), y + ch - t1.size.height - t2.size.height - 8.dp.toPx()))
                drawText(t2, topLeft = Offset(x + 12.dp.toPx(), y + ch - t2.size.height - 8.dp.toPx()))
            }
        }
    }
}

private fun Color.compositeOver(bg: Color): Color = Color(
    red = red * alpha + bg.red * (1 - alpha), green = green * alpha + bg.green * (1 - alpha), blue = blue * alpha + bg.blue * (1 - alpha), alpha = 1f,
)

@Composable
private fun TopBtn(text: String, onClick: () -> Unit) {
    Box(
        Modifier.heightIn(min = 44.dp).widthIn(min = 44.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFF17171F)).border(1.dp, Color(0xFF2A2A38), RoundedCornerShape(12.dp))
            .clickable(onClick = onClick).padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = TextStyle(fontFamily = Plex, fontWeight = FontWeight.Bold, fontSize = 14.sp), color = Color.White) }
}

@Composable
private fun Seg(sel: Boolean, text: String, onClick: () -> Unit) {
    Box(
        Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(12.dp)).background(if (sel) Color.White else Color(0xFF17171F))
            .clickable(onClick = onClick).padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = TextStyle(fontFamily = Plex, fontWeight = FontWeight.Bold, fontSize = 14.sp), color = if (sel) Color(0xFF08080C) else Color.White) }
}
