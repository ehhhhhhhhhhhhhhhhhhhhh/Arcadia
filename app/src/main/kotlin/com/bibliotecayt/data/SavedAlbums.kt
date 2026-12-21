package com.bibliotecayt.data

import android.content.Context
import com.bibliotecayt.App
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Álbumes guardados (distintos de los favoritos y de los apenas escuchados). Se guardan solos según el ajuste
 * "Guardar álbumes automáticamente" (ver AlbumSaveLogic.kt) o a mano. No duplica nada y no toca canciones, ♥, historial ni descargas.
 */
object SavedAlbums {
    private val sp by lazy { App.instance.getSharedPreferences("saved_albums", Context.MODE_PRIVATE) }
    private val state by lazy { MutableStateFlow(decodeSaved(sp.getString("v", "") ?: "")) }
    val all: StateFlow<Map<String, SavedAlbum>> get() = state

    @Synchronized private fun put(m: Map<String, SavedAlbum>) {
        state.value = m
        sp.edit().putString("v", encodeSaved(m.values)).apply()
    }

    @Synchronized fun save(name: String, artist: String, thumb: String?, reason: String) {
        val n = name.trim()
        if (n.isEmpty()) return
        val key = albumKeyOf(artist, n)
        val cur = state.value
        val merged = mergeSaved(cur[key], SavedAlbum(key, n, artist, thumb, reason, System.currentTimeMillis()))
        if (merged != cur[key]) put(cur + (key to merged))
    }

    @Synchronized fun unsave(key: String) { if (key in state.value) put(state.value - key) }

    /** Algo pasó (♥ a una canción, ♥ al álbum o se reprodujo una canción): se guarda el álbum si el ajuste lo pide. */
    fun trigger(t: SaveTrigger, album: String?, artist: String, thumb: String?) {
        if (album.isNullOrBlank() || !shouldAutoSave(App.settings.albumSaveMode, t)) return
        save(album, artist, thumb, reasonFor(t))
    }

    private fun favSongsOf(key: String, except: String?): Int =
        (Store.playlistSongs.value[FAV_ID] ?: emptyList()).count {
            it.videoId != except && !it.album.isNullOrBlank() && albumKeyOf(it.artist, it.album) == key
        }

    private fun isFav(key: String): Boolean = albumFavState(Catalog.favAlbumKeys.value, null, setOf(key), Catalog.albumLinks.value)

    /** Se le quitó el ♥ a una canción: el álbum solo se des-guarda si nada más lo sostiene. */
    fun onSongUnliked(album: String?, artist: String, videoId: String) {
        if (album.isNullOrBlank()) return
        val key = albumKeyOf(artist, album)
        if (shouldUnsaveAfterSongUnlike(state.value[key], favSongsOf(key, videoId), isFav(key))) unsave(key)
    }

    /** Se le quitó el ♥ al álbum. */
    fun onAlbumUnliked(album: String, artist: String) {
        val key = albumKeyOf(artist, album)
        if (shouldUnsaveAfterAlbumUnlike(state.value[key], favSongsOf(key, null))) unsave(key)
    }

    /** Una sola vez al actualizar: los álbumes de tus canciones con ♥ pasan a estar guardados (modo por defecto). */
    fun migrateOnce() {
        if (sp.getBoolean("migrated", false)) return
        val likes = Store.playlistSongs.value[FAV_ID] ?: return        // todavía cargando: se intenta en la próxima apertura
        if (App.settings.albumSaveMode == AlbumSaveMode.SONG_LIKE) {
            likes.filter { !it.album.isNullOrBlank() }.forEach { save(it.album ?: return@forEach, it.artist, it.thumb, REASON_SONG_LIKE) }
        }
        sp.edit().putBoolean("migrated", true).apply()
    }
}
