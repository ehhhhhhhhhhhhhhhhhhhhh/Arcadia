package com.bibliotecayt

import com.bibliotecayt.data.*
import org.junit.Assert.*
import org.junit.Test

class OnboardingLogicTest {
    @Test fun coversTheEightTopics() {
        val s = onboardingSteps(true, true)
        assertEquals(8, s.size)
        assertEquals(listOf("Biblioteca", "Buscar", "Recomendaciones", "Reproductor", "Favoritos y artistas", "Descargas", "Configuración", "Actualizaciones"), s.map { it.title })
        assertTrue(s.all { it.text.length > 20 })
    }

    @Test fun adaptsToChoices() {
        assertTrue(onboardingSteps(true, true)[0].text.contains("Arriba elegís"))
        assertTrue(onboardingSteps(false, true)[0].text.contains("pestañas"))
        assertTrue(onboardingSteps(true, true)[3].text.contains("pantalla completa"))
        assertFalse(onboardingSteps(true, false)[3].text.contains("hacia abajo"))
    }

    @Test fun navigationStaysInRange() {
        assertEquals(0, onbBack(0))
        assertEquals(2, onbBack(3))
        assertEquals(8, onbNext(7, 8))
        assertEquals(8, onbNext(8, 8))
    }

    @Test fun tabKeysAreRealTabs() {
        val keys = setOf("home", "search", "library", "config")
        assertTrue(onboardingSteps(true, true).mapNotNull { it.tabKey }.all { it in keys })
    }
}
