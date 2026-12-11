package com.bibliotecayt.data

import org.json.JSONArray
import org.json.JSONObject

/*
 * Lectura de las respuestas de YouTube Music (parte pura: solo org.json, sin Android ni red).
 * Todo es defensivo: si falta un campo se omite esa fila, nunca se rompe. Así se puede probar con respuestas de ejemplo.
 */

data class AlbumTrackRef(val videoId: String, val title: String, val artist: String, val durationSec: Long, val trackNo: Int)

data class AlbumPageData(
    val browseId: String, val name: String, val artist: String, val artistBrowseId: String?,
    val year: Int, val kind: String, val thumb: String, val totalSeconds: Long, val tracks: List<AlbumTrackRef>
)

data class ArtistHit(val name: String, val browseId: String, val thumb: String, val subtitle: String = "")

/** Un disco (álbum, EP o sencillo) tal como aparece en la página de un artista. */
data class ArtistRelease(val browseId: String, val name: String, val year: Int, val kind: String, val thumb: String, val artist: String = "")

data class MoreLink(val browseId: String, val params: String)

data class ArtistPageData(
    val browseId: String, val name: String, val bio: String, val thumb: String, val subscribers: String,
    val topSongs: List<Remote>, val albums: List<ArtistRelease>, val singles: List<ArtistRelease>,
    val appearsOn: List<ArtistRelease>, val similar: List<ArtistHit>,
    val moreAlbums: MoreLink?, val moreSingles: MoreLink?, val moreSongsBrowseId: String?
)

object YtmParse {
    // ---------- recorrido ----------
    fun collect(node: Any?, key: String, out: MutableList<JSONObject>) {
        when (node) {
            is JSONObject -> for (k in node.keys()) {
                val v = node.opt(k)
                if (k == key && v is JSONObject) out.add(v) else collect(v, key, out)
            }
            is JSONArray -> for (i in 0 until node.length()) collect(node.opt(i), key, out)
        }
    }

    fun first(node: Any?, key: String): JSONObject? {
        val l = ArrayList<JSONObject>(); collect(node, key, l); return l.firstOrNull()
    }

    fun runsOf(o: JSONObject?): JSONArray? = o?.optJSONArray("runs")

    fun runsText(o: JSONObject?): String {
        val r = runsOf(o) ?: return ""
        val sb = StringBuilder()
        for (i in 0 until r.length()) sb.append(r.optJSONObject(i)?.optString("text") ?: "")
        return sb.toString()
    }

    fun firstRunText(o: JSONObject?): String = runsOf(o)?.optJSONObject(0)?.optString("text")?.trim().orEmpty()

    fun parseDur(t: String): Long {
        val p = t.trim().split(":").mapNotNull { it.trim().toLongOrNull() }
        if (p.isEmpty() || p.size > 3) return 0L
        return p.fold(0L) { acc, v -> acc * 60 + v }
    }

    private val durRe = Regex("^\\d+:\\d{2}(:\\d{2})?$")

    /** "1 hora, 12 minutos" / "42 minutos" / "1 hour 5 minutes" / "2 h 3 min" -> segundos. 0 si no se entiende. */
    fun parseSpokenDuration(text: String): Long {
        var total = 0L
        var found = false
        for (m in Regex("(\\d+)\\s*(horas?|hours?|hs?|minutos?|minutes?|mins?|segundos?|seconds?|secs?|s)\\b", RegexOption.IGNORE_CASE).findAll(text)) {
            val n = m.groupValues[1].toLongOrNull() ?: continue
            val u = m.groupValues[2].lowercase()
            total += when {
                u.startsWith("h") -> n * 3600
                u.startsWith("m") -> n * 60
                else -> n
            }
            found = true
        }
        return if (found) total else 0L
    }

    /** Elige la imagen más grande y la pide a 512 px (para portadas de álbum y fotos de artista). */
    fun bigThumb(arr: JSONArray?): String {
        val u = arr?.optJSONObject((arr.length() - 1).coerceAtLeast(0))?.optString("url") ?: return ""
        return u.replace(Regex("=w\\d+-h\\d+.*$"), "=w512-h512-l90-rj")
    }

    fun firstThumbs(node: Any?): JSONArray? {
        when (node) {
            is JSONObject -> for (k in node.keys()) {
                val v = node.opt(k)
                if (k == "thumbnails" && v is JSONArray && v.length() > 0) return v
                firstThumbs(v)?.let { return it }
            }
            is JSONArray -> for (i in 0 until node.length()) firstThumbs(node.opt(i))?.let { return it }
        }
        return null
    }

    private fun browseIdOf(o: JSONObject?): String =
        o?.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")?.optString("browseId").orEmpty()

