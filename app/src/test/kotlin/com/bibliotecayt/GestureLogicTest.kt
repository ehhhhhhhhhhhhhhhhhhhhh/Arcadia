package com.bibliotecayt.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GestureLogicTest {
    private val lib = SwipeCtx(inList = false, canSelect = true, downloaded = true, hasVideoId = true)

    @Test fun invalidActionsBecomeNone() {
        assertEquals("none", swipeActionFor("inventada", lib))
        assertEquals("none", swipeActionFor("none", lib))
        assertEquals("next", swipeActionFor("next", lib))
    }

    @Test fun removeFromListOnlyInsideAList() {
        assertEquals("none", swipeActionFor("removeFromList", lib))
        assertEquals("removeFromList", swipeActionFor("removeFromList", lib.copy(inList = true)))
    }

    @Test fun selectDownloadRadioShareDependOnContext() {
        assertEquals("none", swipeActionFor("select", lib.copy(canSelect = false)))
        assertEquals("none", swipeActionFor("download", lib))                       // ya descargada
        assertEquals("download", swipeActionFor("download", lib.copy(downloaded = false)))
        assertEquals("none", swipeActionFor("download", lib.copy(downloaded = false, hasVideoId = false)))
        assertEquals("none", swipeActionFor("radio", lib.copy(hasVideoId = false)))
        assertEquals("share", swipeActionFor("share", lib))
    }

    @Test fun everyListedActionIsValid() {
        for ((id, label) in SwipeAct.ALL) { assertEquals(id, SwipeAct.valid(id)); assertTrue(label.isNotBlank()) }
        assertEquals(SwipeAct.ALL.size, SwipeAct.ALL.map { it.first }.toSet().size)
    }

    @Test fun hapticAllowedRespectsMasterAndAreas() {
        assertTrue(hapticAllowed(true, "", "select"))
        assertFalse(hapticAllowed(false, "", "select"))
        assertFalse(hapticAllowed(true, "select,nav", "select"))
        assertTrue(hapticAllowed(true, "select,nav", "swipe"))
        assertFalse(hapticAllowed(true, HapticAreas.DEFAULT_OFF, "player"))
        assertTrue(hapticAllowed(true, HapticAreas.DEFAULT_OFF, "select"))
    }

    @Test fun toggleAreaKeepsKnownIdsOnly() {
        assertEquals("select", toggleArea("", "select", false))
        assertEquals("", toggleArea("select", "select", true))
        assertEquals("select,nav", toggleArea("nav", "select", false))      // orden fijo, sin repetidos
        assertEquals("select,nav", toggleArea("select,nav", "select", false))
        assertEquals("nav", toggleArea("nav,basura", "otra", false))
    }

    @Test fun hapticSpecScalesWithStrength() {
        val l = hapticSpec("light", "click"); val m = hapticSpec("medium", "click"); val s = hapticSpec("strong", "click")
        assertTrue(l.durationMs < m.durationMs && m.durationMs < s.durationMs)
        assertTrue(l.amplitude < m.amplitude && m.amplitude < s.amplitude)
        assertTrue(hapticSpec("medium", "heavy").durationMs > hapticSpec("medium", "tick").durationMs)
        val max = hapticSpec("strong", "heavy")
        assertTrue(max.amplitude in 1..255 && max.durationMs in 5..100)
        assertEquals(hapticSpec("medium", "tick"), hapticSpec("raro", "tick"))
    }

    @Test fun strongReallyReachesFullAmplitude() {
        // antes el máximo llegaba apenas a 128/255: ahora la fuerza máxima usa toda la amplitud sin alargar la vibración
        assertEquals(255, hapticSpec("strong", "click").amplitude)
        assertEquals(255, hapticSpec("strong", "heavy").amplitude)
        assertTrue(hapticSpec("medium", "click").amplitude >= 150)
        assertTrue(hapticSpec("light", "click").amplitude >= 60)
        for (st in listOf("light", "medium", "strong")) for (k in listOf("tick", "click", "heavy")) assertTrue(hapticSpec(st, k).durationMs <= 70)
    }

    @Test fun multiPulsePatterns() {
        val ok = hapticPattern("medium", "success")!!
        assertEquals(ok.timings.size, ok.amplitudes.size)
        assertEquals(0, ok.amplitudes[0])
        val err = hapticPattern("strong", "error")!!
        assertEquals(err.timings.size, err.amplitudes.size)
        assertTrue(err.amplitudes.max() == 255)
        assertTrue(hapticPattern("medium", "tick") == null)
    }

    @Test fun confirmAreaExistsAndIsOnByDefault() {
        assertTrue("confirm" in HapticAreas.ids)
        assertFalse("confirm" in parseAreas(HapticAreas.DEFAULT_OFF))
    }
}
