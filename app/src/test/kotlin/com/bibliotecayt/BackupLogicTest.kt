package com.bibliotecayt.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupLogicTest {
    @Test fun deviceSpecificKeysAreSkipped() {
        assertFalse(backupKeyAllowed("downloadDir"))
        assertFalse(backupKeyAllowed("_internal"))
        assertTrue(backupKeyAllowed("hapticon"))
        assertTrue(backupKeyAllowed("vocab"))
    }

    @Test fun fileNameHasDateAndExtension() {
        val n = backupFileName(1_800_000_000_000L)
        assertTrue(n.startsWith("arcadia-copia-") && n.endsWith(".json"))
        assertEquals("arcadia-copia-".length + 13 + ".json".length, n.length)
    }

    @Test fun versionChecks() {
        assertNull(backupProblem(1, true))
        assertNull(backupProblem(3, true))
        assertNotNull(backupProblem(4, true))
        assertNotNull(backupProblem(3, false))
    }
}
