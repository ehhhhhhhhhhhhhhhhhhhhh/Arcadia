package com.bibliotecayt.data

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.roundToLong

/*
 * Importar listas de Spotify (parte pura, sin Android ni red; se prueba en la JVM).
 * Solo se leen METADATOS (título, artista, álbum, duración): el audio nunca viene de Spotify.
 * Fuentes: archivo CSV (Exportify y similares), archivos JSON de "Descargar tus datos" de Spotify, o el enlace de una lista/álbum público.
 * Después cada canción se busca en YouTube Music y se puntúa el parecido; lo dudoso lo revisa la persona.
 */

/** Una canción leída de Spotify, todavía sin buscar. */
data class ImportItem(val title: String, val artist: String, val album: String? = null, val durationSec: Long = 0)

/** Resultado de leer un archivo o enlace. [note] avisa algo que la persona debe saber (se cortó la lista, se omitieron filas...). */
data class ParsedImport(val name: String?, val items: List<ImportItem>, val skipped: Int = 0, val problem: String? = null, val note: String? = null)

/** Tope de canciones por importación: cada una es una búsqueda en internet. */
const val MAX_IMPORT_ITEMS = 500

enum class SpotifyKind { PLAYLIST, ALBUM, TRACK }
data class SpotifyLink(val kind: SpotifyKind, val id: String)

private val uriRe = Regex("spotify:(playlist|album|track):([A-Za-z0-9]{22})")
private val urlRe = Regex("open\\.spotify\\.com/(?:intl-[A-Za-z]{2,3}(?:-[A-Za-z]{2,4})?/)?(?:embed/)?(playlist|album|track)/([A-Za-z0-9]{22})")

/** Lee un enlace (https://open.spotify.com/playlist/ID?si=…) o un URI (spotify:playlist:ID). */
fun parseSpotifyLink(text: String): SpotifyLink? {
    val t = text.trim()
    val m = uriRe.find(t) ?: urlRe.find(t) ?: return null
    val kind = when (m.groupValues[1]) { "playlist" -> SpotifyKind.PLAYLIST; "album" -> SpotifyKind.ALBUM; else -> SpotifyKind.TRACK }
    return SpotifyLink(kind, m.groupValues[2])
}

/** Dirección de la página "incrustada" pública del enlace (la única parte que sale a internet hacia Spotify). */
fun spotifyEmbedUrl(l: SpotifyLink): String =
    "https://open.spotify.com/embed/" + l.kind.name.lowercase() + "/" + l.id

// ---------------- CSV ----------------

/** Adivina el separador (coma, punto y coma o tabulación) por la primera línea. */
fun detectDelimiter(text: String): Char {
    val first = text.removePrefix("﻿").lineSequence().firstOrNull().orEmpty()
    var inQ = false
    val count = mutableMapOf(',' to 0, ';' to 0, '\t' to 0)
    for (c in first) {
        if (c == '"') inQ = !inQ
        else if (!inQ && c in count) count[c] = count.getValue(c) + 1
    }
    val best = count.maxByOrNull { it.value }
    return if (best == null || best.value == 0) ',' else best.key
}

/** CSV con comillas ("" adentro), saltos de línea dentro de comillas y BOM. Las filas vacías se omiten. */
fun parseCsv(text: String, delim: Char = ','): List<List<String>> {
    val s = text.removePrefix("﻿")
    val rows = ArrayList<List<String>>()
    var row = ArrayList<String>()
    val cell = StringBuilder()
    var inQ = false
    var i = 0
    fun endRow() {
        row.add(cell.toString()); cell.setLength(0)
        if (row.any { it.isNotBlank() }) rows.add(row)
        row = ArrayList()
    }
    while (i < s.length) {
        val c = s[i]
        if (inQ) {
            if (c == '"') {
                if (i + 1 < s.length && s[i + 1] == '"') { cell.append('"'); i++ } else inQ = false
            } else cell.append(c)
        } else when {
            c == '"' && cell.isEmpty() -> inQ = true
            c == delim -> { row.add(cell.toString()); cell.setLength(0) }
            c == '\r' -> {}
            c == '\n' -> endRow()
            else -> cell.append(c)
        }
        i++
    }
    if (cell.isNotEmpty() || row.isNotEmpty()) endRow()
    return rows
}

