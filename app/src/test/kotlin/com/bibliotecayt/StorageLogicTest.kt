package com.bibliotecayt.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StorageLogicTest {
    @Test fun orphansAreFilesNotReferenced() {
        val files = listOf(FileEntry("/a/1.m4a", 10), FileEntry("/a/2.m4a", 20), FileEntry("/a/3.mp3", 30))
        val o = findOrphans(files, setOf("/a/1.m4a", "/a/3.mp3"))
        assertEquals(listOf("/a/2.m4a"), o.map { it.path })
        assertEquals(20L, totalSize(o))
        assertTrue(findOrphans(files, files.map { it.path }.toSet()).isEmpty())
        assertEquals(3, findOrphans(files, emptySet()).size)
    }

    @Test fun mediaFilesByExtension() {
        assertTrue(isMediaFile("a.M4A")); assertTrue(isMediaFile("x.y.mp3"))
        assertFalse(isMediaFile("info.json")); assertFalse(isMediaFile("sinextension"))
    }
}
