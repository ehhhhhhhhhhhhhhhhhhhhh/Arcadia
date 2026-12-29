package com.bibliotecayt.data

import kotlin.math.log10
import kotlin.math.roundToInt

/*
 * Recorte inteligente del FINAL de una canción (puro: se prueba en la JVM).
 *
 * Idea: cerca del final, lo que suena muy bajo se retiene en vez de darlo por perdido.
 *  - Si después vuelve a sonar algo, se entrega todo tal cual: no se pierde ni se corta nada a mitad de canción.
 *  - Si la canción termina, se decide qué parte de lo retenido vale la pena: la cola del último sonido hasta que se apaga sola
 *    (no se corta por la mitad) y, si es una nota que queda colgada sin fin, unos segundos y un desvanecido suave. El silencio se va.
 */
class TailTrimmer(private var sampleRate: Int = 44_100, private var channels: Int = 2) {
    private class Win(val data: ShortArray, val db: Double)

    private val held = ArrayList<Win>()
    private var heldSamples = 0
    private var frames = 0L
    private var peakDb = -90.0

    // los bloques que llegan no miden siempre lo mismo: se juntan en tramos parejos de 20 ms para medir bien
    private var carry = ShortArray(0)
    private var carried = 0
    private var tailNow = false

    fun configure(rate: Int, ch: Int) { sampleRate = rate.coerceAtLeast(8_000); channels = ch.coerceAtLeast(1); reset() }

    /** Canción nueva o salto: se vuelve a empezar. */
    fun reset() { held.clear(); heldSamples = 0; frames = 0L; peakDb = -90.0; carried = 0; tailNow = false }

    fun heldMs(): Long = (heldSamples / channels) * 1000L / sampleRate

    private val seconds get() = frames.toDouble() / sampleRate
    private val windowSamples get() = (sampleRate / 50) * channels      // 20 ms

    // con poco escuchado (recién saltaste) no se sabe qué tan fuerte es la canción: umbrales fijos y prudentes
    private fun quietDb() = if (seconds < 10.0) -50.0 else maxOf(peakDb - 34.0, -52.0)
    private fun silentDb() = if (seconds < 10.0) -62.0 else maxOf(peakDb - 50.0, -62.0)

    /** Procesa [n] muestras intercaladas; lo que haya que hacer sonar ahora sale por [emit]. [inTail] = falta poco para el final. */
    fun push(buf: ShortArray, n: Int, inTail: Boolean, emit: (ShortArray, Int) -> Unit) {
        tailNow = inTail
        val step = windowSamples
        if (carry.size != step) { carry = ShortArray(step); carried = 0 }
        var off = 0
        while (off < n) {
            val len = minOf(step - carried, n - off)
            System.arraycopy(buf, off, carry, carried, len)
            off += len; carried += len
            if (carried == step) window(emit)
        }
    }

    private fun window(emit: (ShortArray, Int) -> Unit) {
        val w = carry.copyOf(carried)
        carried = 0
        var acc = 0.0
        for (v in w) { val x = v / 32768.0; acc += x * x }
        val db = 10.0 * log10(acc / w.size + 1e-12)
        frames += w.size / channels
        if (db > peakDb) peakDb = db
        if (tailNow && seconds > 5.0 && db < quietDb()) {
            held.add(Win(w, db)); heldSamples += w.size
            if (heldMs() > MAX_HELD_MS) flush(emit)          // medio minuto en voz baja no es una cola: se entrega
        } else {
            flush(emit)
            emit(w, w.size)
        }
    }

    /** Devuelve lo retenido sin tocarlo (volvió a sonar algo). */
    private fun flush(emit: (ShortArray, Int) -> Unit) {
        if (held.isEmpty()) return
        for (w in held) emit(w.data, w.data.size)
        held.clear(); heldSamples = 0
    }

    /** La canción terminó: entrega solo lo que vale la pena de la cola retenida. */
    fun finish(emit: (ShortArray, Int) -> Unit) {
        if (carried > 0) window(emit)
        if (held.isEmpty()) return
        val silent = silentDb()
        var lastAudible = -1
        var lastEvent = 0                                     // último sonido NUEVO (una nota que entra), no el apagarse del anterior
        for (i in held.indices) {
            val db = held[i].db
            if (db < silent) continue
            lastAudible = i
            if (i > 0) {
                var floor = db
                for (j in maxOf(0, i - 25) until i) floor = minOf(floor, held[j].db)
                if (db - floor >= NEW_SOUND_DB) lastEvent = i
            }
        }
        val natural = if (lastAudible < 0) 0 else lastAudible + 1
        val limit = lastEvent + LINGER_WINDOWS
        val cut = natural > limit                             // quedó una nota colgada: se desvanece en vez de esperarla entera
        val keep = minOf(if (cut) limit else natural + MARGIN_WINDOWS, held.size)
        val fadeWindows = minOf(if (cut) FADE_WINDOWS else 2, keep)
        var total = 0
        for (i in 0 until keep) total += held[i].data.size
        var fadeFrom = total
        for (i in keep - fadeWindows until keep) fadeFrom -= held[i].data.size
        val fadeLen = (total - fadeFrom).coerceAtLeast(1)
        var pos = 0
        for (i in 0 until keep) {
            val d = held[i].data
            if (pos + d.size > fadeFrom) for (k in d.indices) {
                val p = pos + k
                if (p >= fadeFrom) {
                    val g = 1.0 - (p - fadeFrom + 1).toDouble() / fadeLen
                    d[k] = (d[k] * g * g).roundToInt().toShort()
                }
            }
            pos += d.size
            emit(d, d.size)
        }
        held.clear(); heldSamples = 0
    }

    companion object {
        const val MAX_HELD_MS = 30_000L
        const val NEW_SOUND_DB = 8.0
        const val LINGER_WINDOWS = 250       // 5 s de nota colgada como máximo
        const val FADE_WINDOWS = 100         // desvanecido de 2 s
        const val MARGIN_WINDOWS = 6         // 120 ms de aire después del último sonido
    }
}

/** ¿Estamos en el tramo donde puede recortarse el final? Los últimos 45 s (o la mitad si la canción es corta). */
fun inTailZone(posMs: Long, durMs: Long): Boolean = durMs >= 30_000L && durMs - posMs <= minOf(45_000L, durMs / 2)
