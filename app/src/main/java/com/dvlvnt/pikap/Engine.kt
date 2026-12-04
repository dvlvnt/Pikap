package com.dvlvnt.pikap

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import java.io.File
import java.util.concurrent.Executors
import kotlin.math.pow

/** Düşük gecikmeli çalma: sesler bir kez üretilip SoundPool'a yüklenir */
class Engine(private val ctx: Context) {
    private val pool = SoundPool.Builder().setMaxStreams(24).setAudioAttributes(
        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build(),
    ).build()
    private val ids = IntArray(24)
    private val io = Executors.newSingleThreadExecutor()
    private val dir = File(ctx.cacheDir, "pads").apply { mkdirs() }
    @Volatile var loaded = 0; private set
    var onReady: (() -> Unit)? = null

    init {
        pool.setOnLoadCompleteListener { _, _, _ -> loaded++; if (loaded >= 24) onReady?.invoke() }
    }

    fun build(scale: Scale) {
        io.execute {
            // efekt ve davullar bir kez
            val extra = listOf(Synth::horn, Synth::riser, Synth::zap, Synth::scratch, Synth::kick, Synth::snare, Synth::hat, Synth::clap)
            extra.forEachIndexed { i, g ->
                val idx = NOTE_PADS + i
                if (ids[idx] == 0) {
                    val f = File(dir, "x$i.wav"); if (!f.exists()) Synth.writeWav(f, g())
                    ids[idx] = pool.load(f.path, 1)
                }
            }
            setScale(scale)
        }
    }

    fun setScale(scale: Scale) {
        io.execute {
            noteMidis(scale).forEachIndexed { i, m ->
                val f = File(dir, "n$m.wav"); if (!f.exists()) Synth.writeWav(f, Synth.note(midiHz(m)), 0.8)
                val old = ids[i]
                ids[i] = pool.load(f.path, 1)
                if (old != 0) { pool.unload(old); loaded-- }
            }
        }
    }

    /** octave: −1, 0, +1 → hız 0.5, 1, 2 (perde değişir) */
    fun play(sound: Int, octave: Int) {
        val id = ids.getOrElse(sound) { 0 }
        if (id == 0) return
        val rate = if (sound < NOTE_PADS) 2.0.pow(octave).toFloat() else 1f
        pool.play(id, 1f, 1f, 1, 0, rate.coerceIn(0.5f, 2f))
    }

    fun release() { pool.release(); io.shutdown() }
}
