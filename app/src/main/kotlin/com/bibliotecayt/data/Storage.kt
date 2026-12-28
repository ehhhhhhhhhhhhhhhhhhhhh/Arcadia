package com.bibliotecayt.data

import com.bibliotecayt.App
import com.bibliotecayt.player.MediaCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Lo que se puede limpiar, calculado sin borrar nada. */
class StorageReport(
    val tmpBytes: Long,
    val streamCacheBytes: Long,
    val orphanThumbs: List<FileEntry>,
    val orphanMedia: List<FileEntry>
)

/** Descargas sin uso hace mucho (ver [staleDownloads]); las favoritas no entran. */
suspend fun staleTracks(): List<Track> = withContext(Dispatchers.IO) {
    val dao = App.db.dao()
    val played = dao.playedOnce().associate { it.videoId to it.lastAt }
    val favs = dao.songsOnce().filter { it.playlistId == FAV_ID }.map { it.videoId }.toSet()
    val tracks = dao.musicOnce().filter { it.videoId.isNotBlank() }
    val stale = staleDownloads(tracks.map { StaleCand(it.videoId, it.sizeBytes, lastUsedAt(it.addedAt, played[it.videoId])) }, System.currentTimeMillis(), STALE_DAYS, favs)
    val byId = tracks.associateBy { it.videoId }
    stale.mapNotNull { byId[it.videoId] }
}

/** Limpieza de espacio. Primero se mide ([scan]) y se muestra; solo se borra lo que el usuario tilda ([clean]). */
object Storage {
    suspend fun scan(): StorageReport = withContext(Dispatchers.IO) {
        val dao = App.db.dao()
        val root = App.mediaRoot()
        val tmp = File(root, ".tmp").walkTopDown().filter { it.isFile }.sumOf { it.length() }
        val tracks = dao.allTracksOnce()
        val thumbs = File(App.instance.filesDir, "thumbs").listFiles()?.filter { it.isFile }?.map { FileEntry(it.absolutePath, it.length()) } ?: emptyList()
        val usedThumbs = tracks.mapNotNull { it.thumbPath }.toSet() + tracks.mapNotNull { it.thumbOrig }.toSet()
        val media = listOf("Musica", "Videos").flatMap { d ->
            File(root, d).walkTopDown().filter { it.isFile && isMediaFile(it.name) }.map { FileEntry(it.absolutePath, it.length()) }.toList()
        }
        StorageReport(tmp, MediaCache.usedBytes(), findOrphans(thumbs, usedThumbs), findOrphans(media, tracks.map { it.filePath }.toSet()))
    }

    /** Borra lo elegido; devuelve cuántos bytes se liberaron (aproximado). */
    suspend fun clean(r: StorageReport, tmp: Boolean, cache: Boolean, thumbs: Boolean, media: Boolean): Long = withContext(Dispatchers.IO) {
        var freed = 0L
        if (tmp) { freed += r.tmpBytes; File(App.mediaRoot(), ".tmp").deleteRecursively() }
        if (cache) { freed += r.streamCacheBytes; runCatching { MediaCache.clear() } }
        if (thumbs) r.orphanThumbs.forEach { if (runCatching { File(it.path).delete() }.getOrDefault(false)) freed += it.size }
        if (media) r.orphanMedia.forEach { if (runCatching { File(it.path).delete() }.getOrDefault(false)) freed += it.size }
        freed
    }
}
