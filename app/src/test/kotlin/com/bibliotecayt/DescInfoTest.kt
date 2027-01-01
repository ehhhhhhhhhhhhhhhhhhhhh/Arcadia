package com.bibliotecayt

import com.bibliotecayt.data.descInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DescInfoTest {
    @Test fun official() {
        val d = descInfo("Provided to YouTube by X\n\nTema · Artista\n\nMi Disco\n\n℗ 2019 Sello\n\nReleased on: 2018-05-04\n")
        assertEquals(2018, d.year); assertEquals("Mi Disco", d.album); assertNull(d.genre)
    }
    @Test fun freeText() {
        val d = descInfo("Video oficial\nAño: 2021\nGénero: Cumbia\n")
        assertEquals(2021, d.year); assertEquals("Cumbia", d.genre); assertNull(d.album)
    }
    @Test fun hashtag() = assertEquals("Reggaetón", descInfo("Escuchalo #estreno #Reggaeton").genre)
    @Test fun uploadDatesAreNotUsed() = assertEquals(0, descInfo("Subido en 2024. Seguinos!").year)
}

class AzOrderTest {
    @Test fun missingLetterNeverJumpsToNumbers() {
        val st = com.bibliotecayt.data.letterStarts(listOf("Abba", "Cher", "99 Globos"))
        assertEquals(1, com.bibliotecayt.data.jumpIndex('H', st))
        assertEquals(2, com.bibliotecayt.data.jumpIndex('#', st))
    }
    @Test fun numbersLastPutsHashAtBottom() = assertEquals('#', com.bibliotecayt.data.azLetters("last").last())
    @Test fun punctuationSortsByFirstLetter() {
        val names = listOf("99", "Zeta", "¿Hola?").sortedWith { a, b -> com.bibliotecayt.data.nameCompare(a, b, "last") }
        assertEquals(listOf("¿Hola?", "Zeta", "99"), names)
    }
}

class ChunkLengthTest {
    @Test fun totalFromRangeOrUrl() {
        assertEquals(1234L, com.bibliotecayt.data.totalLength("bytes 0-99/1234", null))
        assertEquals(50L, com.bibliotecayt.data.totalLength("bytes 0-99/*", "50"))
        assertEquals(-1L, com.bibliotecayt.data.totalLength(null, null))
    }
}
