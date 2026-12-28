package com.bibliotecayt.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadLogicTest {
    @Test fun emptyAndTinyFilesAreRejected() {
        assertFalse(validateDownload(0, null, 200).ok)
        assertFalse(validateDownload(1_000, 200.0, 200).ok)
    }

    @Test fun truncatedFileIsRejected() {
        val v = validateDownload(3_000_000, 40.0, 200)
        assertFalse(v.ok); assertTrue(v.reason.contains("cortado"))
    }

    @Test fun normalFileIsAccepted() {
        assertTrue(validateDownload(4_000_000, 199.4, 200).ok)
        assertTrue(validateDownload(4_000_000, 190.0, 200).ok)        // pequeña diferencia de duración
        assertTrue(validateDownload(4_000_000, 215.0, 200).ok)
    }

    @Test fun wrongVideoIsFlagged() {
        assertFalse(validateDownload(9_000_000, 900.0, 200).ok)
    }

    @Test fun unknownExpectedDurationOnlyChecksBasics() {
        assertTrue(validateDownload(2_000_000, 123.0, 0).ok)
        assertFalse(validateDownload(2_000_000, 0.4, 0).ok)
    }

    @Test fun unreadableDurationAcceptedOnlyIfBigEnough() {
        assertTrue(validateDownload(3_000_000, null, 200).ok)
        assertFalse(validateDownload(20_000, null, 200).ok)
    }

    @Test fun permanentErrorsAreNotRetried() {
        assertFalse(isRetryable("ERROR: Video unavailable"))
        assertFalse(isRetryable("ERROR: Private video. Sign in if you've been granted access"))
        assertFalse(isRetryable("\"Solo WiFi\" está activado y no hay WiFi"))
        assertFalse(isRetryable("ENOSPC: No space left on device"))
        assertFalse(isRetryable("This video is not available in your country"))
    }

    @Test fun networkErrorsAreRetried() {
        assertTrue(isRetryable("Unable to download webpage: <urlopen error timed out>"))
        assertTrue(isRetryable("HTTP Error 503"))
        assertTrue(isRetryable("Quedó cortado: dura 40 s y se esperaban 200 s"))
        assertTrue(isRetryable(null))
        assertTrue(isRetryable(""))
    }

    @Test fun backoffGrowsAndIsCapped() {
        assertEquals(5_000L, backoffMs(1, true))
        assertEquals(15_000L, backoffMs(2, true))
        assertEquals(45_000L, backoffMs(3, true))
        assertEquals(60_000L, backoffMs(4, true))
        assertEquals(60_000L, backoffMs(20, true))
        assertEquals(1_000L, backoffMs(3, false))
        assertEquals(5_000L, backoffMs(0, true))
    }

    @Test fun errorSummaryIsShortAndReadable() {
        assertEquals("Sign in to confirm your age", downloadErrorSummary("x\nERROR: [youtube] dQw4w9WgXcQ: Sign in to confirm your age"))
        assertEquals("motivo desconocido", downloadErrorSummary(null))
        assertEquals("motivo desconocido", downloadErrorSummary("  \n "))
        assertTrue(downloadErrorSummary("ERROR: " + "a".repeat(300)).length <= 90)
    }

    @Test fun fastDownloadOnlyForOriginalAudio() {
        assertTrue(useFastDownload(true, false, "m4a", true))
        assertFalse(useFastDownload(false, false, "m4a", true))      // el usuario la apagó
        assertFalse(useFastDownload(true, true, "m4a", true))        // video: hay que unir pistas
        assertFalse(useFastDownload(true, false, "mp3", true))       // convertir necesita ffmpeg
        assertFalse(useFastDownload(true, false, "opus", true))
        assertFalse(useFastDownload(true, false, "m4a", false))      // sin id de video válido no hay fuente directa
    }

    @Test fun veryShortVideosAreNotRejectedByFixedThresholds() {
        assertTrue(validateDownload(20_000, null, 4).ok)            // 4 s, duración ilegible, ~20 KB: antes «No se pudo leer el archivo»
        assertTrue(validateDownload(12_000, 0.6, 1).ok)             // clip de 1 s: antes «no tiene audio»
        assertTrue(validateDownload(3_000, 2.0, 2).ok)              // 2 s de audio liviano: antes «vacío o incompleto»
        assertFalse(validateDownload(900, null, 3).ok)              // un archivo realmente vacío sigue rechazándose
        assertFalse(validateDownload(12_000, 0.6, 30).ok)           // en uno largo, 0,6 s sí es un error
        assertFalse(validateDownload(5_000, null, 0).ok)            // sin duración esperada rigen los umbrales de siempre
    }
}
