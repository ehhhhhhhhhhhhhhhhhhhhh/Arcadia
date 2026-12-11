package com.bibliotecayt.data

import android.content.Context
import com.bibliotecayt.App
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Completa álbumes solo, en segundo plano y de a uno:
 *  - al guardar o descargar una canción con álbum ([onSaved], ajuste "Completar álbumes solos"),
 *  - al empezar a sonar una canción con álbum ([onPlay], ajuste "También al reproducir").
 * Cuida los datos y la batería: un solo pedido por vez con pausa entre uno y otro, nunca repite un álbum que ya está
 * guardado, no insiste con los que no encontró (reintenta a los 7 días) y se frena entero si el modo de consumo no
 * deja buscar. Completar un álbum solo guarda sus datos (no baja audio).
 */
object AlbumAuto {
    private val pending = LinkedHashMap<String, Pair<String, String>>()   // clave del álbum -> (nombre, artista)
    private var worker: Job? = null
    private val misses by lazy { App.instance.getSharedPreferences("albummiss", Context.MODE_PRIVATE) }
    private const val MAX_PENDING = 40
    private const val PAUSE_MS = 2500L

    fun onSaved(album: String?, artist: String) { if (App.settings.albumAutoComplete) request(album, artist) }
    fun onPlay(album: String?, artist: String) { if (App.settings.albumAutoPlay) request(album, artist) }

    fun request(album: String?, artist: String) {
        val name = album?.trim()?.takeIf { it.isNotEmpty() } ?: return
        if (!NetPolicy.allowed(NetFeature.SEARCH)) return
        val ref = albumKeyOf(artist, name)
        if (!shouldCompleteAlbum(name, false, lastMiss(ref), System.currentTimeMillis())) return
        synchronized(pending) {
            if (pending.size >= MAX_PENDING || pending.containsKey(ref)) return
            pending[ref] = name to artist
            if (worker?.isActive != true) worker = App.scope.launch { run() }
        }
    }

    private fun take(): Pair<String, Pair<String, String>>? = synchronized(pending) {
        val e = pending.entries.firstOrNull() ?: return null
        pending.remove(e.key)
        e.key to e.value
    }

    private suspend fun run() {
        while (true) {
            val (ref, na) = take() ?: break
            val (name, artist) = na
            if (!NetPolicy.allowed(NetFeature.SEARCH)) { synchronized(pending) { pending.clear() }; break }
            try {
                if (Catalog.hasAlbumFor(name, artist)) continue
                if (Catalog.completeAlbum(name, artist) == null) markMiss(ref)
            } catch (e: CancellationException) { throw e }
            catch (e: NetBlocked) { synchronized(pending) { pending.clear() }; break }
            catch (e: Exception) { /* sin red: no se marca como "no existe", se vuelve a intentar la próxima vez */ }
            delay(PAUSE_MS)
        }
    }

    private fun lastMiss(ref: String): Long? = misses.getLong(ref, 0L).takeIf { it > 0L }
    private fun markMiss(ref: String) {
        val now = System.currentTimeMillis()
        misses.edit().apply {
            // se limpian las marcas viejas para que la lista no crezca sin fin
            misses.all.forEach { (k, v) -> if (v is Long && now - v > 30L * 24 * 3600_000L) remove(k) }
            putLong(ref, now)
        }.apply()
    }

    /** Resultado de completar todos los álbumes de la biblioteca a pedido. */
    data class BulkResult(val checked: Int, val completed: Int, val notFound: Int, val stoppedBy: String?)

    /**
     * "Completar la lista de canciones de todos mis álbumes": recorre la biblioteca y completa los que todavía no están.
     * Es a pedido (ignora las marcas de "no encontrado") y se puede cancelar. [onProgress] recibe (revisados, total).
     */
    suspend fun completeAll(onProgress: (Int, Int) -> Unit): BulkResult {
        val albums = Store.albums.value.orEmpty().filter { it.name.isNotBlank() && it.key.isNotBlank() }
        var done = 0; var ok = 0; var miss = 0
        for ((i, a) in albums.withIndex()) {
            onProgress(i, albums.size)
            if (Catalog.hasAlbumFor(a.name, a.artist)) continue
            try {
                if (!NetPolicy.allowed(NetFeature.SEARCH)) return BulkResult(done, ok, miss, "El modo de consumo no permite buscar ahora")
                done++
                if (Catalog.completeAlbum(a.name, a.artist) != null) ok++ else { miss++; markMiss(albumKeyOf(a.artist, a.name)) }
            } catch (e: CancellationException) { throw e }
            catch (e: NetBlocked) { return BulkResult(done, ok, miss, e.message ?: "Conexión no permitida") }
            catch (e: Exception) { miss++ }
            delay(PAUSE_MS)
        }
        onProgress(albums.size, albums.size)
        return BulkResult(done, ok, miss, null)
    }
}
