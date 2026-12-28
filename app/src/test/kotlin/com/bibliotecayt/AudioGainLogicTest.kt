package com.bibliotecayt

import com.bibliotecayt.data.GainController
import com.bibliotecayt.data.TransitionMode
import com.bibliotecayt.data.edgeFade
import kotlin.math.PI
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioGainLogicTest {
    private fun sine(amp: Double, frames: Int, startFrame: Int = 0): ShortArray {
        val b = ShortArray(frames * 2)
        for (i in 0 until frames) {
            val v = (amp * 32767 * sin(2 * PI * 440 * (startFrame + i) / 44100.0)).toInt().toShort()
            b[2 * i] = v; b[2 * i + 1] = v
        }
        return b
    }
    private fun rmsDb(b: ShortArray): Double {
        var a = 0.0; for (x in b) { val v = x / 32768.0; a += v * v }
        return 10 * log10(a / b.size)
    }
    /** Pasa [seconds] segundos de seno por el control y devuelve el último bloque procesado. */
    private fun run(g: GainController, amp: Double, seconds: Int, edge: Float = 1f, norm: Boolean = true): ShortArray {
        var last = ShortArray(0); var pos = 0
        val block = 2048
        repeat(seconds * 44100 / block) { last = sine(amp, block, pos); pos += block; g.process(last, last.size, edge, norm) }
        return last
    }

    @Test fun edgeFadeRisesAtTheStartAndFallsAtTheEnd() {
        assertEquals(0f, edgeFade(0, 200_000, 4000), 0.001f)
        assertEquals(1f, edgeFade(100_000, 200_000, 4000), 0.001f)
        assertEquals(0f, edgeFade(200_000, 200_000, 4000), 0.001f)
        assertTrue(edgeFade(2000, 200_000, 4000) in 0.4f..0.6f)
        assertTrue(edgeFade(198_000, 200_000, 4000) in 0.4f..0.6f)
    }

    @Test fun edgeFadeNeverExceedsAThirdOfShortSongs() {
        // canción de 6 s con fundido de 10 s: el fundido se acota a 2 s
        assertEquals(1f, edgeFade(3000, 6000, 10_000), 0.001f)
        assertEquals(1f, edgeFade(500, 0, 4000), 0f)          // duración desconocida
        assertEquals(1f, edgeFade(0, 200_000, 0), 0f)         // sin fundido
    }

    @Test fun modesAreValidated() {
        assertEquals("normal", TransitionMode.valid("raro"))
        assertEquals(0L, TransitionMode.fadeMs("gapless", 4))
        assertEquals(4000L, TransitionMode.fadeMs("fade", 4))
        assertEquals(12_000L, TransitionMode.fadeMs("fade", 99))
        assertTrue(TransitionMode.trimSilence("gapless") && TransitionMode.trimSilence("fade") && !TransitionMode.trimSilence("normal"))
    }

    @Test fun untouchedWhenNothingIsEnabled() {
        val g = GainController()
        val src = sine(0.3, 1024); val b = src.copyOf()
        g.process(b, b.size, 1f, false)
        assertTrue(src.contentEquals(b))
    }

    @Test fun quietSongsAreBroughtUpTowardsTheTarget() {
        val g = GainController()
        val out = run(g, 0.05, 25)                      // ≈ −29 dBFS RMS: pide más de +6 dB → queda en el tope
        assertTrue("subió", g.gainDb() > 5.5)
        assertTrue(rmsDb(out) > rmsDb(sine(0.05, 2048)) + 5.0)
    }

    @Test fun loudSongsAreBroughtDownAndNeverClip() {
        val g = GainController()
        val out = run(g, 0.95, 20)
        assertTrue("bajó", g.gainDb() < -3.0)
        assertTrue(out.all { it in -32768..32767 })
        assertTrue(rmsDb(out) < rmsDb(sine(0.95, 2048)) - 3.0)
    }

    @Test fun midLevelSongsEndNearTheTarget() {
        val g = GainController()
        val out = run(g, 0.2, 40)                       // sinusoide 0,2 → ≈ −17 dBFS RMS
        assertEquals(GainController.TARGET_DB, rmsDb(out), 1.5)
    }

    @Test fun silenceDoesNotRaiseTheGain() {
        val g = GainController()
        run(g, 0.2, 10)
        val before = g.gainDb()
        val silent = ShortArray(4096)
        repeat(200) { g.process(silent, silent.size, 1f, true) }
        assertEquals(before, g.gainDb(), 0.01)
    }

    @Test fun turningItOffReturnsToUnityWithoutJumps() {
        val g = GainController()
        run(g, 0.05, 25)
        val b = sine(0.05, 2048); g.process(b, b.size, 1f, false)
        assertEquals(0.0, g.gainDb(), 0.0001)
        // el primer bloque «apagado» todavía viene de la ganancia alta: el último valor ya es 1:1 (rampa)
        val ref = sine(0.05, 2048)
        assertEquals(ref[ref.size - 2].toInt(), b[b.size - 2].toInt())
    }

    @Test fun fadeScalesSamplesLinearlyInsideABlock() {
        val g = GainController()
        val b = ShortArray(2000) { 10000 }
        g.process(b, b.size, 0f, false)                 // de 1 a 0 dentro del bloque
        assertTrue(b[0] > 9900 && b[b.size - 1].toInt() == 0)
        assertTrue(b.toList().zipWithNext().all { (x, y) -> y <= x })
    }

    @Test fun rmsHelperSanity() {
        assertEquals(-3.01 - 10.0 * 0, rmsDb(sine(1.0, 4410)), 0.2)
        assertTrue(sqrt(2.0) > 1.4)
    }
}
