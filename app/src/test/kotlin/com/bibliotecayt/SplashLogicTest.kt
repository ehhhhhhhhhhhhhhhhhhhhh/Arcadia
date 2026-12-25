package com.bibliotecayt

import com.bibliotecayt.data.SplashLogic
import org.junit.Assert.*
import org.junit.Test

class SplashLogicTest {
    @Test fun lastsLongEnoughToBeNoticedButNotTooLong() {
        assertTrue(SplashLogic.TOTAL_MS in 1000..1600)
        assertTrue(SplashLogic.PULSE_MS >= 300)           // cada barra destella lo suficiente como para verse
    }

    @Test fun barsStayLitAfterTheirFlash() {
        for (i in 0 until SplashLogic.BARS) {
            assertEquals(SplashLogic.DIM, SplashLogic.presence(i, 0f), 1e-4f)
            assertEquals(1f, SplashLogic.presence(i, SplashLogic.ZOOM_START_MS.toFloat()), 1e-4f)
        }
        // una barra de la izquierda se enciende antes que una de la derecha
        assertTrue(SplashLogic.presence(0, 300f) > SplashLogic.presence(4, 300f))
        var prev = 0f
        for (ms in 0..SplashLogic.TOTAL_MS step 20) { val p = SplashLogic.presence(2, ms.toFloat()); assertTrue(p >= prev - 1e-6f); prev = p }
    }

    @Test fun waveGoesLeftToRightAndEnds() {
        // la primera barra brilla antes que la última
        assertTrue(SplashLogic.pulse(0, SplashLogic.WAVE_START_MS + 100f) > SplashLogic.pulse(4, SplashLogic.WAVE_START_MS + 100f))
        assertTrue(SplashLogic.pulse(4, SplashLogic.WAVE_START_MS + 4 * SplashLogic.STEP_MS + SplashLogic.PULSE_MS / 2f) > 0.9f)
        // cada barra termina de brillar antes del acercamiento
        for (i in 0 until SplashLogic.BARS) {
            val end = SplashLogic.WAVE_START_MS + i * SplashLogic.STEP_MS + SplashLogic.PULSE_MS
            assertEquals(0f, SplashLogic.pulse(i, end.toFloat()), 1e-4f)
            assertTrue(end <= SplashLogic.ZOOM_START_MS)
        }
        assertEquals(0f, SplashLogic.pulse(2, -50f), 0f)
    }

    @Test fun zoomIsMonotonicAndBounded() {
        var prev = 0f
        for (ms in 0..SplashLogic.TOTAL_MS step 20) {
            val z = SplashLogic.zoomProgress(ms.toFloat())
            assertTrue(z in 0f..1f); assertTrue(z >= prev); prev = z
        }
        assertEquals(1f, SplashLogic.zoomScale(0f), 0f)
        assertEquals(SplashLogic.MAX_ZOOM, SplashLogic.zoomScale(SplashLogic.TOTAL_MS.toFloat()), 1e-3f)
        assertEquals(1f, SplashLogic.zoomScale(SplashLogic.ZOOM_START_MS.toFloat()), 0f)
    }

    @Test fun overlayDisappearsExactlyAtTheEnd() {
        assertEquals(1f, SplashLogic.overlayAlpha(0f), 0f)
        assertEquals(1f, SplashLogic.overlayAlpha(SplashLogic.ZOOM_START_MS.toFloat()), 0f)
        assertEquals(0f, SplashLogic.overlayAlpha(SplashLogic.TOTAL_MS.toFloat()), 1e-4f)
        var prev = 1f
        for (ms in SplashLogic.ZOOM_START_MS..SplashLogic.TOTAL_MS step 10) {
            val a = SplashLogic.overlayAlpha(ms.toFloat()); assertTrue(a <= prev + 1e-6f); prev = a
        }
    }

    @Test fun playsOnlyOnFreshLaunchWithAnimationsOn() {
        assertTrue(SplashLogic.shouldPlay(200, false))
        assertFalse(SplashLogic.shouldPlay(0, false))
        assertFalse(SplashLogic.shouldPlay(200, true))
        assertFalse(SplashLogic.shouldPlay(200, false, enabled = false))      // quitada en Ajustes
    }
}
