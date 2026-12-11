package com.bibliotecayt.data

import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.bibliotecayt.App
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

/** Una canción de Spotify y lo que se encontró para ella en YouTube Music. */
class ImportRow(val item: ImportItem) {
    var cands by mutableStateOf<List<Candidate>>(emptyList())
    var chosen by mutableStateOf<Int?>(null)          // posición en [cands]; null = no importar esta
    var searched by mutableStateOf(false)
    var failed by mutableStateOf(false)               // la búsqueda no se pudo hacer (red): se puede reintentar
    val level: MatchLevel get() = cands.firstOrNull()?.let { levelOf(it.score) } ?: MatchLevel.NONE
}

enum class ImportStage { START, CHOOSE, SEARCHING, REVIEW }

/**
 * Importación de listas de Spotify. Solo se leen datos (título, artista…); el audio sale siempre de YouTube Music.
 * La sesión vive acá (no en la pantalla), así que cerrar el diálogo no pierde lo ya buscado.
 */
object SpotifyImport {
    var stage by mutableStateOf(ImportStage.START); private set
    var rows by mutableStateOf<List<ImportRow>>(emptyList()); private set
    var choices by mutableStateOf<List<ParsedImport>>(emptyList()); private set
    var name by mutableStateOf("")
    var message by mutableStateOf("")
    var done by mutableIntStateOf(0); private set
    var acceptDoubtful by mutableStateOf(false)
    var busy by mutableStateOf(false); private set        // leyendo archivo/enlace o guardando
    private var job: Job? = null

    private const val MAX_FILE_BYTES = 12 * 1024 * 1024

    fun reset() {
        job?.cancel(); job = null
        rows = emptyList(); choices = emptyList(); name = ""; message = ""; done = 0; busy = false
        stage = ImportStage.START
    }

    private fun show(p: ParsedImport) {
        if (p.problem != null || p.items.isEmpty()) { message = p.problem ?: "La lista no tiene canciones."; stage = ImportStage.START; return }
        rows = p.items.map { ImportRow(it) }
        name = p.name?.takeIf { it.isNotBlank() } ?: "Importada de Spotify"
        done = 0
        message = p.note.orEmpty() + (if (p.skipped > 0) (if (p.note != null) " " else "") + "${p.skipped} filas sin título se omitieron." else "")
        startSearch()
    }

    private fun showAll(list: List<ParsedImport>) {
        val ok = list.filter { it.problem == null && it.items.isNotEmpty() }
        when {
            ok.isEmpty() -> { message = list.firstNotNullOfOrNull { it.problem } ?: "No encontré canciones."; stage = ImportStage.START }
            ok.size == 1 -> show(ok[0])
            else -> { choices = ok; message = ""; stage = ImportStage.CHOOSE }
        }
    }

    fun choose(p: ParsedImport) { choices = emptyList(); show(p) }