    /** Lee las "runs" (artista • álbum • duración) de una fila. Devuelve artista, álbum y duración. */
    fun parseByline(runs: JSONArray?): Triple<String, String?, Long> {
        val artists = ArrayList<String>()
        var album: String? = null
        var dur = 0L
        val plain = ArrayList<String>()
        for (i in 0 until (runs?.length() ?: 0)) {
            val o = runs!!.getJSONObject(i)
            val t = o.optString("text")
            val bid = browseIdOf(o)
            when {
                bid.startsWith("UC") -> artists.add(t)
                bid.startsWith("MPRE") -> album = t
                durRe.matches(t) -> dur = parseDur(t)
                t.trim() != "•" && t.trim() != "&" && t.trim() != "," -> plain.add(t)
            }
        }
        val artist = if (artists.isNotEmpty()) artists.first() else plain.firstOrNull() ?: ""
        return Triple(artist, album, dur)
    }

    private fun flexCol(r: JSONObject, i: Int): JSONObject? =
        r.optJSONArray("flexColumns")?.optJSONObject(i)?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")?.optJSONObject("text")

    private fun rowThumb(r: JSONObject): String =
        bigThumb(r.optJSONObject("thumbnail")?.optJSONObject("musicThumbnailRenderer")?.optJSONObject("thumbnail")?.optJSONArray("thumbnails"))

    private fun fallbackThumb(id: String) = "https://i.ytimg.com/vi/$id/hqdefault.jpg"

    // ---------- canciones ----------
    fun songs(j: JSONObject): List<Remote> {
        val items = ArrayList<JSONObject>()
        collect(j, "musicResponsiveListItemRenderer", items)
        val res = ArrayList<Remote>()
        for (r in items) {
            val id = r.optJSONObject("playlistItemData")?.optString("videoId")?.takeIf { it.length == 11 } ?: continue
            val title = firstRunText(flexCol(r, 0)).takeIf { it.isNotBlank() } ?: continue
            val (artist, album, dur) = parseByline(runsOf(flexCol(r, 1)))
            val thumb = rowThumb(r)
            res.add(Remote(id, title, artist, album, dur, thumb.ifBlank { fallbackThumb(id) }))
        }
        return res.distinctBy { it.id }
    }

    // ---------- álbumes en una búsqueda ----------
    private val typeWords = setOf("album", "álbum", "ep", "single", "sencillo", "sencillos")

    fun albumHits(j: JSONObject): List<AlbumHit> {
        val items = ArrayList<JSONObject>()
        collect(j, "musicResponsiveListItemRenderer", items)
        val res = ArrayList<AlbumHit>()
        for (r in items) {
            val bid = browseIdOf(r)
            if (!bid.startsWith("MPRE")) continue
            val name = firstRunText(flexCol(r, 0)).takeIf { it.isNotBlank() } ?: continue
            var artist = ""
            val plain = ArrayList<String>()
            val runs = runsOf(flexCol(r, 1))
            for (i in 0 until (runs?.length() ?: 0)) {
                val o = runs!!.getJSONObject(i)
                val t = o.optString("text").trim()
                val id = browseIdOf(o)
                when {
                    id.startsWith("UC") -> if (artist.isBlank()) artist = t
                    t.isEmpty() || t == "•" || t == "&" || t == "," -> Unit
                    t.lowercase() in typeWords || t.matches(Regex("\\d{4}")) -> Unit
                    else -> plain.add(t)
                }
            }
            if (artist.isBlank()) artist = plain.firstOrNull() ?: ""
            res.add(AlbumHit(name, artist, bid, rowThumb(r)))
        }
        return res.distinctBy { it.browseId }
    }

    // ---------- artistas en una búsqueda ----------
    fun artistHits(j: JSONObject): List<ArtistHit> {
        val items = ArrayList<JSONObject>()
        collect(j, "musicResponsiveListItemRenderer", items)
        val res = ArrayList<ArtistHit>()
        for (r in items) {
            val bid = browseIdOf(r)
            if (!bid.startsWith("UC")) continue
            val name = firstRunText(flexCol(r, 0)).takeIf { it.isNotBlank() } ?: continue
            val parts = ArrayList<String>()
            val runs = runsOf(flexCol(r, 1))
            for (i in 0 until (runs?.length() ?: 0)) {
                val t = runs!!.optJSONObject(i)?.optString("text")?.trim().orEmpty()
                if (t.isNotEmpty() && t != "•") parts.add(t)
            }
            if (parts.firstOrNull()?.let { norm(it) in setOf("artista", "artist") } == true) parts.removeAt(0)
            res.add(ArtistHit(name, bid, rowThumb(r), parts.joinToString(" · ")))
        }
        return res.distinctBy { it.browseId }
    }

    // ---------- página de un álbum ----------
    private fun yearIn(text: String): Int = Regex("\\b(19|20)\\d{2}\\b").find(text)?.value?.toIntOrNull() ?: 0