private val titleCols = listOf("track name", "nombre de la cancion", "nombre de la pista", "nombre de pista", "cancion", "track", "titulo", "title", "song", "song name", "name", "nombre")
private val artistCols = listOf("artist name(s)", "artist names", "artist name", "artist(s)", "artists", "artist", "artistas", "artista", "nombre(s) del artista", "nombre del artista", "nombres de artistas")
private val albumCols = listOf("album name", "album", "nombre del album", "nombre de album")
private val durationCols = listOf("duration (ms)", "duration_ms", "duration ms", "duracion (ms)", "duration", "duracion", "length", "time")

private fun colIndex(header: List<String>, names: List<String>): Int {
    val h = header.map { norm(it) }
    for (n in names) { val i = h.indexOf(n); if (i >= 0) return i }
    return -1
}

private fun parseDurationSec(raw: String, ms: Boolean): Long {
    val t = raw.trim()
    if (t.isEmpty()) return 0
    if (':' in t) {
        val parts = t.split(':').map { it.trim().toLongOrNull() ?: return 0 }
        return parts.fold(0L) { a, b -> a * 60 + b }
    }
    val n = t.toDoubleOrNull() ?: return 0
    return when {
        n < 0 -> 0
        ms || n >= 1000 -> (n / 1000).roundToLong()
        else -> n.toLong()
    }
}

/** Artistas "A;B" (Exportify) → "A, B". */
private fun tidyArtists(s: String): String = s.split(';').map { it.trim() }.filter { it.isNotEmpty() }.joinToString(", ")

/** Lee un CSV de una lista de Spotify (Exportify y parecidos, en inglés o español). */
fun parseSpotifyCsv(text: String, name: String? = null): ParsedImport {
    if (text.isBlank()) return ParsedImport(name, emptyList(), problem = "El archivo está vacío.")
    val rows = parseCsv(text, detectDelimiter(text))
    if (rows.size < 2) return ParsedImport(name, emptyList(), problem = "No encontré canciones en el archivo.")
    val head = rows[0]
    val ti = colIndex(head, titleCols)
    val ai = colIndex(head, artistCols)
    if (ti < 0) return ParsedImport(name, emptyList(), problem = "No encontré la columna del título (por ejemplo “Track Name”). ¿Es un archivo de Spotify?")
    val bi = colIndex(head, albumCols)
    val di = colIndex(head, durationCols)
    val ms = di >= 0 && norm(head[di]).let { "ms" in it }
    var skipped = 0
    val items = ArrayList<ImportItem>()
    for (r in rows.drop(1)) {
        val title = r.getOrNull(ti)?.trim().orEmpty()
        if (title.isEmpty()) { skipped++; continue }
        items.add(ImportItem(
            title = title,
            artist = if (ai >= 0) tidyArtists(r.getOrNull(ai).orEmpty()) else "",
            album = if (bi >= 0) r.getOrNull(bi)?.trim()?.takeIf { it.isNotEmpty() } else null,
            durationSec = if (di >= 0) parseDurationSec(r.getOrNull(di).orEmpty(), ms) else 0
        ))
    }
    return capped(ParsedImport(name, items, skipped))
}

// ---------------- JSON (Descargar tus datos de Spotify) ----------------

private fun JSONObject.s(k: String): String = if (isNull(k)) "" else optString(k).trim()

/** Lee los JSON que entrega Spotify en "Descargar tus datos": listas (Playlist1.json), biblioteca (YourLibrary.json) e historial. */
fun parseSpotifyJson(text: String): List<ParsedImport> {
    val t = text.trim().removePrefix("﻿")
    val bad = listOf(ParsedImport(null, emptyList(), problem = "El archivo no es un JSON válido."))
    return try {
        when {
            t.startsWith("{") -> jsonObject(JSONObject(t))
            t.startsWith("[") -> jsonHistory(JSONArray(t))
            else -> bad
        }
    } catch (e: JSONException) { bad }
}