    /** Lee un archivo CSV o JSON elegido por la persona (no sale a internet). */
    fun loadFile(uri: Uri) {
        if (busy) return
        busy = true; message = "Leyendo el archivo…"
        App.scope.launch {
            try {
                val (text, fileName) = withContext(Dispatchers.IO) {
                    val cr = App.instance.contentResolver
                    val n = runCatching {
                        cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
                    }.getOrNull().orEmpty()
                    val bytes = cr.openInputStream(uri)?.use { it.readNBytesCapped(MAX_FILE_BYTES) } ?: error("No se pudo abrir el archivo")
                    String(bytes, Charsets.UTF_8) to n
                }
                val base = fileName.substringBeforeLast('.').ifBlank { null }
                val t = text.trimStart('﻿').trimStart()
                val parsed = if (t.startsWith("{") || t.startsWith("[")) parseSpotifyJson(t).map { if (it.name == null) it.copy(name = base) else it }
                             else listOf(parseSpotifyCsv(text, base))
                showAll(parsed)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { message = "No se pudo leer el archivo: " + (e.message ?: "").take(80); stage = ImportStage.START }
            finally { busy = false }
        }
    }

    /** Lee una lista o álbum público a partir de su enlace (la única petición hacia Spotify). */
    fun loadLink(text: String) {
        if (busy) return
        val link = parseSpotifyLink(text)
        if (link == null || link.kind == SpotifyKind.TRACK) { message = "Pegá el enlace de una lista o de un álbum de Spotify (open.spotify.com/playlist/…)."; return }
        busy = true; message = "Leyendo la lista de Spotify…"
        App.scope.launch {
            try {
                val html = withContext(Dispatchers.IO) {
                    val r = Net.fetch(NetFeature.SPOTIFY, spotifyEmbedUrl(link), connectMs = 8000, readMs = 12000)
                    if (!r.ok) error("Spotify respondió ${r.code}")
                    r.text()
                }
                showAll(listOf(parseSpotifyEmbed(html)))
            } catch (e: CancellationException) { throw e }
            catch (e: NetBlocked) { message = e.message ?: "La red está bloqueada por tus reglas."; stage = ImportStage.START }
            catch (e: Exception) { message = "No se pudo leer el enlace: " + (e.message ?: "").take(80); stage = ImportStage.START }
            finally { busy = false }
        }
    }

    /** Busca en YouTube Music las canciones que todavía no se buscaron (una por vez, con una pausa corta). Se puede pausar y retomar. */
    fun startSearch() {
        if (job?.isActive == true) return
        if (rows.isEmpty()) return
        stage = ImportStage.SEARCHING
        rows.forEach { it.failed = false }
        done = rows.count { it.searched }
        job = App.scope.launch {
            var stopped: String? = null
            var strikes = 0
            try {
                for (row in rows) {
                    if (row.searched) continue
                    try {
                        val res = withContext(Dispatchers.IO) { InnerTube.searchSongs(searchQueryFor(row.item)) }
                        row.cands = rankCandidates(row.item, res)
                        row.chosen = autoChoice(row.cands, acceptDoubtful)
                        row.searched = true; strikes = 0
                        done++
                    } catch (e: CancellationException) { throw e }
                    catch (e: NetBlocked) { stopped = e.message ?: "La red está bloqueada por tus reglas."; break }
                    catch (e: IOException) {
                        row.failed = true
                        if (++strikes >= 4) { stopped = "Se cortó la conexión. Lo ya buscado se conserva; podés reintentar."; break }
                    }
                    delay(250)
                }
            } finally {
                if (rows.isNotEmpty()) stage = ImportStage.REVIEW     // si se reinició la sesión no se vuelve a la revisión
            }
            val missing = rows.count { !it.searched }
            message = stopped ?: if (missing > 0) "$missing canciones no se pudieron buscar. Tocá “Buscar las que faltan”." else ""
        }
    }

    /** Pausa la búsqueda y pasa a revisar lo encontrado hasta ahora. */
    fun pause() { job?.cancel(); job = null; stage = ImportStage.REVIEW }

    /** Aplica "aceptar también las dudosas" a lo ya buscado (solo toca las que no se eligieron a mano todavía). */
    fun applyAcceptDoubtful(on: Boolean) {
        acceptDoubtful = on
        for (r in rows) if (r.searched && r.level == MatchLevel.DOUBTFUL) r.chosen = if (on) 0 else null
    }

    fun chosenCount(): Int = rows.count { it.chosen != null }

    /** Crea la lista con lo elegido y marca esas canciones como importadas. Devuelve cuántas quedaron. */
    suspend fun save(listName: String): Int {
        busy = true
        try {
            val picked = rows.mapNotNull { r -> r.chosen?.let { r.cands.getOrNull(it)?.remote } }.distinctBy { it.id }
            if (picked.isEmpty()) return 0
            val pid = Playlists.create(listName.trim().ifBlank { "Importada de Spotify" })
            Playlists.addSongs(pid, picked.map { PlaylistSong(pid, it.id, it.title, it.artist, it.album, it.thumb.ifBlank { null }, it.durationSec, 0, 0) })
            val now = System.currentTimeMillis()
            val dao = App.db.dao()
            picked.forEach { dao.putMark(ImportMark(it.id, "Spotify", now)) }
            return picked.size
        } finally { busy = false }
    }
}

private fun java.io.InputStream.readNBytesCapped(max: Int): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buf = ByteArray(16 * 1024)
    while (true) {
        val n = read(buf)
        if (n < 0) break
        out.write(buf, 0, n)
        if (out.size() > max) throw IOException("El archivo es demasiado grande")
    }
    return out.toByteArray()
}