    private fun kindOf(text: String): String = when (norm(text)) {
        "album" -> "Álbum"; "ep" -> "EP"; "single", "sencillo" -> "Sencillo"; else -> ""
    }

    fun albumPage(j: JSONObject, browseId: String): AlbumPageData? {
        val hdr = first(j, "musicResponsiveHeaderRenderer") ?: first(j, "musicDetailHeaderRenderer")
        val name = firstRunText(hdr?.optJSONObject("title"))
        val cover = bigThumb(hdr?.let { firstThumbs(it.optJSONObject("thumbnail")) } ?: firstThumbs(j))
        var artist = ""
        var artistId: String? = null
        var year = 0
        var kind = ""
        fun scan(runs: JSONArray?) {
            for (i in 0 until (runs?.length() ?: 0)) {
                val o = runs!!.optJSONObject(i) ?: continue
                val t = o.optString("text").trim()
                val bid = browseIdOf(o)
                when {
                    bid.startsWith("UC") -> if (artist.isBlank()) { artist = t; artistId = bid }
                    kindOf(t).isNotEmpty() -> kind = kindOf(t)
                    t.matches(Regex("(19|20)\\d{2}")) -> year = t.toInt()
                }
            }
        }
        scan(runsOf(hdr?.optJSONObject("straplineTextOne")))
        scan(runsOf(hdr?.optJSONObject("subtitle")))
        if (year == 0) year = yearIn(runsText(hdr?.optJSONObject("subtitle")))
        val spoken = parseSpokenDuration(runsText(hdr?.optJSONObject("secondSubtitle")))

        val items = ArrayList<JSONObject>()
        collect(j, "musicResponsiveListItemRenderer", items)
        val tracks = ArrayList<AlbumTrackRef>()
        var pos = 0
        for (r in items) {
            pos++
            val id = r.optJSONObject("playlistItemData")?.optString("videoId")?.takeIf { it.length == 11 } ?: continue
            val title = firstRunText(flexCol(r, 0)).takeIf { it.isNotBlank() } ?: continue
            val (a, _, _) = parseByline(runsOf(flexCol(r, 1)))
            val dur = parseDur(
                r.optJSONArray("fixedColumns")?.optJSONObject(0)?.optJSONObject("musicResponsiveListItemFixedColumnRenderer")
                    ?.optJSONObject("text")?.optJSONArray("runs")?.optJSONObject(0)?.optString("text") ?: ""
            )
            val idx = r.optJSONObject("index")?.let { runsText(it).trim().toIntOrNull() } ?: pos
            tracks.add(AlbumTrackRef(id, title, a.ifBlank { artist }, dur, idx))
        }
        val unique = tracks.distinctBy { it.videoId }
        if (name.isBlank() && unique.isEmpty()) return null
        val total = if (spoken > 0) spoken else unique.sumOf { it.durationSec }
        return AlbumPageData(browseId, name, artist, artistId, year, kind, cover, total, unique)
    }

    // ---------- radio ----------
    fun radio(j: JSONObject): List<Remote> {
        val items = ArrayList<JSONObject>()
        collect(j, "playlistPanelVideoRenderer", items)
        val res = ArrayList<Remote>()
        for (r in items) {
            val id = r.optString("videoId").takeIf { it.length == 11 } ?: continue
            val title = firstRunText(r.optJSONObject("title")).takeIf { it.isNotBlank() } ?: continue
            val (artist, album, _) = parseByline(runsOf(r.optJSONObject("longBylineText")))
            val dur = parseDur(firstRunText(r.optJSONObject("lengthText")))
            val thumb = bigThumb(r.optJSONObject("thumbnail")?.optJSONArray("thumbnails"))
            res.add(Remote(id, title, artist, album, dur, thumb.ifBlank { fallbackThumb(id) }))
        }
        return res.distinctBy { it.id }
    }

    // ---------- página de un artista ----------
    private fun release(r: JSONObject): ArtistRelease? {
        val bid = browseIdOf(r)
        if (!bid.startsWith("MPRE")) return null
        val name = firstRunText(r.optJSONObject("title")).takeIf { it.isNotBlank() } ?: return null
        val sub = runsOf(r.optJSONObject("subtitle"))
        var year = 0; var kind = ""; var artist = ""; var plain = ""
        for (i in 0 until (sub?.length() ?: 0)) {
            val o = sub!!.optJSONObject(i) ?: continue
            val t = o.optString("text").trim()
            when {
                browseIdOf(o).startsWith("UC") -> if (artist.isBlank()) artist = t
                kindOf(t).isNotEmpty() -> kind = kindOf(t)
                t.matches(Regex("(19|20)\\d{2}")) -> year = t.toInt()
                t.isNotEmpty() && t != "•" && t != "," && t != "&" && plain.isBlank() -> plain = t
            }
        }
        if (artist.isBlank()) artist = plain
        val thumb = bigThumb(r.optJSONObject("thumbnailRenderer")?.optJSONObject("musicThumbnailRenderer")?.optJSONObject("thumbnail")?.optJSONArray("thumbnails"))
        return ArtistRelease(bid, name, year, kind, thumb, artist)
    }

