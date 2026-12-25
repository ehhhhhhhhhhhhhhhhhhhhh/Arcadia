package com.bibliotecayt

import com.bibliotecayt.data.SplashLogic
import org.junit.Assert.*
import org.junit.Test

class SplashLogicTest {
    @Test fun totalIsShorterThanAOneSecondStart() {
        assertTrue(SplashLogic.TOTAL_MS < 800)
    }

    @Test fun waveGoesLeftToRightAndEnds() {
        // la primera barra brilla antes que la última
        assertTrue(SplashLogic.pulse(0, 100f) > SplashLogic.pulse(4, 100f))
        assertTrue(SplashLogic.pulse(4, 4 * SplashLogic.STEP_MS + 100f) > 0.9f)
        // cada barra termina de brillar antes del acercamiento
        for (i in 0 until SplashLogic.BARS) {
            assertEquals(0f, SplashLogic.pulse(i, (i * SplashLogic.STEP_MS + SplashLogic.PULSE_MS).toFloat()), 1e-4f)
            assertTrue(i * SplashLogic.STEP_MS + SplashLogic.PULSE_MS <= SplashLogic.ZOOM_START_MS)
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
    }
}
