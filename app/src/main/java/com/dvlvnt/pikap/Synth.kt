package com.dvlvnt.pikap

import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/** Bütün sesler uygulamanın içinde üretilir: lisanslı örnek dosya yok */
object Synth {
    const val SR = 44100
    private const val TAU = 2 * PI

    private fun buf(sec: Double) = DoubleArray((sec * SR).toInt())

    /** Synth / elektrik piyano tınısı */
    fun note(freq: Double): DoubleArray {
        val o = buf(1.8)
        val amps = doubleArrayOf(1.0, 0.45, 0.22, 0.12, 0.05)
        for (i in o.indices) {
            val t = i.toDouble() / SR
            var v = 0.0
            for (h in amps.indices) v += amps[h] * sin(TAU * freq * (h + 1) * t) * exp(-t * (1.6 + h * 1.4))
            v += 0.25 * sin(TAU * freq * 1.004 * t) * exp(-t * 1.8) // hafif koro
            val atk = minOf(1.0, t / 0.004)
            o[i] = v * atk
        }
        return o
    }

    fun kick(): DoubleArray {
        val o = buf(0.55); var ph = 0.0
        for (i in o.indices) {
            val t = i.toDouble() / SR
            val f = 48 + 130 * exp(-t * 32)
            ph += TAU * f / SR
            o[i] = sin(ph) * exp(-t * 5.5) + (if (t < 0.003) 0.6 * (1 - t / 0.003) else 0.0)
        }
        return o
    }

    fun snare(): DoubleArray {
        val o = buf(0.35); val r = Random(7); var lp = 0.0
        for (i in o.indices) {
            val t = i.toDouble() / SR
            val n = r.nextDouble(-1.0, 1.0); val hp = n - lp; lp = lp * 0.6 + n * 0.4
            o[i] = hp * exp(-t * 16) * 0.9 + sin(TAU * 185 * t) * exp(-t * 26) * 0.6
        }
        return o
    }

    fun hat(): DoubleArray {
        val o = buf(0.14); val r = Random(3); var p = 0.0
        for (i in o.indices) {
            val t = i.toDouble() / SR
            val n = r.nextDouble(-1.0, 1.0); val hp = n - p; p = n
            o[i] = hp * exp(-t * 40) * 0.7
        }
        return o
    }

    fun clap(): DoubleArray {
        val o = buf(0.45); val r = Random(11); var p = 0.0
        for (i in o.indices) {
            val t = i.toDouble() / SR
            val n = r.nextDouble(-1.0, 1.0); val bp = n - p; p = n * 0.7
            var env = 0.0
            for (k in 0..2) { val d = t - k * 0.011; if (d >= 0) env = max(env, exp(-d * 180)) }
            env = max(env, if (t > 0.025) exp(-(t - 0.025) * 13) * 0.75 else 0.0)
            o[i] = bp * env
        }
        return o
    }

    /** Korna: üç kısa, bir uzun */
    fun horn(): DoubleArray {
        val o = buf(1.4)
        val parts = listOf(0.0 to 0.13, 0.18 to 0.31, 0.36 to 0.49, 0.56 to 1.35)
        val fr = doubleArrayOf(440.0, 554.4, 659.3)
        for (i in o.indices) {
            val t = i.toDouble() / SR
            val on = parts.any { t in it.first..it.second }
            if (!on) continue
            val seg = parts.first { t in it.first..it.second }
            val e = minOf(1.0, (t - seg.first) / 0.01) * minOf(1.0, (seg.second - t) / 0.03)
            var v = 0.0
            for (f in fr) { val ph = (f * (1 + 0.004 * sin(TAU * 6 * t)) * t) % 1.0; v += 2 * ph - 1 }
            o[i] = v / 3 * e
        }
        return o
    }

    /** Yükselen ses: gerilim efekti */
    fun riser(): DoubleArray {
        val o = buf(1.6); val r = Random(5); var ph = 0.0; var lp = 0.0
        for (i in o.indices) {
            val t = i.toDouble() / SR; val k = t / 1.6
            val f = 180 * 12.0.pow(k)
            ph += TAU * f / SR
            val n = r.nextDouble(-1.0, 1.0); lp += (n - lp) * (0.05 + 0.6 * k)
            o[i] = (sin(ph) * 0.55 + lp * 0.6) * k.pow(1.6) * minOf(1.0, (1.6 - t) / 0.02)
        }
        return o
    }

    /** Lazer: inen ses */
    fun zap(): DoubleArray {
        val o = buf(0.4); var ph = 0.0
        for (i in o.indices) {
            val t = i.toDouble() / SR
            val f = 2400 * exp(-t * 9) + 90
            ph += TAU * f / SR
            o[i] = (if (sin(ph) > 0) 0.6 else -0.6) * exp(-t * 7) * 0.8
        }
        return o
    }

    /** Plak sürtme sesi */
    fun scratch(): DoubleArray {
        val o = buf(0.55); val r = Random(9); var ph = 0.0; var lp = 0.0
        for (i in o.indices) {
            val t = i.toDouble() / SR
            val m = abs(sin(TAU * 4.5 * t))
            val f = 120 + 900 * m
            ph += TAU * f / SR
            val n = r.nextDouble(-1.0, 1.0); lp += (n - lp) * 0.3
            val saw = (ph / TAU % 1.0) * 2 - 1
            o[i] = (saw * 0.55 + lp * 0.5) * m * minOf(1.0, (0.55 - t) / 0.03)
        }
        return o
    }

    fun writeWav(f: File, d: DoubleArray, gain: Double = 0.85) {
        val peak = d.maxOf { abs(it) }.takeIf { it > 0 } ?: 1.0
        val n = d.size
        val bb = ByteBuffer.allocate(44 + n * 2).order(ByteOrder.LITTLE_ENDIAN)
        bb.put("RIFF".toByteArray()); bb.putInt(36 + n * 2); bb.put("WAVE".toByteArray())
        bb.put("fmt ".toByteArray()); bb.putInt(16); bb.putShort(1); bb.putShort(1); bb.putInt(SR); bb.putInt(SR * 2); bb.putShort(2); bb.putShort(16)
        bb.put("data".toByteArray()); bb.putInt(n * 2)
        for (v in d) bb.putShort((v / peak * gain * 32767).toInt().coerceIn(-32768, 32767).toShort())
        FileOutputStream(f).use { it.write(bb.array()) }
    }
}
