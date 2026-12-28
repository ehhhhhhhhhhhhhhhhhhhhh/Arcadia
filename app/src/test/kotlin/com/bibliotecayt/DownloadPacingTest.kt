package com.bibliotecayt

import com.bibliotecayt.data.DownloadGovernor
import com.bibliotecayt.data.botWallRequeueNote
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadPacingTest {
    private var t = 1_000_000L
    private fun gov() = DownloadGovernor { t }

    @Test fun freshGovernorNeverWaitsAndKeepsConfiguredParallel() {
        val g = gov()
        assertEquals(0L, g.waitMs()); assertEquals(3, g.maxParallel(3))
    }

    @Test fun botWallBlocksStartsAndDropsToOneAtATime() {
        val g = gov()
        assertEquals(20_000L, g.onBotWall())
        assertEquals(20_000L, g.waitMs())
        assertEquals(1, g.maxParallel(3))
        t += 20_000
        assertEquals(0L, g.waitMs())      // terminó la espera
    }

    @Test fun waitGrowsAndIsCapped() {
        val g = gov()
        val w = (1..10).map { g.onBotWall() }
        assertEquals(listOf(20_000L, 40_000L, 80_000L, 160_000L, 180_000L, 180_000L), w.take(6))
        assertTrue(w.all { it <= 180_000L })
    }

    @Test fun successesRelaxTheBrake() {
        val g = gov()
        g.onBotWall(); g.onBotWall()
        t += 200_000
        g.onSuccess(); assertEquals(1, g.strikes())
        g.onSuccess(); assertEquals(0, g.strikes())
        assertEquals(0L, g.waitMs()); assertEquals(3, g.maxParallel(3))
    }

    @Test fun gapBetweenStartsOnlyUnderPressure() {
        val g = gov()
        g.markStart(); assertEquals(0L, g.waitMs())            // sin avisos: sin pausa extra
        g.onBotWall(); t += 20_000; g.markStart()
        assertEquals(4_000L, g.waitMs())
        t += 4_000; assertEquals(0L, g.waitMs())
    }

    @Test fun pressureExpiresAfterQuietTime() {
        val g = gov()
        g.onBotWall()
        t += 11 * 60_000
        assertEquals(3, g.maxParallel(3))
    }

    @Test fun noteMentionsSecondsRoundedUp() {
        assertTrue(botWallRequeueNote(20_001).contains("21 s"))
    }
}
