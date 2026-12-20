package com.bibliotecayt

import com.bibliotecayt.data.*
import org.junit.Assert.*
import org.junit.Test

class StartLogicTest {
    @Test fun startKeyFollowsTheChosenMode() {
        assertEquals("library", startKeyFor("tab", "library", "albums"))
        assertEquals("library", startKeyFor("ask", "library", "albums"))        // mientras no se elige, se usa la fija
        assertEquals("albums", startKeyFor("last", "library", "albums"))
        assertEquals("library", startKeyFor("last", "library", ""))            // sin última pestaña guardada
        assertEquals("home", startKeyFor("home", "library", "albums"))
    }

    @Test fun missingTabFallsBackSafely() {
        val keys = listOf("library", "albums", "config")
        assertEquals("library", resolveTabKey(keys, startKeyFor("home", "library", ""), "library"))   // Inicio oculta → la fija
    }
}
