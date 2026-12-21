package com.bibliotecayt

import com.bibliotecayt.data.*
import org.junit.Assert.*
import org.junit.Test

class DbSafetyLogicTest {
    @Test fun backupOnlyWhenVersionChanges() {
        assertTrue(needsDbBackup(7, 8, true))
        assertFalse(needsDbBackup(8, 8, true))     // mismo número: nada
        assertFalse(needsDbBackup(0, 8, true))     // instalación nueva o sin registro previo
        assertFalse(needsDbBackup(7, 8, false))    // no hay base que copiar
    }

    @Test fun pruneKeepsNewest() {
        val all = listOf("v5-a-v6", "v6-a-v7", "v7-a-v8", "basura")
        assertEquals(listOf("v5-a-v6"), backupsToPrune(all, 2))
        assertTrue(backupsToPrune(listOf("v7-a-v8"), 2).isEmpty())
        assertEquals("v7-a-v8", dbBackupFolder(7, 8))
    }

    @Test fun spaceCheck() {
        assertTrue(dbBackupFits(10L * 1024 * 1024, 100L * 1024 * 1024))
        assertFalse(dbBackupFits(10L * 1024 * 1024, 20L * 1024 * 1024))
    }
}
