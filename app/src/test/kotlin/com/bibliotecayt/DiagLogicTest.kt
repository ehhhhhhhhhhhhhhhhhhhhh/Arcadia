package com.bibliotecayt

import com.bibliotecayt.data.*
import org.junit.Assert.*
import org.junit.Test

class DiagLogicTest {
    @Test fun reasonsAreDescribed() {
        assertTrue(exitReasonText(2).contains("señal"))
        assertTrue(exitReasonText(3).contains("memoria"))
        assertTrue(exitReasonText(4).contains("error"))
        assertTrue(exitReasonText(99).contains("99"))
        for (c in 1..16) assertFalse(exitReasonText(c).contains("desconocido"))
    }

    @Test fun onlyCrashesAndAnrAreAppFaults() {
        assertTrue(exitIsAppFault(4)); assertTrue(exitIsAppFault(5)); assertTrue(exitIsAppFault(6))
        assertFalse(exitIsAppFault(2)); assertFalse(exitIsAppFault(3)); assertFalse(exitIsAppFault(10))
    }

    @Test fun logIsBounded() {
        var log = ""
        repeat(500) { log = appendLog(log, "entrada $it con algo de texto para ocupar espacio", 2000) }
        assertTrue(log.length <= 2000)
        assertTrue(log.endsWith("entrada 499 con algo de texto para ocupar espacio"))
        assertFalse(log.startsWith("entrada 0 "))       // se recorta por el principio, en un salto de línea
    }

    @Test fun entryKeepsFirstLinesOnly() {
        val t = (1..40).joinToString("\n") { "at línea $it" }
        val e = formatCrashEntry(123L, "uncaught", t, 5)
        assertEquals(6, e.lines().size)
        assertTrue(e.startsWith("[123] uncaught"))
    }
}