private fun jsonObject(o: JSONObject): List<ParsedImport> {
    val out = ArrayList<ParsedImport>()
    val pls = o.optJSONArray("playlists")
    if (pls != null) {
        for (i in 0 until pls.length()) {
            val p = pls.optJSONObject(i) ?: continue
            val items = ArrayList<ImportItem>(); var skipped = 0
            val arr = p.optJSONArray("items")
            if (arr != null) for (j in 0 until arr.length()) {
                val tr = arr.optJSONObject(j)?.optJSONObject("track")
                val title = tr?.s("trackName").orEmpty()
                if (tr == null || title.isEmpty()) { skipped++; continue }
                items.add(ImportItem(title, tr.s("artistName"), tr.s("albumName").ifEmpty { null }))
            }
            out.add(capped(ParsedImport(p.s("name").ifEmpty { "Lista de Spotify" }, items, skipped)))
        }
    }
    val lib = o.optJSONArray("tracks")
    if (lib != null) {
        val items = ArrayList<ImportItem>(); var skipped = 0
        for (j in 0 until lib.length()) {
            val tr = lib.optJSONObject(j)
            val title = tr?.s("track").orEmpty()
            if (tr == null || title.isEmpty()) { skipped++; continue }
            items.add(ImportItem(title, tr.s("artist"), tr.s("album").ifEmpty { null }))
        }
        out.add(capped(ParsedImport("Canciones que me gustan (Spotify)", items, skipped)))
    }
    if (out.isEmpty()) return listOf(ParsedImport(null, emptyList(), problem = "No reconocí el formato del archivo. Probá con el CSV de una lista o con Playlist1.json / YourLibrary.json."))
    return out
}

/** Historial de reproducciones: se queda con cada canción una sola vez, en el orden en que aparece. */
private fun jsonHistory(a: JSONArray): List<ParsedImport> {
    val seen = LinkedHashMap<String, ImportItem>()
    var skipped = 0
    for (i in 0 until a.length()) {
        val o = a.optJSONObject(i) ?: continue
        val title = o.s("master_metadata_track_name").ifEmpty { o.s("trackName") }
        if (title.isEmpty()) { skipped++; continue }            // podcasts y episodios
        val artist = o.s("master_metadata_album_artist_name").ifEmpty { o.s("artistName") }
        val album = o.s("master_metadata_album_album_name").ifEmpty { null }
        seen.putIfAbsent(norm(title) + "\u0001" + norm(artist), ImportItem(title, artist, album))
    }
    if (seen.isEmpty()) return listOf(ParsedImport(null, emptyList(), skipped, problem = "No reconocí canciones en el archivo."))
    return listOf(capped(ParsedImport("Historial de Spotify", seen.values.toList(), skipped)))
}

// ---------------- enlace público (página incrustada) ----------------

private fun findKey(o: Any?, key: String): Any? {
    when (o) {
        is JSONObject -> {
            if (!o.isNull(key)) return o.opt(key)
            val ks = o.keys()
            while (ks.hasNext()) findKey(o.opt(ks.next()), key)?.let { found -> return found }
        }
        is JSONArray -> for (i in 0 until o.length()) findKey(o.opt(i), key)?.let { found -> return found }
    }
    return null
}

private val nextDataRe = Regex("<script[^>]*id=\"__NEXT_DATA__\"[^>]*>(.*?)</script>", RegexOption.DOT_MATCHES_ALL)

/**
 * Lee la página incrustada pública de una lista o álbum. Es una lectura "mejor esfuerzo": Spotify puede cambiar ese formato
 * sin aviso y la página solo trae las primeras canciones; por eso el archivo exportado es el camino más confiable.
 */
fun parseSpotifyEmbed(html: String): ParsedImport {
    val json = nextDataRe.find(html)?.groupValues?.get(1)
        ?: return ParsedImport(null, emptyList(), problem = "Spotify no devolvió la lista (puede ser privada o haber cambiado el formato). Probá con el archivo exportado.")
    return try {
        val root = JSONObject(json)
        val entity = findKey(root, "entity") as? JSONObject
        val list = (entity?.let { findKey(it, "trackList") } ?: findKey(root, "trackList")) as? JSONArray
            ?: return ParsedImport(null, emptyList(), problem = "No encontré canciones en la página. Probá con el archivo exportado.")
        val items = ArrayList<ImportItem>(); var skipped = 0
        for (i in 0 until list.length()) {
            val o = list.optJSONObject(i)
            val title = o?.s("title").orEmpty()
            if (o == null || title.isEmpty()) { skipped++; continue }
            val dur = o.optLong("duration", 0L)
            items.add(ImportItem(title, o.s("subtitle").replace(' ', ' '), null, if (dur > 0) (dur / 1000.0).roundToLong() else 0))
        }
        val name = entity?.s("name")?.ifEmpty { null } ?: entity?.s("title")?.ifEmpty { null }
        val base = capped(ParsedImport(name, items, skipped))
        if (items.isEmpty()) base.copy(problem = "La lista no trae canciones legibles.")
        else base.copy(note = (base.note?.plus(" ") ?: "") + "Por enlace se leen solo las primeras canciones de la lista; para una lista larga usá el archivo exportado.")
    } catch (e: JSONException) {
        ParsedImport(null, emptyList(), problem = "No pude leer la respuesta de Spotify.")
    }
}

