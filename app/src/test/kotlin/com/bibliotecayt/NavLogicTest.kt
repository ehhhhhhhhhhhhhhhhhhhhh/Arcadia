package com.bibliotecayt.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NavLogicTest {
    private val all = listOf("home", "search", "library", "albums", "player", "config")

    @Test fun keepsWantedTabWhenItExists() {
        assertEquals("albums", resolveTabKey(all, "albums", "library"))
    }

    @Test fun hiddenTabFallsBackToStartNotToFirst() {
        // antes: caía en la posición 0 (Recomendaciones) y el indicador quedaba pegado ahí
        val without = all - "albums"
        assertEquals("library", resolveTabKey(without, "albums", "library"))
    }

    @Test fun startAlsoHiddenFallsBackToFirst() {
        assertEquals("search", resolveTabKey(listOf("search", "config"), "albums", "library"))
        assertEquals("", resolveTabKey(emptyList(), "albums", "library"))
    }

    @Test fun reorderingTabsDoesNotChangeTheSelectedTab() {
        val reordered = listOf("config", "player", "albums", "library", "search", "home")
        val key = resolveTabKey(reordered, "albums", "library")
        assertEquals("albums", key)
        assertEquals(2, tabIndexOf(reordered, key))
        assertEquals(3, tabIndexOf(all, key))
    }

    @Test fun removingEarlierTabsKeepsSelectionByKeyNotByIndex() {
        // con índices, quitar "home" (posición 0) movía la selección a otra pestaña
        val before = tabIndexOf(all, "albums")
        val after = tabIndexOf(all - "home", resolveTabKey(all - "home", "albums", "library"))
        assertEquals(3, before); assertEquals(2, after)
        assertEquals("albums", (all - "home")[after])
    }

    @Test fun unknownKeyIndexIsZeroNeverNegative() {
        assertEquals(0, tabIndexOf(all, "nada"))
    }

    @Test fun pagerStepsAvoidCrossingEveryPage() {
        assertEquals(null to 3, pagerSteps(2, 3))
        assertEquals(null to 1, pagerSteps(2, 1))
        assertEquals(null to 2, pagerSteps(2, 2))
        assertEquals(6 to 7, pagerSteps(0, 7))        // salta a la vecina y anima un solo paso
        assertEquals(1 to 0, pagerSteps(7, 0))
        assertEquals(4 to 5, pagerSteps(1, 5))
    }

    @Test fun tabNamesRoundTrip() {
        val m = mapOf("library" to "Mi música", "albums" to "Discos")
        assertEquals(m, parseTabNames(encodeTabNames(m)))
        assertEquals(emptyMap<String, String>(), parseTabNames(""))
    }

    @Test fun tabNamesAreSanitized() {
        val p = parseTabNames("a=Uno;b=;=Sin clave;c=  ;d=Nombre larguísimo de más de dieciocho letras;basura")
        assertEquals("Uno", p.getValue("a"))
        assertEquals("Nombre larguísimo", p.getValue("d"))                     // se corta en 18 y no queda con espacio al final
        assertTrue(p.getValue("d").length <= TAB_NAME_MAX)
        assertFalse(p.containsKey("b")); assertFalse(p.containsKey("c"))
    }

    @Test fun separatorsInsideNamesCannotBreakTheEncoding() {
        val m = withTabName(emptyMap(), "library", "Biblioteca", "Mis;cosas=raras")
        val back = parseTabNames(encodeTabNames(m))
        assertEquals(1, back.size)
        assertFalse(back.getValue("library").contains(';')); assertFalse(back.getValue("library").contains('='))
    }

    @Test fun labelFallsBackToOriginal() {
        assertEquals("Biblioteca", tabLabel("library", "Biblioteca", emptyMap()))
        assertEquals("Mi música", tabLabel("library", "Biblioteca", mapOf("library" to "Mi música")))
        assertEquals("Biblioteca", tabLabel("library", "Biblioteca", mapOf("library" to "  ")))
    }

    @Test fun emptyOrOriginalNameRestoresDefault() {
        val m = mapOf("library" to "Mi música", "albums" to "Discos")
        assertEquals(mapOf("albums" to "Discos"), withTabName(m, "library", "Biblioteca", ""))
        assertEquals(mapOf("albums" to "Discos"), withTabName(m, "library", "Biblioteca", "Biblioteca"))
        assertEquals(mapOf("library" to "Mis temas", "albums" to "Discos"), withTabName(m, "library", "Biblioteca", " Mis temas "))
    }

    @Test fun designValidation() {
        assertEquals("compact", NavDesign.valid("compact")); assertEquals("modern", NavDesign.valid("modern"))
        assertEquals("classic", NavDesign.valid("raro")); assertEquals("classic", NavDesign.valid(""))
    }

    @Test fun compactLayoutMath() {
        assertEquals(36, compactCell(360, 10)); assertTrue(compactFits(360, 10)); assertFalse(compactFits(320, 10))
        assertEquals(360, compactCell(360, 0)); assertTrue(compactFits(360, 0))
    }
}
