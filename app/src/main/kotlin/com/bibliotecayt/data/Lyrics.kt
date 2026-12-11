package com.bibliotecayt.data

import com.bibliotecayt.App
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

/**
 * Letras de LRCLIB (gratis, sin clave). Solo se buscan cuando el usuario toca el botón de letra
 * (o "Buscar letra de todas las canciones" en Ajustes); después se pueden editar a mano.
 */
object Lyrics {
    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun get(url: String): String? =
        Net.getText(NetFeature.LYRICS, url, mapOf("User-Agent" to "Arcadia/6"))

    private fun JSONObject.toMap(): Map<String, Any?> {
        val m = HashMap<String, Any?>()
        for (k in keys()) m[k] = if (isNull(k)) null else get(k)
        return m
    }

    private fun search(query: String): List<LyricHit> {
        val txt = get("https://lrclib.net/api/search?$query") ?: return emptyList()
        val arr = JSONArray(txt)
        return lyricHitsFrom((0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.toMap() })
    }

    /** Busca la letra. Devuelve null si no hay (o no hay red). */
    suspend fun find(title: String, artist: String, album: String?, durationSec: Long): LyricHit? = withContext(Dispatchers.IO) {
        val t = cleanForLookup(title)
        val a = mainArtist(artist)
        try {
            // 1) coincidencia exacta por firma de la canción
            if (durationSec > 0) {
                val q = "track_name=${enc(t)}&artist_name=${enc(a)}&album_name=${enc(album ?: "")}&duration=$durationSec"
                get("https://lrclib.net/api/get?$q")?.let { txt ->
                    lyricHitsFrom(listOf(JSONObject(txt).toMap())).firstOrNull()
                        ?.takeIf { it.plain != null || it.synced != null || it.instrumental }?.let { return@withContext it }
                }
            }
            // 2) búsqueda por título y artista
            pickLyricHit(title, artist, durationSec, search("track_name=${enc(t)}&artist_name=${enc(a)}"))?.let { return@withContext it }
            // 3) búsqueda libre
            pickLyricHit(title, artist, durationSec, search("q=${enc("$a $t")}"))
        } catch (e: CancellationException) { throw e } catch (e: NetBlocked) { throw e } catch (e: Exception) { null }
    }

    fun plainOf(h: LyricHit): String =
        h.plain ?: h.synced?.let { lrcToPlain(parseLrc(it)) } ?: if (h.instrumental) "♪ Instrumental ♪" else ""

    suspend fun save(vid: String, plain: String, synced: String?, edited: Boolean) {
        App.db.dao().putLyrics(LyricsRow(vid, plain, synced, edited, System.currentTimeMillis()))
    }

    /** Busca y guarda la letra de una canción. true = la encontró. */
    suspend fun fetchAndSave(s: LibSong): Boolean {
        val h = find(s.title, s.artist, s.album, s.durationSec) ?: return false
        val plain = plainOf(h)
        if (plain.isBlank()) return false
        save(s.videoId, plain, h.synced, false)
        return true
    }

    /** Busca la letra de todas las canciones que todavía no tienen. [onProgress] = (hechas, total, encontradas). */
    suspend fun fetchAll(songs: List<LibSong>, onProgress: (Int, Int, Int) -> Unit): Int {
        val have = App.db.dao().lyricsIds().toSet()
        val todo = songs.filter { it.videoId !in have }
        var found = 0
        todo.forEachIndexed { i, s ->
            onProgress(i, todo.size, found)
            if (fetchAndSave(s)) found++
            delay(250)
        }
        onProgress(todo.size, todo.size, found)
        return found
    }
}
