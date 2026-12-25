package com.bibliotecayt

import com.bibliotecayt.data.*
import org.junit.Assert.*
import org.junit.Test

class DefaultsLogicTest {
    @Test fun newInstallFreezesNothing() {
        assertTrue(defaultsToFreeze(false, emptySet(), 0).isEmpty())
    }

    @Test fun existingInstallKeepsOldDefaultsOnlyForUnsetKeys() {
        val r = defaultsToFreeze(true, setOf("playermode", "lysize", "theme"), 0)
        assertFalse("playermode" in r)            // el usuario ya lo había guardado: no se toca
        assertFalse("lysize" in r)
        assertEquals("ask", r["startmode"])
        assertEquals(0, r["libstart2"])
        assertEquals(OLD_DEFAULTS.size - 2 + OLD_DEFAULTS_V3.size, r.size)
    }

    @Test fun runsOnlyOnce() {
        assertTrue(defaultsToFreeze(true, emptySet(), DEFAULTS_VERSION).isEmpty())
    }

    @Test fun typesAreSupported() {
        for ((k, v) in OLD_DEFAULTS) assertTrue("$k", v is String || v is Int || v is Boolean)
    }

    @Test fun upgradeFrom62OnlyFreezesTheEngine() {
        val r = defaultsToFreeze(true, emptySet(), 2)
        assertEquals(mapOf<String, Any>("engine" to "race"), r)
        assertFalse("playermode" in r)               // los valores de 6.1 no se vuelven a tocar
    }

    @Test fun userChoiceOfEngineIsNeverOverwritten() {
        assertTrue(defaultsToFreeze(true, setOf("engine"), 2).isEmpty())
    }
}
