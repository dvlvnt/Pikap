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

    val notes = remember(scale) { noteMidis(scale) }
    val view = LocalView.current
    val tm = rememberTextMeasurer()

    fun pad(row: Int, col: Int): Pad {
        val s = padIndexToSound(row, col)
        val color = ROW_COLORS[row]
        return when {
            s < NOTE_PADS -> { val (n, o) = midiName(notes[s] + oct * 12); Pad(n, o, color) }
            s < NOTE_PADS + 4 -> FX[s - NOTE_PADS].let { Pad(it.first, it.second, color) }
            else -> DRUMS[s - NOTE_PADS - 4].let { Pad(it.first, it.second, color) }
        }
    }

    fun press(i: Int) {
        val row = i / COLS; val col = i % COLS
        engine.play(padIndexToSound(row, col), oct)
        held[i] = (held[i] ?: 0) + 1
        ripples += Ripple(row, col, System.nanoTime(), ROW_COLORS[row])
        if (ripples.size > 40) ripples.removeAt(0)
        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
    }
    fun release(i: Int) { val n = (held[i] ?: 1) - 1; if (n <= 0) held.remove(i) else held[i] = n }

    Column(Modifier.fillMaxSize().background(BG).padding(horizontal = 10.dp, vertical = 12.dp)) {
        // üst çubuk
        Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = 2.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("PIKAP", style = TextStyle(fontFamily = Plex, fontWeight = FontWeight.Bold, fontSize = 20.sp, letterSpacing = 4.sp), color = Color.White, modifier = Modifier.weight(1f))
            if (!ready) Text("sesler hazırlanıyor", style = TextStyle(fontFamily = Plex, fontSize = 12.sp), color = Color(0xFF8A8AA0), modifier = Modifier.padding(end = 10.dp))
            TopBtn(scale.name) {
                scale = SCALES[(SCALES.indexOf(scale) + 1) % SCALES.size]; engine.setScale(scale); save(scale.id, oct)
            }
            Spacer(Modifier.width(8.dp))
            TopBtn("−") { if (oct > -1) { oct--; save(scale.id, oct) } }
            Text(if (oct > 0) "+$oct" else "$oct", style = TextStyle(fontFamily = Plex, fontWeight = FontWeight.Bold, fontSize = 16.sp), color = Color.White, modifier = Modifier.width(34.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            TopBtn("+") { if (oct < 1) { oct++; save(scale.id, oct) } }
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
                                    if (i >= 0) { press(i); active[ch.id] = i } else active.remove(ch.id)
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
