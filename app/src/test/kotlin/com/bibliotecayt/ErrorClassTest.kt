package com.bibliotecayt.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ErrorClassTest {
    private fun c(http: Int? = null, code: String? = null, msg: String? = null, search: Boolean = false, ext: Boolean = false, cache: Boolean = false) =
        classifyAudioError(ErrorSignals(http, code, msg, search, ext, cache))

    @Test fun httpCodesMapToTheRightRecovery() {
        assertEquals(AudioError.URL_EXPIRED, c(http = 403))
        assertEquals(AudioError.URL_EXPIRED, c(http = 410))
        assertEquals(AudioError.URL_EXPIRED, c(http = 416))
        assertEquals(AudioError.AUTH, c(http = 401))
        assertEquals(AudioError.TIMEOUT, c(http = 408))
        assertEquals(AudioError.HTTP, c(http = 503))
        assertEquals(AudioError.HTTP, c(http = 429))
    }

    @Test fun extractionFailuresAreToldApart() {
        assertEquals(AudioError.BOT_WALL, c(msg = "Sign in to confirm you're not a bot", ext = true))
        assertEquals(AudioError.AUTH, c(msg = "ERROR: Private video. Sign in if you've been granted access", ext = true))
        assertEquals(AudioError.NO_FORMATS, c(msg = "Requested format is not available", ext = true))
        assertEquals(AudioError.TIMEOUT, c(msg = "yt-dlp timed out", ext = true))
        assertEquals(AudioError.NETWORK, c(msg = "Unable to resolve host", ext = true))
        assertEquals(AudioError.EXTRACT, c(msg = "algo raro", ext = true))
    }

    @Test fun searchAndCacheFailuresAreSeparate() {
        assertEquals(AudioError.SEARCH, c(msg = "falló", search = true))
        assertEquals(AudioError.CACHE, c(cache = true))
        assertEquals(AudioError.CACHE, c(code = "ERROR_CODE_PARSING_CONTAINER_MALFORMED"))
    }

    @Test fun noConnectionIsAlwaysANetworkError() {
        // el error real de 12:26: el reproductor lo reportó como «lectura» (IO_UNSPECIFIED) pero la causa era la red
        assertEquals(AudioError.NETWORK, c(code = "ERROR_CODE_IO_UNSPECIFIED", msg = "Sin conexión: no se puede obtener el audio"))
        assertEquals(AudioError.NETWORK, c(msg = "java.net.UnknownHostException: Unable to resolve host \"x\""))
    }

    @Test fun playerCodesMap() {
        assertEquals(AudioError.NETWORK, c(code = "ERROR_CODE_IO_NETWORK_CONNECTION_FAILED"))
        assertEquals(AudioError.INCOMPATIBLE, c(code = "ERROR_CODE_DECODING_FORMAT_UNSUPPORTED"))
        assertEquals(AudioError.PLAYER_INIT, c(code = "ERROR_CODE_AUDIO_TRACK_INIT_FAILED"))
        assertEquals(AudioError.READ, c(code = "ERROR_CODE_IO_UNSPECIFIED"))
        assertEquals(AudioError.OTHER, c(code = "ERROR_CODE_ALGO_NUEVO"))
    }

    @Test fun recoveryHelpers() {
        assertTrue(AudioError.URL_EXPIRED.needsNewUrl())
        assertTrue(AudioError.INCOMPATIBLE.needsOtherFormat())
        assertTrue(AudioError.CACHE.purgesSongCache())
        assertFalse(AudioError.NETWORK.purgesSongCache())
        assertTrue(AudioError.NETWORK.isTransient())
        assertFalse(AudioError.AUTH.isTransient()); assertFalse(AudioError.BOT_WALL.isTransient())
        assertEquals(FailKind.BLOCKED, AudioError.BOT_WALL.toFailKind()); assertEquals(FailKind.RESTRICTED, AudioError.AUTH.toFailKind())
    }

    @Test fun everyErrorHasAKindAndALabel() {
        for (e in AudioError.values()) { e.toFailKind(); assertTrue(e.label.isNotBlank()) }
    }
}