private fun capped(p: ParsedImport): ParsedImport {
    val d = dedupeItems(p.items)
    val dups = p.items.size - d.size
    var items = d
    var note: String? = null
    if (items.size > MAX_IMPORT_ITEMS) {
        note = "La lista tiene ${items.size} canciones: se toman las primeras $MAX_IMPORT_ITEMS (cada una es una búsqueda en internet). Podés importar el resto en otra tanda."
        items = items.take(MAX_IMPORT_ITEMS)
    }
    if (dups > 0) note = (note?.plus(" ") ?: "") + "Se omitieron $dups repetidas."
    return p.copy(items = items, note = note ?: p.note)
}

/** Saca las repetidas (mismo título y mismo artista principal), dejando la primera. */
fun dedupeItems(items: List<ImportItem>): List<ImportItem> {
    val seen = HashSet<String>()
    return items.filter { seen.add(normLoose(it.title) + "\u0001" + normLoose(primaryArtist(it.artist))) }
}

// ---------------- coincidencias con YouTube Music ----------------

enum class MatchLevel { SURE, DOUBTFUL, NONE }
data class Candidate(val remote: Remote, val score: Int)

const val MATCH_SURE = 80
const val MATCH_DOUBT = 50
private const val MATCH_MIN_LISTED = 30

/** Búsqueda que se hace en YouTube Music para [it]: título limpio + artista principal. */
fun searchQueryFor(it: ImportItem): String =
    (cleanForLookup(it.title) + " " + primaryArtist(it.artist)).trim()

/** Qué tanto se parece [c] a [item], de 0 a 100: título (55), artista (30), duración (hasta 15), álbum (5); resta si es otra versión. */
fun matchScore(item: ImportItem, c: Remote): Int {
    val ts = similarity(cleanForLookup(c.title), cleanForLookup(item.title))
    val ars = if (item.artist.isBlank()) 0.5 else artistSim(c.artist, item.artist)
    var score = 55.0 * ts + 30.0 * ars
    val d = item.durationSec; val cd = c.durationSec
    score += if (d > 0 && cd > 0) {
        when (abs(d - cd)) { in 0L..3L -> 15.0; in 4L..8L -> 10.0; in 9L..15L -> 4.0; in 16L..30L -> 0.0; else -> -10.0 }
    } else 7.0
    if (!item.album.isNullOrBlank() && !c.album.isNullOrBlank() && similarity(item.album, c.album) >= 0.8) score += 5.0
    score -= 15.0 * versionPenalty(c, item.title)
    return score.roundToLong().toInt().coerceIn(0, 100)
}

fun levelOf(score: Int): MatchLevel = when {
    score >= MATCH_SURE -> MatchLevel.SURE
    score >= MATCH_DOUBT -> MatchLevel.DOUBTFUL
    else -> MatchLevel.NONE
}

/** Los mejores [max] resultados de la búsqueda, de mayor a menor puntaje; sin repetidos y sin los que casi no se parecen. */
fun rankCandidates(item: ImportItem, results: List<Remote>, max: Int = 5): List<Candidate> =
    results.distinctBy { it.id }
        .map { Candidate(it, matchScore(item, it)) }
        .filter { it.score >= MATCH_MIN_LISTED }
        .sortedByDescending { it.score }          // estable: a igual puntaje queda primero el que YouTube Music puso antes
        .take(max)

/** Qué opción queda elegida sin intervención: la primera si es segura (o también si es dudosa y se pidió aceptarlas); si no, ninguna. */
fun autoChoice(cands: List<Candidate>, acceptDoubtful: Boolean = false): Int? {
    val top = cands.firstOrNull() ?: return null
    return when (levelOf(top.score)) {
        MatchLevel.SURE -> 0
        MatchLevel.DOUBTFUL -> if (acceptDoubtful) 0 else null
        MatchLevel.NONE -> null
    }
}
