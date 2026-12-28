package com.bibliotecayt.data

import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt

// Lógica pura del volumen entre canciones y de la normalización (sin Android): se prueba en la JVM.

/** Cómo pasan las canciones una a otra. */
object TransitionMode {
    const val NORMAL = "normal"      // como siempre
    const val GAPLESS = "gapless"    // sin pausas: se recortan los silencios largos (sobre todo al final de una canción y al principio de la otra)
    const val FADE = "fade"          // fundido: baja el final de una y sube el comienzo de la siguiente (sin superponerlas)

    val all = listOf(NORMAL, GAPLESS, FADE)
    fun valid(s: String) = if (s in all) s else NORMAL

    /** Duración del fundido en ms (0 = no hay fundido). */
    fun fadeMs(mode: String, seconds: Int): Long = if (valid(mode) == FADE) seconds.coerceIn(1, 12) * 1000L else 0L
    /** ¿Hay que recortar silencios largos? (también con fundido: así no se suman silencios) */
    fun trimSilence(mode: String) = valid(mode) != NORMAL
}

/** Duración mínima (µs) de un silencio para recortarlo, y lo que se deja de «colchón». Solo cae el silencio largo: las pausas musicales cortas se respetan. */
const val TRIM_MIN_SILENCE_US = 1_200_000L
const val TRIM_PADDING_US = 150_000L

private fun smoothstep(x: Float): Float { val c = x.coerceIn(0f, 1f); return c * c * (3f - 2f * c) }

/**
 * Factor de volumen (0..1) por los bordes de una canción: sube al empezar y baja al terminar, en [fadeMs] ms (nunca más de un tercio de la canción).
 * Sin fundido (fadeMs ≤ 0) o sin duración conocida devuelve 1.
 */
fun edgeFade(posMs: Long, durMs: Long, fadeMs: Long): Float {
    if (fadeMs <= 0L || durMs <= 0L) return 1f
    val f = minOf(fadeMs, durMs / 3).coerceAtLeast(1L)
    val fin = smoothstep(posMs.toFloat() / f)
    val fout = smoothstep((durMs - posMs).toFloat() / f)
    return minOf(fin, fout)
}

/**
 * Control de ganancia de las muestras PCM de 16 bits intercaladas: aplica el fundido de los bordes y, si se pide, normaliza el volumen.
 *
 * Normalización: mide el nivel (RMS) de lo que va sonando y lleva la ganancia hacia un nivel objetivo, con límites (−9 dB … +6 dB):
 * baja rápido cuando algo suena fuerte y sube despacio, sin tocar los silencios. Es adaptativa (no usa datos de la canción): en los
 * primeros segundos de cada canción se ajusta más rápido. Los cambios de ganancia se reparten dentro de cada bloque (sin saltos ni «clics»)
 * y el resultado se limita a 16 bits (nunca da la vuelta).
 */
class GainController(var sampleRate: Int = 44_100, var channels: Int = 2) {
    private var meanSquare = 0.0
    private var agcDb = 0.0
    private var lastGain = 1.0
    private var seconds = 0.0          // tiempo medido desde el comienzo de la canción (para ajustar rápido al principio)

    /** Cambio de canción: se vuelve a medir (la ganancia actual se conserva y va hacia la nueva). */
    fun newTrack() { meanSquare = 0.0; seconds = 0.0 }

    fun gainDb() = agcDb

    /** Procesa [n] muestras de [buf] en el lugar. */
    fun process(buf: ShortArray, n: Int, edge: Float, normalize: Boolean) {
        val ch = channels.coerceAtLeast(1)
        val frames = n / ch
        if (frames <= 0) return
        var target = edge.toDouble().coerceIn(0.0, 1.0)

        if (normalize) {
            var acc = 0.0
            for (i in 0 until frames * ch) { val v = buf[i] / 32768.0; acc += v * v }
            val bufMs = acc / (frames * ch)
            val dt = frames.toDouble() / sampleRate
            if (bufMs > SILENCE_MS) {
                val tau = if (seconds < FAST_SECONDS) TAU_FAST else TAU_SLOW
                val a = 1.0 - exp(-dt / tau)
                meanSquare = if (meanSquare == 0.0) bufMs else meanSquare + a * (bufMs - meanSquare)
                seconds += dt
            }
            if (meanSquare > 0.0) {
                val levelDb = 10.0 * log10(meanSquare)
                val want = (TARGET_DB - levelDb).coerceIn(MIN_DB, MAX_DB)
                val step = (if (want < agcDb) DOWN_DB_PER_S else UP_DB_PER_S) * dt
                agcDb = if (want > agcDb) minOf(want, agcDb + step) else maxOf(want, agcDb - step)
            }
            target *= 10.0.pow(agcDb / 20.0)
        } else if (agcDb != 0.0) {
            agcDb = 0.0                                   // apagada: la ganancia vuelve a 1 con la misma rampa suave
        }

        if (lastGain == 1.0 && target == 1.0) return       // nada que hacer
        val from = lastGain
        for (f in 0 until frames) {
            val g = from + (target - from) * (f + 1) / frames
            val base = f * ch
            for (c in 0 until ch) {
                val v = (buf[base + c] * g).roundToInt()
                buf[base + c] = (if (v > 32767) 32767 else if (v < -32768) -32768 else v).toShort()
            }
        }
        lastGain = target
    }

    companion object {
        const val TARGET_DB = -17.0
        const val MIN_DB = -9.0
        const val MAX_DB = 6.0
        const val DOWN_DB_PER_S = 12.0
        const val UP_DB_PER_S = 3.0
        const val SILENCE_MS = 1e-5                // −50 dBFS: por debajo es silencio y no se mide
        const val TAU_FAST = 0.8
        const val TAU_SLOW = 3.0
        const val FAST_SECONDS = 4.0
    }
}
