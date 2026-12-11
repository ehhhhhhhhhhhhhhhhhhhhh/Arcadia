package com.bibliotecayt.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IndexLogicTest {
    @Test fun lettersIgnoreAccentsCaseAndSymbols() {
        assertEquals('N', indexLetter("Ñandú"))
        assertEquals('E', indexLetter("éxitos"))
        assertEquals('Q', indexLetter("¿Qué pasó?"))
        assertEquals('I', indexLetter("(Intro)"))
        assertEquals('#', indexLetter("99 Luftballons"))
        assertEquals('#', indexLetter("   "))
        assertEquals('#', indexLetter(""))
        assertEquals('#', indexLetter("日本語"))
    }

    @Test fun startsAndJumps() {
        val names = listOf("1 Cosa", "Abba", "Adele", "Bowie", "Queen", "Zeta")
        val st = letterStarts(names)
        assertEquals(0, st['#']); assertEquals(1, st['A']); assertEquals(3, st['B']); assertEquals(4, st['Q']); assertEquals(5, st['Z'])
        assertEquals(1, jumpIndex('A', st))
        assertEquals(4, jumpIndex('C', st))        // no hay C: va a la siguiente que existe (Q)
        assertEquals(5, jumpIndex('Y', st))
        assertEquals(0, jumpIndex('#', st))
        assertNull(jumpIndex('A', emptyMap()))
    }

    @Test fun jumpPastLastLetterGoesToLastGroup() {
        val st = letterStarts(listOf("Abba", "Bowie", "Cher"))
        assertEquals(2, jumpIndex('Z', st))
    }

    @Test fun railFractionMapsToLetters() {
        val l = listOf('A', 'B', 'C', 'D')
        assertEquals('A', letterAt(0f, l)); assertEquals('B', letterAt(0.3f, l)); assertEquals('D', letterAt(1f, l)); assertEquals('D', letterAt(5f, l))
        assertEquals('A', letterAt(-1f, l)); assertEquals('#', letterAt(0.5f, emptyList()))
    }

    @Test fun currentLetterFromFirstVisible() {
        assertEquals('B', letterOfIndex(listOf("Abba", "Bowie"), 1))
        assertNull(letterOfIndex(listOf("Abba"), 7))
    }

    @Test fun manualOrderKeepsSavedFirstAndNeverLosesItems() {
        val items = listOf("a", "b", "c", "d")
        assertEquals(listOf("c", "a", "b", "d"), applyManualOrder(items, listOf("c", "zzz", "a"), { it }))     // "zzz" ya no existe; b y d son nuevos
        assertEquals(items, applyManualOrder(items, emptyList(), { it }))
        assertEquals(items.toSet(), applyManualOrder(items, listOf("d"), { it }).toSet())
    }

    @Test fun orderEncodingSurvivesTrickyKeys() {
        val keys = listOf("pink floyd\u0001the wall", "a,b\u0001c;d", "x")
        assertEquals(keys, decodeOrder(encodeOrder(keys)))
        assertEquals(emptyList<String>(), decodeOrder(""))
    }

    @Test fun moveItemBounds() {
        assertEquals(listOf("b", "c", "a"), moveItem(listOf("a", "b", "c"), 0, 2))
        assertEquals(listOf("c", "a", "b"), moveItem(listOf("a", "b", "c"), 2, 0))
        assertEquals(listOf("a", "b"), moveItem(listOf("a", "b"), 0, 9))
        assertEquals(listOf("a", "b"), moveItem(listOf("a", "b"), -1, 1))
    }

    @Test fun albumFilters() {
        val lib = AlbumFacts(true, false, 0, 0)
        val hearted = AlbumFacts(true, false, 2, 0)
        val favOnly = AlbumFacts(false, true, 0, 0)
        val heardOnly = AlbumFacts(false, false, 0, 3)
        assertTrue(albumVisible("library", lib)); assertTrue(albumVisible("library", favOnly)); assertFalse(albumVisible("library", heardOnly))
        assertFalse(albumVisible("hearted", lib)); assertTrue(albumVisible("hearted", hearted)); assertTrue(albumVisible("hearted", favOnly))
        assertTrue(albumVisible("heard", heardOnly)); assertFalse(albumVisible("heard", lib)); assertTrue(albumVisible("heard", favOnly))
        assertTrue(albumVisible("favFirst", lib)); assertTrue(albumPinned("favFirst", favOnly)); assertFalse(albumPinned("library", favOnly))
        assertTrue(albumVisible("algo raro", lib))            // modo desconocido = como siempre
    }

    @Test fun menuArrangement() {
        val ids = listOf("next", "queue", "playlist", "like", "radio")
        assertEquals(ids, arrangeMenu(ids, "", ""))
        assertEquals(listOf("next", "playlist", "radio"), arrangeMenu(ids, "queue,like", ""))
        assertEquals(listOf("radio", "like", "next", "queue", "playlist"), arrangeMenu(ids, "", "radio,like"))
        assertEquals(listOf("radio", "next", "queue", "playlist"), arrangeMenu(ids, "like", "radio,like,fantasma"))
        assertEquals(listOf("b", "a", "nueva"), arrangeMenu(listOf("a", "b", "nueva"), "", "b,a"))   // la acción nueva queda al final
    }

    @Test fun fieldLists() {
        val all = listOf("album", "year", "genre", "trackNo")
        assertEquals(listOf("year", "album"), parseFields("year, album, basura, year", all))
        assertEquals(listOf("year", "album", "genre"), toggleField(listOf("year", "album"), "genre", all))
        assertEquals(listOf("album"), toggleField(listOf("year", "album"), "year", all))
        assertEquals(listOf("album", "year"), moveField(listOf("year", "album"), "year", 1))
        assertEquals(listOf("year", "album"), moveField(listOf("year", "album"), "year", -1))
        assertEquals(listOf("year", "album"), moveField(listOf("year", "album"), "noexiste", 1))
    }
}
