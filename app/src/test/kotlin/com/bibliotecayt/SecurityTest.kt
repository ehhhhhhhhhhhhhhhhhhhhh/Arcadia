package com.bibliotecayt.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SecurityTest {

    @Test fun videoIds() {
        assertTrue(Security.isVideoId("dQw4w9WgXcQ"))
        assertTrue(Security.isVideoId("-_aB3dE5gH7"))
        assertFalse(Security.isVideoId("short"))
        assertFalse(Security.isVideoId("dQw4w9WgXcQ; rm -rf"))
        assertFalse(Security.isVideoId("dQw4w9WgXc "))
        assertFalse(Security.isVideoId(null))
    }

    @Test fun urlsAreCleanedOrRejected() {
        assertEquals("https://www.youtube.com/watch?v=dQw4w9WgXcQ", Security.cleanUrl("  https://www.youtube.com/watch?v=dQw4w9WgXcQ "))
        assertEquals("https://music.youtube.com/watch?v=x", Security.cleanUrl("http://music.youtube.com/watch?v=x"))
        assertNull(Security.cleanUrl(null))
        assertNull(Security.cleanUrl(""))
        assertNull(Security.cleanUrl("--exec=rm"))
        assertNull(Security.cleanUrl("-o /sdcard/x https://a.com"))
        assertNull(Security.cleanUrl("file:///etc/passwd"))
        assertNull(Security.cleanUrl("javascript:alert(1)"))
        assertNull(Security.cleanUrl("https://a.com/x y"))
        assertNull(Security.cleanUrl("https://a.com/x\nHost: evil"))
        assertNull(Security.cleanUrl("https://user:pass@a.com/x"))
        assertNull(Security.cleanUrl("https:///nohost"))
        assertNull(Security.cleanUrl("https://a.com/" + "x".repeat(3000)))
    }

    @Test fun isHttpsOnlyAcceptsSecureValidUrls() {
        assertTrue(Security.isHttps("https://lrclib.net/api/get?x=1"))
        assertFalse(Security.isHttps("http://lrclib.net/api/get"))
        assertFalse(Security.isHttps("https://a.com/ b"))
    }

    @Test fun fileNamesCannotEscapeOrBeReserved() {
        assertEquals("ACDC", Security.fileName("AC/DC"))
        assertFalse(Security.fileName("../../etc/passwd").contains('/'))
        assertFalse(Security.fileName("..\\..\\windows").contains('\\'))
        assertEquals("Desconocido", Security.fileName("..."))
        assertEquals("Desconocido", Security.fileName("   "))
        assertEquals("_CON", Security.fileName("CON"))
        assertEquals("a b", Security.fileName("a\u0000 \t b"))
        assertEquals(80, Security.fileName("x".repeat(200)).length)
        assertEquals("Tema ¿Qué pasa", Security.fileName("Tema ¿Qué pasa?"))
        assertEquals("nombre", Security.fileName("nombre. . "))
    }

    @Test fun insideChecksResolveDotDot() {
        val root = File(System.getProperty("java.io.tmpdir"), "arcadia_sec_root").apply { mkdirs() }
        assertTrue(Security.isInside(root, File(root, "a/b.mp3")))
        assertTrue(Security.isInside(root, root))
        assertFalse(Security.isInside(root, File(root, "../outside.mp3")))
        assertFalse(Security.isInside(root, File(root.path + "_hermano/x")))
    }

    @Test fun positionalsCannotLookLikeOptions() {
        assertTrue(Security.isSafePositional("abc"))
        assertFalse(Security.isSafePositional("-o"))
        assertFalse(Security.isSafePositional(""))
        assertFalse(Security.isSafePositional("a\nb"))
    }

    @Test fun sha256KnownVectors() {
        assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855", Security.sha256(ByteArray(0)))
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", Security.sha256("abc".toByteArray()))
        val f = File.createTempFile("arcadia", ".bin").apply { writeBytes("abc".toByteArray()); deleteOnExit() }
        assertEquals(Security.sha256("abc".toByteArray()), Security.sha256(f))
    }

    @Test fun sumsFileParsing() {
        val h1 = "a".repeat(64); val h2 = "B".repeat(64)
        val txt = "$h1  yt-dlp\n$h2 *yt-dlp.exe\nnot a hash  file\n${"c".repeat(63)}  short\n\n"
        val m = Security.parseSums(txt)
        assertEquals(h1, m["yt-dlp"]); assertEquals("b".repeat(64), m["yt-dlp.exe"]); assertEquals(2, m.size)
    }

    @Test fun hashComparison() {
        val h = Security.sha256("x".toByteArray())
        assertTrue(Security.sameHash(h, h.uppercase()))
        assertTrue(Security.sameHash(" $h\n", h))
        assertFalse(Security.sameHash(h, h.dropLast(1) + "0"))
        assertFalse(Security.sameHash(h, h.dropLast(1)))
        assertFalse(Security.sameHash("", ""))
    }

    @Test fun ytdlpVersions() {
        val a = Security.ytdlpVersion("2025.10.22")!!
        val b = Security.ytdlpVersion("2025.10.22.1")!!
        val c = Security.ytdlpVersion("2026.01.03")!!
        assertTrue(Security.versionCompare(a, b) < 0)
        assertTrue(Security.versionCompare(b, c) < 0)
        assertEquals(0, Security.versionCompare(a, Security.ytdlpVersion("2025.10.22")!!))
        assertNull(Security.ytdlpVersion("nightly"))
        assertNull(Security.ytdlpVersion(null))
        assertNull(Security.ytdlpVersion("v2025.1.1"))
    }
}
