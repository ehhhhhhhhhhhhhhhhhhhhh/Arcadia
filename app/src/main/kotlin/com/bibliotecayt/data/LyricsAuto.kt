package com.bibliotecayt.data

import com.bibliotecayt.App
import com.bibliotecayt.player.PlayerController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Búsqueda automática de letras: se dispara al cambiar de canción (no hace falta abrir la tarjeta ni tocar «Buscar letra»).
 * Antes la opción existía en Ajustes pero ningún código la leía. Respeta la regla de red de «Letras» y no insiste con
 * la misma canción (ver shouldAutoFetch).
 */
object LyricsAuto {
    private val tried = HashMap<String, Long>()
    @Volatile private var running = false

    /** [durationSec] 0 = todavía no se sabe: se espera a que el reproductor la conozca (hasta 6 s). */
    fun request(vid: String, title: String, artist: String, album: String?, durationSec: Long) {
        if (vid.isBlank() || title.isBlank()) return
        val now = System.currentTimeMillis()
        val last = synchronized(tried) { tried[vid] }
        if (!shouldAutoFetch(App.settings.lyricsAuto, false, NetPolicy.allowed(NetFeature.LYRICS), last, now)) return
        synchronized(tried) { tried[vid] = now; if (tried.size > 500) tried.clear() }
        App.scope.launch(Dispatchers.IO) {
            if (App.db.dao().lyricsOnce(vid) != null) return@launch          // ya la tiene (guardada o editada por el usuario)
            var dur = durationSec
            var waited = 0
            while (dur <= 0L && waited < 6000) { delay(500); waited += 500; dur = PlayerController.durationMs / 1000 }
            runCatching { Lyrics.fetchAndSave(LibSong(vid, title, artist, album, null, dur, null, 0L)) }
        }
    }
}
