package com.bibliotecayt

import com.bibliotecayt.data.AudioError
import com.bibliotecayt.data.ErrorSignals
import com.bibliotecayt.data.ProbeVerdict
import com.bibliotecayt.data.Strategy
import com.bibliotecayt.data.classifyAudioError
import com.bibliotecayt.data.isDirectAudioUrl
import com.bibliotecayt.data.looksLikeNonMedia
import com.bibliotecayt.data.probeVerdict
import com.bibliotecayt.data.ytdlpOptionsFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** El caso del diagnóstico: «La URL de audio respondió HTTP 206» + «formato incompatible» en bucle. */
class PlaybackReliabilityTest {
    @Test fun playlistsAreNotAudio() {
        assertEquals(ProbeVerdict.BAD, probeVerdict(206, "application/vnd.apple.mpegurl", false))
        assertEquals(ProbeVerdict.BAD, probeVerdict(200, "audio/mpegurl", false))
        assertEquals(ProbeVerdict.BAD, probeVerdict(206, "application/dash+xml", false))
        assertEquals(ProbeVerdict.GOOD, probeVerdict(206, "audio/webm", false))
        assertEquals(ProbeVerdict.GOOD, probeVerdict(206, "video/mp4", false))
        assertFalse(isDirectAudioUrl("https://manifest.googlevideo.com/api/manifest/hls_playlist/expire/1/itag/234/playlist/index.m3u8"))
        assertFalse(isDirectAudioUrl("https://x.googlevideo.com/live/a.mpd?x=1"))
        assertTrue(isDirectAudioUrl("https://rr1---sn-x.googlevideo.com/videoplayback?expire=1&itag=140&mime=audio%2Fmp4"))
    }

    @Test fun onlyDirectFormatsAreRequested() {
        for (q in listOf("low", "normal", "best")) for (s in listOf(Strategy.YTDLP, Strategy.YTDLP_ALT, Strategy.YTDLP_COMPAT)) {
            val f = ytdlpOptionsFor(s, q, "/c").first { it.first == "-f" }.second!!
            assertTrue(f.split('/').all { "[protocol^=http][protocol!*=dash]" in it })
        }
    }

    @Test fun poisonedCacheIsRecognised() {
        assertTrue(looksLikeNonMedia("#EXTM3U\n#EXT-X-VERSION:3".toByteArray()))
        assertTrue(looksLikeNonMedia("<?xml version=\"1.0\"?><MPD".toByteArray()))
        assertTrue(looksLikeNonMedia("\n<!DOCTYPE html>".toByteArray()))
        assertFalse(looksLikeNonMedia(byteArrayOf(0, 0, 0, 0x1c, 'f'.code.toByte(), 't'.code.toByte(), 'y'.code.toByte(), 'p'.code.toByte())))
        assertFalse(looksLikeNonMedia(byteArrayOf(0x1A, 0x45, 0xDF.toByte(), 0xA3.toByte())))
        assertFalse(looksLikeNonMedia(ByteArray(0)))
    }

    @Test fun notAudioAsksForAnotherLink() {
        assertEquals(AudioError.URL_EXPIRED, classifyAudioError(ErrorSignals(message = "La URL de audio no es audio (text/html)", playerCodeName = "ERROR_CODE_IO_UNSPECIFIED")))
    }
}
