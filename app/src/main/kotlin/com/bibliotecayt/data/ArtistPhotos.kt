package com.bibliotecayt.data

import android.content.Context
import com.bibliotecayt.App
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * Fotos REALES de artistas (las del perfil de YouTube Music), no la portada de un álbum.
 * Se guardan en el teléfono; se reutilizan las que ya bajó el perfil del artista (caché) y las de seguidos y favoritos.
 * Las que faltan se piden de a una, en segundo plano, solo si el ajuste de red de artistas lo permite.
 */
object ArtistPhotos {
    private val sp by lazy { App.instance.getSharedPreferences("artist_photos", Context.MODE_PRIVATE) }
    private val _all by lazy { MutableStateFlow(decodeArtistPhotos(sp.getString("v", "") ?: "")) }
    val all: StateFlow<Map<String, String>> get() = _all

    private val asked = HashSet<String>()
    private val gate = Semaphore(1)
    @Volatile private var seeded = false

    @Synchronized private fun put(key: String, url: String) {
        if (_all.value[key] == url) return
        val next = LinkedHashMap(_all.value).also { it[key] = url }
        _all.value = next
        sp.edit().putString("v", encodeArtistPhotos(next)).apply()
    }

    /** Copia a este almacén las fotos que la base ya tenía (perfiles abiertos y seguidos). Una vez por sesión. */
    fun seed() {
        if (seeded) return
        seeded = true
        App.scope.launch(Dispatchers.IO) {
            try {
                val dao = App.db.dao()
                dao.artistThumbs().forEach { t -> t.thumb?.takeIf { it.startsWith("http") }?.let { put(t.ref, it) } }
                dao.followedOnce().forEach { f -> f.thumb?.takeIf { it.startsWith("http") }?.let { put(f.ref, it) } }
            } catch (_: Exception) { }
        }
    }

    /** Pide la foto de [name] si no la tenemos. Seguro de llamar muchas veces (una consulta por artista y sesión). */
    fun request(name: String) {
        val key = norm(name)
        if (key.isBlank() || _all.value.containsKey(key)) return
        synchronized(asked) { if (!asked.add(key)) return }
        if (!NetPolicy.allowed(NetFeature.ARTISTS)) { synchronized(asked) { asked.remove(key) }; return }
        App.scope.launch(Dispatchers.IO) {
            gate.withPermit {
                if (_all.value.containsKey(key)) return@withPermit
                try {
                    val hits = InnerTube.searchArtists(name).map { PhotoCandidate(it.name, it.thumb) }
                    pickArtistPhoto(name, hits)?.let { put(key, it) }
                } catch (_: Exception) { }
                delay(350)   // sin ráfagas: una consulta cada tanto
            }
        }
    }
}
