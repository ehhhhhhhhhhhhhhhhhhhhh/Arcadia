package com.bibliotecayt.data

/*
 * Guardado automático de álbumes (parte pura). Un álbum "guardado" NO es lo mismo que un álbum favorito (corazón del álbum)
 * ni que uno apenas escuchado: es una marca propia que lo mantiene en tu lista de álbumes.
 */

object AlbumSaveMode {
    const val SONG_LIKE = "songLike"      // por defecto: al darle ♥ a una canción se guarda su álbum
    const val ALBUM_LIKE = "albumLike"     // solo al darle ♥ al álbum
    const val ON_PLAY = "onPlay"           // al reproducir una canción del álbum (como se hacía antes)
    const val OFF = "off"                  // nunca solo
    fun valid(m: String) = m == SONG_LIKE || m == ALBUM_LIKE || m == ON_PLAY || m == OFF
}

enum class SaveTrigger { SONG_LIKED, ALBUM_LIKED, SONG_PLAYED }

const val REASON_MANUAL = "manual"
const val REASON_SONG_LIKE = "songLike"
const val REASON_ALBUM_LIKE = "albumLike"
const val REASON_PLAY = "onPlay"

data class SavedAlbum(val key: String, val name: String, val artist: String, val thumb: String?, val reason: String, val savedAt: Long)

fun shouldAutoSave(mode: String, t: SaveTrigger): Boolean = when (mode) {
    AlbumSaveMode.SONG_LIKE -> t == SaveTrigger.SONG_LIKED
    AlbumSaveMode.ALBUM_LIKE -> t == SaveTrigger.ALBUM_LIKED
    AlbumSaveMode.ON_PLAY -> t == SaveTrigger.SONG_PLAYED
    else -> false
}

fun reasonFor(t: SaveTrigger): String = when (t) {
    SaveTrigger.SONG_LIKED -> REASON_SONG_LIKE
    SaveTrigger.ALBUM_LIKED -> REASON_ALBUM_LIKE
    SaveTrigger.SONG_PLAYED -> REASON_PLAY
}

/** Sin duplicados: si ya estaba guardado se conserva; solo un guardado manual reemplaza al automático (así nunca se quita solo). */
fun mergeSaved(existing: SavedAlbum?, new: SavedAlbum): SavedAlbum = when {
    existing == null -> new
    existing.reason != REASON_MANUAL && new.reason == REASON_MANUAL -> existing.copy(reason = REASON_MANUAL)
    else -> existing
}

/** Al quitar el ♥ de una canción: el álbum se des-guarda solo si se había guardado por ese motivo y no queda nada que lo sostenga. */
fun shouldUnsaveAfterSongUnlike(saved: SavedAlbum?, otherLikedSongsInAlbum: Int, albumIsFavorite: Boolean): Boolean =
    saved != null && saved.reason == REASON_SONG_LIKE && otherLikedSongsInAlbum == 0 && !albumIsFavorite

/** Al quitar el ♥ del álbum: se des-guarda solo si se guardó por el ♥ del álbum y no le quedan canciones con ♥. */
fun shouldUnsaveAfterAlbumUnlike(saved: SavedAlbum?, likedSongsInAlbum: Int): Boolean =
    saved != null && saved.reason == REASON_ALBUM_LIKE && likedSongsInAlbum == 0

private fun clean(s: String) = s.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ')

fun encodeSaved(m: Collection<SavedAlbum>): String =
    m.joinToString("\n") { listOf(it.key, clean(it.name), clean(it.artist), clean(it.thumb ?: ""), it.reason, it.savedAt).joinToString("\t") }

fun decodeSaved(s: String): Map<String, SavedAlbum> {
    val out = LinkedHashMap<String, SavedAlbum>()
    for (line in s.lines()) {
        val p = line.split('\t')
        if (p.size < 6 || p[0].isBlank()) continue
        out[p[0]] = SavedAlbum(p[0], p[1], p[2], p[3].ifBlank { null }, p[4], p[5].toLongOrNull() ?: 0L)
    }
    return out
}
