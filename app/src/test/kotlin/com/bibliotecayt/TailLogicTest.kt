package com.bibliotecayt

import com.bibliotecayt.data.TailTrimmer
import com.bibliotecayt.data.inTailZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sin

class TailLogicTest {
    private val rate = 8_000

    /** [seconds] de tono a [db] dBFS; [endDb] hace que se vaya apagando de forma pareja. */
    private fun tone(seconds: Double, db: Double, endDb: Double = db): ShortArray {
        val n = (seconds * rate).toInt()
        return ShortArray(n) { i ->
            val level = db + (endDb - db) * i / n
            (10.0.pow(level / 20.0) * 1.414 * 32767 * sin(i * 0.7)).toInt().coerceIn(-32768, 32767).toShort()
        }
    }

    private fun silence(seconds: Double) = ShortArray((seconds * rate).toInt())

    private fun play(vararg parts: Pair<ShortArray, Boolean>, finish: Boolean = true): ShortArray {
        val t = TailTrimmer().apply { configure(rate, 1) }
        val out = ArrayList<Short>()
        val emit: (ShortArray, Int) -> Unit = { d, n -> for (i in 0 until n) out.add(d[i]) }
        for ((data, tail) in parts) {
            var off = 0
            while (off < data.size) { val len = minOf(1024, data.size - off); t.push(data.copyOfRange(off, off + len), len, tail, emit); off += len }
        }
        if (finish) t.finish(emit)
        return out.toShortArray()
    }

    private fun seconds(a: ShortArray) = a.size.toDouble() / rate

    @Test fun trailingSilenceIsDropped() {
        val out = play(tone(20.0, -10.0) to false, silence(8.0) to true)
        assertEquals(20.1, seconds(out), 0.15)
    }

    @Test fun silenceInTheMiddleIsNeverTouched() {
        val a = tone(12.0, -10.0); val gap = silence(4.0); val b = tone(3.0, -10.0)
        val out = play(a to false, gap to true, b to true)
        assertEquals(19.0, seconds(out), 0.01)
        assertTrue(out.contentEquals(a + gap + b))                // ni una muestra cambiada
    }

    @Test fun aDecayingLastNoteIsNotCutInHalf() {
        // se apaga de −10 a −75 dB en 4 s y después hay silencio
        val out = play(tone(20.0, -10.0) to false, (tone(4.0, -10.0, -75.0) + silence(6.0)) to true)
        assertTrue("termina en ${seconds(out)}", seconds(out) in 22.8..23.8)        // hasta donde deja de oírse, no antes
    }

    @Test fun aNoteThatNeverEndsIsFadedAfterAFewSeconds() {
        val out = play(tone(20.0, -10.0) to false, tone(20.0, -50.0) to true)
        assertEquals(25.0, seconds(out), 0.3)
        val last = out.takeLast(rate / 10).maxOf { abs(it.toInt()) }
        assertTrue(last < 20)                                     // desvanecido, no cortado
    }

    @Test fun aQuietOutroWithNewNotesIsKeptWhole() {
        var outro = ShortArray(0)
        repeat(8) { outro += tone(1.0, -48.0) + tone(0.5, -60.0) }     // 12 s de piano bajito: siguen entrando notas
        val out = play(tone(20.0, -10.0) to false, outro to true)
        assertTrue("termina en ${seconds(out)}", seconds(out) > 30.0)
    }

    @Test fun outsideTheTailZoneNothingIsHeld() {
        val x = tone(8.0, -10.0) + silence(5.0)
        assertEquals(13.0, seconds(play(x to false, finish = false)), 0.01)
    }

    @Test fun tailZone() {
        assertTrue(inTailZone(160_000, 200_000))
        assertFalse(inTailZone(100_000, 200_000))
        assertTrue(inTailZone(31_000, 60_000))
        assertFalse(inTailZone(29_000, 60_000))
        assertFalse(inTailZone(5_000, 10_000))
        assertFalse(inTailZone(5_000, 0))
    }
}
