package com.dvlvnt.pikap

import androidx.compose.ui.graphics.Color
import kotlin.math.pow

/** Gamlar: hangi tuşlara basılırsa basılsın kulağa uyumlu gelsin */
data class Scale(val id: String, val name: String, val steps: List<Int>)

val SCALES = listOf(
    Scale("penta", "Pentatonik", listOf(0, 2, 4, 7, 9)),
    Scale("major", "Majör", listOf(0, 2, 4, 5, 7, 9, 11)),
    Scale("minor", "Minör", listOf(0, 2, 3, 5, 7, 8, 10)),
    Scale("blues", "Blues", listOf(0, 3, 5, 6, 7, 10)),
)

private val NAMES = listOf("Do", "Do#", "Re", "Re#", "Mi", "Fa", "Fa#", "Sol", "Sol#", "La", "La#", "Si")

data class Pad(val label: String, val sub: String, val color: Color)

const val COLS = 4
const val ROWS = 6
const val NOTE_PADS = 16

/** 16 nota: en alttaki nota sırasından başlayıp yukarı doğru tizleşir */
fun noteMidis(scale: Scale, root: Int = 48): List<Int> {
    val out = mutableListOf<Int>(); var oct = 0; var i = 0
    while (out.size < NOTE_PADS) {
        out += root + oct * 12 + scale.steps[i]
        i++; if (i == scale.steps.size) { i = 0; oct++ }
    }
    return out
}

fun midiHz(m: Int) = 440.0 * 2.0.pow((m - 69) / 12.0)
fun midiName(m: Int) = NAMES[m % 12] to "${m / 12 - 1}"

// Satır renkleri: yukarıdan aşağıya neon
val ROW_COLORS = listOf(
    Color(0xFFFF3DCB), Color(0xFF9B5CFF), Color(0xFF27C8FF), Color(0xFF2EF29A), Color(0xFFFFB020), Color(0xFFFF4D5E),
)

val FX = listOf("Korna" to "efekt", "Yükselen" to "efekt", "Lazer" to "efekt", "Scratch" to "efekt")
val DRUMS = listOf("Kick" to "davul", "Snare" to "davul", "Hi-hat" to "davul", "Alkış" to "davul")

/** Ekrandaki tuş sırası (soldan sağa, yukarıdan aşağıya) → ses sırası */
fun padIndexToSound(row: Int, col: Int): Int = when {
    row < 4 -> (3 - row) * COLS + col      // nota 0..15 (alttaki nota satırı en pes)
    row == 4 -> NOTE_PADS + col            // efektler 16..19
    else -> NOTE_PADS + 4 + col            // davullar 20..23
}
