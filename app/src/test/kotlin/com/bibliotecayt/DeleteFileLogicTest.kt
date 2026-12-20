package com.bibliotecayt

import com.bibliotecayt.data.*
import org.junit.Assert.*
import org.junit.Test

class DeleteFileLogicTest {
    private val vid = "dQw4w9WgXcQ"

    @Test fun songInAListOnlyLosesItsFile() {
        assertEquals(DeleteKind.KEEP_SONG, deleteKind(vid, isExternalContent = false, inAnyList = true))
    }

    @Test fun songWithoutListsIsKeptInTheHiddenList() {
        assertEquals(DeleteKind.KEEP_SONG_ADD_HOLDER, deleteKind(vid, false, false))
    }

    @Test fun externalFilesAreNeverDeleted() {
        val k = deleteKind(vid, isExternalContent = true, inAnyList = true)
        assertEquals(DeleteKind.EXTERNAL_REMOVE_ONLY, k)
        assertTrue(deleteDialogBody(k, 5_000_000).contains("no lo borro"))
        assertEquals("Quitar", deleteConfirmLabel(k))
    }

    @Test fun localOnlySongsExplainTheyWillDisappear() {
        val k = deleteKind("trk_12", false, false)
        assertEquals(DeleteKind.LOCAL_ONLY_REMOVE_ALL, k)
        assertTrue(deleteDialogBody(k, 0).contains("desaparece"))
    }

    @Test fun dialogUsesTheRequestedQuestionAndShowsFreedSpace() {
        val k = DeleteKind.KEEP_SONG
        assertEquals("¿Querés eliminar el archivo descargado?", deleteDialogTitle(k))
        assertEquals("Eliminar", deleteConfirmLabel(k))
        assertTrue(deleteDialogBody(k, 5_452_595).contains("5,2 MB"))
        assertFalse(deleteDialogBody(k, 0).contains("Liberás"))
    }

    @Test fun freedTextUnits() {
        assertEquals("1 KB", freedText(10))
        assertEquals("830 KB", freedText(830 * 1024L))
        assertEquals("12,5 MB", freedText((12.5 * 1024 * 1024).toLong()))
        assertEquals("1,5 GB", freedText((1.5 * 1024 * 1024 * 1024).toLong()))
    }

    @Test fun keptInfoRoundTrips() {
        val m = mapOf(vid to KeptInfo(2019, "Rock\talterno", "Sello", 3, 1), "abcdefghijk" to KeptInfo(0, "", "", 0, 0))
        val back = decodeKept(encodeKept(m))
        assertEquals(KeptInfo(2019, "Rock alterno", "Sello", 3, 1), back[vid])   // los tabuladores se limpian
        assertEquals(2, back.size)
        assertTrue(decodeKept("").isEmpty())
        assertTrue(decodeKept("basura sin tabs").isEmpty())
    }

    @Test fun hiddenListIdDoesNotClashWithSystemLists() {
        // Favoritas = -1 y las listas automáticas van de -2 a -6 (ver Lists.kt): la oculta tiene que quedar por debajo de todas.
        assertTrue(KEPT_ID < -6L)
    }
}