    /** Los discos de una página de "ver todo" (cuadrícula) o de cualquier respuesta que los traiga. */
    fun releases(j: Any?): List<ArtistRelease> {
        val items = ArrayList<JSONObject>()
        collect(j, "musicTwoRowItemRenderer", items)
        return items.mapNotNull { release(it) }.distinctBy { it.browseId }
    }

    private fun similarArtist(r: JSONObject): ArtistHit? {
        val bid = browseIdOf(r)
        if (!bid.startsWith("UC")) return null
        val name = firstRunText(r.optJSONObject("title")).takeIf { it.isNotBlank() } ?: return null
        val thumb = bigThumb(r.optJSONObject("thumbnailRenderer")?.optJSONObject("musicThumbnailRenderer")?.optJSONObject("thumbnail")?.optJSONArray("thumbnails"))
        return ArtistHit(name, bid, thumb, runsText(r.optJSONObject("subtitle")))
    }

    private fun moreOf(shelf: JSONObject): MoreLink? {
        val ep = shelf.optJSONObject("header")?.optJSONObject("musicCarouselShelfBasicHeaderRenderer")
            ?.optJSONObject("moreContentButton")?.optJSONObject("buttonRenderer")?.optJSONObject("navigationEndpoint")
            ?.optJSONObject("browseEndpoint") ?: return null
        val b = ep.optString("browseId")
        return if (b.isBlank()) null else MoreLink(b, ep.optString("params"))
    }

    fun artistPage(j: JSONObject, browseId: String): ArtistPageData? {
        val hdr = first(j, "musicImmersiveHeaderRenderer") ?: first(j, "musicVisualHeaderRenderer") ?: first(j, "musicHeaderRenderer")
        val name = firstRunText(hdr?.optJSONObject("title"))
        if (name.isBlank()) return null
        val bio = runsText(hdr?.optJSONObject("description")).trim()
        val thumb = bigThumb(hdr?.optJSONObject("thumbnail")?.optJSONObject("musicThumbnailRenderer")?.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
            ?: hdr?.let { firstThumbs(it) })
        val subs = first(hdr, "subscribeButtonRenderer")?.optJSONObject("subscriberCountText")?.let { firstRunText(it) }.orEmpty()

        var topSongs: List<Remote> = emptyList()
        var moreSongs: String? = null
        val shelves = ArrayList<JSONObject>()
        collect(j, "musicShelfRenderer", shelves)
        for (sh in shelves) {
            val songs = songs(JSONObject().put("c", sh.optJSONArray("contents") ?: JSONArray()))
            if (songs.isNotEmpty()) {
                topSongs = songs
                val b = sh.optJSONObject("bottomEndpoint")?.optJSONObject("browseEndpoint")?.optString("browseId").orEmpty()
                if (b.isNotBlank()) moreSongs = b
                break
            }
        }

        var albums: List<ArtistRelease> = emptyList(); var singles: List<ArtistRelease> = emptyList()
        var appears: List<ArtistRelease> = emptyList(); var similar: List<ArtistHit> = emptyList()
        var moreAlbums: MoreLink? = null; var moreSingles: MoreLink? = null
        val carousels = ArrayList<JSONObject>()
        collect(j, "musicCarouselShelfRenderer", carousels)
        for (c in carousels) {
            val title = norm(firstRunText(c.optJSONObject("header")?.optJSONObject("musicCarouselShelfBasicHeaderRenderer")?.optJSONObject("title")))
            val rows = ArrayList<JSONObject>()
            collect(c.optJSONArray("contents"), "musicTwoRowItemRenderer", rows)
            when {
                title.contains("sencill") || title.contains("single") -> { singles = rows.mapNotNull { release(it) }; moreSingles = moreOf(c) }
                title.contains("album") -> { albums = rows.mapNotNull { release(it) }; moreAlbums = moreOf(c) }
                title.contains("aparece") || title.contains("appears") -> appears = rows.mapNotNull { release(it) }
                title.contains("fans") || title.contains("similar") || title.contains("tambien escuchan") || title.contains("also like") ->
                    similar = rows.mapNotNull { similarArtist(it) }
            }
        }
        return ArtistPageData(browseId, name, bio, thumb, subs, topSongs, albums, singles, appears, similar, moreAlbums, moreSingles, moreSongs)
    }
}
