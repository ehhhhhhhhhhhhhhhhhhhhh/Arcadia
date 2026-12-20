package com.bibliotecayt.data

/**
 * Una canción de TU biblioteca, esté descargada o solo guardada en alguna lista.
 * [track] != null significa que el archivo está en el celular (check azul).
 */
data class LibSong(
    val videoId: String,
    val title: String,
    val artist: String,
    val album: String?,
    val thumb: String?,          // modelo para Coil: "file:///..." o "https://..."; null si no hay
    val durationSec: Long,
    val track: Track?,
    val addedAt: Long,
    val year: Int = 0,
    val genre: String? = null
) {
    val downloaded: Boolean get() = track != null
}

/** Para reproducir / agregar a la cola: si está descargada, el reproductor usa el archivo local. */
fun LibSong.toRemote(): Remote = Remote(videoId, title, artist, album, durationSec, thumbFor(videoId, thumb))

fun LibSong.toPlaylistSong(pid: Long = 0): PlaylistSong =
    PlaylistSong(pid, videoId, title, artist, album, thumb, durationSec, 0, System.currentTimeMillis())

/** Vista de la canción para la lógica de álbumes (orden real, unir con el álbum de YouTube Music). */
fun LibSong.toRef(): LocalSongRef = LocalSongRef(
    key = videoId, videoId = videoId.takeIf { it.length == 11 } ?: "", title = title, durationSec = durationSec,
    trackNo = track?.trackNo ?: 0, discNo = track?.discNo ?: 0, addedAt = addedAt
)

/**
 * Un álbum de la biblioteca. [coverOverride] sirve para álbumes sin canciones propias (favoritos que todavía no bajaste)
 * y [thumbOrig]-like cambios de portada elegidos por el usuario.
 */
data class Album(
    val key: String, val name: String, val artist: String, val raw: String, val songs: List<LibSong>,
    val coverOverride: String? = null, val favoriteOnly: Boolean = false
) {
    val cover: String? get() = coverOverride ?: songs.firstOrNull { it.thumb != null }?.thumb
    val seconds: Long get() = songs.sumOf { it.durationSec }
    val newest: Long get() = songs.maxOfOrNull { it.addedAt } ?: 0L
    val downloadedCount: Int get() = songs.count { it.downloaded }
    val allDownloaded: Boolean get() = songs.isNotEmpty() && downloadedCount == songs.size
}

data class ArtistItem(val key: String, val name: String, val songs: List<LibSong>) {
    val cover: String? get() = songs.firstOrNull { it.thumb != null }?.thumb
    val seconds: Long get() = songs.sumOf { it.durationSec }
    val albumCount: Int get() = songs.mapNotNull { it.album?.takeIf { a -> a.isNotBlank() } }.map { norm(it) }.distinct().size
}

/** Identificador estable de una canción descargada (las que no tienen videoId usan "trk_<id>"). */
fun trackKey(t: Track): String = t.videoId.ifBlank { "trk_" + t.id }

private fun thumbModel(path: String?): String? = path?.takeIf { it.isNotBlank() }?.let { "file://$it" }

/** Une lo descargado y lo guardado en listas en una sola lista sin repetidos (gana lo descargado). */
fun buildLibrary(tracks: List<Track>, listSongs: List<PlaylistSong>, kept: Map<String, KeptInfo> = emptyMap()): List<LibSong> {
    val out = LinkedHashMap<String, LibSong>()
    for (t in tracks.sortedByDescending { it.addedAt }) {
        if (t.isVideo) continue
        val key = trackKey(t)
        if (out.containsKey(key)) continue
        out[key] = LibSong(key, t.title, t.artist, t.album, thumbModel(t.thumbPath), t.durationSec, t,
            t.addedAt, t.year, t.genre)
    }
    val byVid = listSongs.groupBy { it.videoId }
    for ((vid, rows) in byVid) {
        if (vid.isBlank() || out.containsKey(vid)) continue
        val f = rows.first()
        val added = rows.maxOf { if (it.addedAt > 0) it.addedAt else if (it.pos > 1_000_000_000_000L) it.pos else 0L }
        val k = kept[vid]          // datos que se guardaron al eliminar el archivo (año, género…)
        out[vid] = LibSong(vid, f.title, f.artist, f.album, f.thumb?.takeIf { it.isNotBlank() }, f.durationSec, null, added,
            k?.year ?: 0, k?.genre?.takeIf { it.isNotBlank() })
    }
    return out.values.toList()
}

private val albumOrder = Comparator<LibSong> { a, b -> localOrderComparator.compare(a.toRef(), b.toRef()) }

fun buildAlbums(list: List<LibSong>, singles: Boolean): List<Album> {
    val groups = LinkedHashMap<String, MutableList<LibSong>>()
    for (s in list) {
        if (!singles && s.album.isNullOrBlank()) continue
        groups.getOrPut(albumKeyOf(s.artist, s.album ?: "")) { ArrayList() }.add(s)
    }
    return groups.map { (k, ts) ->
        val f = ts.first()
        Album(k, f.album?.takeIf { it.isNotBlank() } ?: "Sencillos", f.artist, f.album ?: "", ts.sortedWith(albumOrder))
    }
}

fun buildArtists(list: List<LibSong>): List<ArtistItem> =
    list.groupBy { norm(it.artist) }
        .filterKeys { it.isNotBlank() }
        .map { (k, ts) -> ArtistItem(k, ts.first().artist, ts) }
