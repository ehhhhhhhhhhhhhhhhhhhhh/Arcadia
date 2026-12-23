package com.bibliotecayt

import com.bibliotecayt.data.*
import org.junit.Assert.*
import org.junit.Test

class ArtistPhotoLogicTest {
    private fun c(n: String, t: String) = PhotoCandidate(n, t)

    @Test fun picksTheSameArtistNotTheFirstHit() {
        val hits = listOf(c("Soda Stereo Tribute", "http://a"), c("Soda Stereo", "http://b"))
        assertEquals("http://b", pickArtistPhoto("Soda Stereo", hits))
    }

    @Test fun ignoresAccentsAndCase() {
        assertEquals("http://x", pickArtistPhoto("beyonce", listOf(c("Beyoncé", "http://x"))))
    }

    @Test fun noClearMatchMeansNoPhoto() {
        assertNull(pickArtistPhoto("Duki", listOf(c("Trueno", "http://t"), c("Bizarrap", "http://b"))))
        assertNull(pickArtistPhoto("Duki", emptyList()))
    }

    @Test fun hitsWithoutPhotoAreSkipped() {
        assertNull(pickArtistPhoto("Duki", listOf(c("Duki", ""))))
        assertEquals("http://2", pickArtistPhoto("Duki", listOf(c("Duki", ""), c("Duki", "http://2"))))
    }

    @Test fun storageRoundTripAndBrokenLines() {
        val m = linkedMapOf("duki" to "https://img/1", "a b" to "https://img/2")
        assertEquals(m, decodeArtistPhotos(encodeArtistPhotos(m)))
        assertEquals(mapOf("ok" to "https://x"), decodeArtistPhotos("roto\n\tfoo\nok\thttps://x\nmal\tnohttp"))
        assertTrue(decodeArtistPhotos("").isEmpty())
    }

    @Test fun initialAndSourceChoice() {
        assertEquals("D", artistInitial("  duki"))
        assertEquals("1", artistInitial("(1) 10cc"))
        assertEquals("♪", artistInitial("!!!"))
        assertEquals("https://b", realArtistPhoto(null, "", "file:///cover.jpg", "https://b"))
        assertNull(realArtistPhoto(null, "file:///album.jpg"))
    }
}
