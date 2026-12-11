package com.bibliotecayt.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PrivacyInfoTest {
    @Test fun everyNetFeatureHasOneCompleteDisclosure() {
        assertEquals(NetFeature.values().size, NET_DISCLOSURES.size)
        for (f in NetFeature.values()) {
            val d = NET_DISCLOSURES.filter { it.feature == f }
            assertEquals("falta o sobra la ficha de ${f.id}", 1, d.size)
            assertTrue(d[0].servers.isNotBlank() && d[0].sends.isNotBlank() && d[0].purpose.isNotBlank())
        }
    }

    @Test fun neverClaimsNothingIsSent() {
        // cada conexión muestra la IP como mínimo: no se puede decir "no se envía nada"
        for (d in NET_DISCLOSURES) assertFalse(d.sends.lowercase().startsWith("nada"))
        for (d in NET_DISCLOSURES) assertTrue("${d.feature.id} no menciona la IP", d.sends.contains("IP"))
    }

    @Test fun disclosuresMentionTheRealHosts() {
        assertTrue(disclosureFor(NetFeature.LYRICS).servers.contains("lrclib.net"))
        assertTrue(disclosureFor(NetFeature.META).servers.contains("itunes.apple.com"))
        assertTrue(disclosureFor(NetFeature.UPDATES).servers.contains("github.com"))
        assertTrue(disclosureFor(NetFeature.SEARCH).servers.contains("youtube.com"))
    }

    @Test fun localStorageNotesExist() { assertTrue(LOCAL_STORAGE_NOTES.size >= 4) }
}
