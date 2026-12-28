package com.bibliotecayt.data

import com.bibliotecayt.App

fun thumbFor(vid: String, thumb: String?): String =
    thumb?.takeIf { it.isNotBlank() } ?: if (vid.startsWith("loc_") || vid.startsWith("trk_")) "" else "https://i.ytimg.com/vi/$vid/hqdefault.jpg"

fun Remote.toSong(pid: Long = 0): PlaylistSong =
    PlaylistSong(pid, id, title, artist, album, thumb.ifBlank { null }, durationSec, 0, System.currentTimeMillis())

fun PlaylistSong.toRemote(): Remote = Remote(videoId, title, artist, album, durationSec, thumbFor(videoId, thumb))

fun Track.toRemote(): Remote = Remote(trackKey(this), title, artist, album, durationSec, thumbFor(trackKey(this), thumbPath?.let { "file://$it" }))

fun Track.toSong(pid: Long = 0): PlaylistSong =
    PlaylistSong(pid, trackKey(this), title, artist, album, thumbPath?.let { "file://$it" }, durationSec, 0, System.currentTimeMillis())

/** Operaciones sobre listas de reproducción (las canciones pueden estar en la nube o descargadas). */
object Playlists {
    private val dao get() = App.db.dao()

    suspend fun ensureFavorites() {
        dao.insertPlaylistIgnore(Playlist(id = FAV_ID, name = "Favoritas", createdAt = 0L, sortPos = -1L))
    }

    suspend fun addSongs(pid: Long, songs: List<PlaylistSong>) {
        val base = (dao.maxPos(pid) ?: 0L) + 1
        val now = System.currentTimeMillis()
        songs.forEachIndexed { i, s -> dao.addSong(s.copy(playlistId = pid, pos = base + i, addedAt = if (s.addedAt > 0) s.addedAt else now)) }
    }

    /** ♥: agrega o quita de Favoritas. */
    suspend fun toggleLike(r: Remote) {
        if (r.id in Store.likedIds.value) { dao.removeSong(FAV_ID, r.id); SavedAlbums.onSongUnliked(r.album, r.artist, r.id) }
        else { Feedback.pop(Feedback.Kind.HEART); addSongs(FAV_ID, listOf(r.toSong())); AlbumAuto.onSaved(r.album, r.artist); SavedAlbums.trigger(SaveTrigger.SONG_LIKED, r.album, r.artist, r.thumb) }
    }

    suspend fun reorderSongs(pid: Long, vids: List<String>) {
        vids.forEachIndexed { i, v -> dao.setSongPos(pid, v, i.toLong()) }
    }

    suspend fun reorderPlaylists(ids: List<Long>) {
        ids.forEachIndexed { i, id -> dao.setPlaylistPos(id, i.toLong() + 1) }
    }

    suspend fun create(name: String): Long = dao.insertPlaylist(Playlist(name = name))

    suspend fun duplicate(pl: Playlist, songs: List<PlaylistSong>) {
        val id = dao.insertPlaylist(Playlist(name = pl.name + " (copia)"))
        addSongs(id, songs)
    }

    /** Elimina la lista (con aviso para deshacer: vuelve con el mismo orden y las mismas canciones). */
    suspend fun delete(id: Long, undo: Boolean = true) {
        val pl = if (undo) dao.playlistsOnce().firstOrNull { it.id == id } else null
        val songs = if (pl != null) dao.songsOnce().filter { it.playlistId == id } else emptyList()
        dao.clearPlaylist(id)
        dao.deletePlaylist(id)
        if (pl != null) Undo.offer("Se eliminó la lista «${pl.name}»") {
            dao.insertPlaylistIgnore(pl)
            songs.forEach { dao.addSong(it) }
        }
    }

    /** Saca canciones de UNA lista (no borra archivos ni las saca de otras listas). Deja un aviso para deshacer. */
    suspend fun removeFrom(pid: Long, vids: Collection<String>, undo: Boolean = true) {
        val set = vids.toSet()
        val gone = if (undo && set.isNotEmpty()) dao.songsOnce().filter { it.playlistId == pid && it.videoId in set } else emptyList()
        vids.toList().chunked(500).forEach { dao.removeSongs(pid, it) }
        if (gone.isNotEmpty()) {
            val name = dao.playlistsOnce().firstOrNull { it.id == pid }?.name?.takeIf { pid != FAV_ID } ?: if (pid == FAV_ID) "Favoritas" else null
            Undo.offer(removedSongsMessage(gone.size, name)) { gone.forEach { dao.addSong(it) } }
        }
    }

    /** Descarga solo las canciones que todavía no están en el celular. */
    fun downloadMissing(songs: List<PlaylistSong>) {
        val saved = Saved.ids.value
        val missing = songs.filter { it.videoId !in saved && it.videoId.length == 11 }
        if (missing.isEmpty()) { toast("Todo está descargado"); return }
        missing.forEach { Saver.save(it.toRemote(), quiet = true) }
        toast("Descargando ${missing.size} canciones…")
    }

    fun downloadMissingSongs(songs: List<LibSong>) {
        val saved = Saved.ids.value
        val missing = songs.filter { !it.downloaded && it.videoId !in saved && it.videoId.length == 11 }
        if (missing.isEmpty()) { toast("Todo está descargado"); return }
        missing.forEach { Saver.save(it.toRemote(), quiet = true) }
        toast("Descargando ${missing.size} canciones…")
    }
}
