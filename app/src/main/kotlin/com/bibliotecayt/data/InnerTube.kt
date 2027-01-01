package com.bibliotecayt.data

import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

/**
 * Cliente mínimo de la API interna de YouTube / YouTube Music (peticiones HTTP directas, ~0.3-1 s).
 * Reemplaza a yt-dlp para buscar, armar radios y resolver el audio. Si algo falla, el resto de la app
 * cae automáticamente a yt-dlp (más lento). Las versiones de cliente están acá arriba por si hay que subirlas.
 */
object InnerTube {
    private const val REMIX_VER = "1.20250310.01.00"
    private const val VR_VER = "1.60.19"
    private const val WEB_VER = "2.20261201.01.00"
    private const val UA_WEB = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
    const val UA_VR = "com.google.android.apps.youtube.vr.oculus/1.60.19 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip"
    private const val SONGS_FILTER = "EgWKAQIIAWoMEA4QChADEAQQCRAF"   // solo canciones oficiales (con álbum)
    private const val ALBUMS_FILTER = "EgWKAQIYAWoMEA4QChADEAQQCRAF"  // solo álbumes

    private fun remixCtx() = JSONObject().put("client",
        JSONObject().put("clientName", "WEB_REMIX").put("clientVersion", REMIX_VER).put("hl", "es"))

    private fun vrCtx() = JSONObject().put("client",
        JSONObject().put("clientName", "ANDROID_VR").put("clientVersion", VR_VER).put("deviceMake", "Oculus")
            .put("deviceModel", "Quest 3").put("osName", "Android").put("osVersion", "12L")
            .put("androidSdkVersion", 32).put("hl", "en"))

    private fun embedCtx() = JSONObject().put("client",
        JSONObject().put("clientName", "TVHTML5_SIMPLY_EMBEDDED_PLAYER").put("clientVersion", "2.0").put("hl", "en"))
        .put("thirdParty", JSONObject().put("embedUrl", "https://www.youtube.com/"))

    private fun featureFor(ep: String): NetFeature = when (ep) {
        "player" -> NetFeature.STREAM
        "next" -> NetFeature.DISCOVER
        else -> NetFeature.SEARCH
    }

    /** Todas las peticiones salen por [Net]: respetan el modo de consumo y se suman al medidor de datos. */
    private fun post(host: String, ep: String, body: JSONObject, ua: String, clientId: String, ver: String, f: NetFeature = featureFor(ep),
                     connectMs: Int = 8000, readMs: Int = 12000): JSONObject {
        val h = HashMap<String, String>()
        h["User-Agent"] = ua
        h["X-YouTube-Client-Name"] = clientId
        h["X-YouTube-Client-Version"] = ver
        if (host.startsWith("music")) {
            h["Origin"] = "https://music.youtube.com"
            h["Referer"] = "https://music.youtube.com/"
        }
        return JSONObject(Net.postJson(f, "https://$host/youtubei/v1/$ep?prettyPrint=false", body.toString(), h, connectMs, readMs))
    }

    private const val ARTISTS_FILTER = "EgWKAQIgAWoMEA4QChADEAQQCRAF"  // solo artistas

    private fun music(ep: String, body: JSONObject, f: NetFeature = featureFor(ep)): JSONObject =
        post("music.youtube.com", ep, body, UA_WEB, "67", REMIX_VER, f)

    private fun searchBody(q: String, filter: String?): JSONObject =
        JSONObject().put("context", remixCtx()).put("query", q).also { if (filter != null) it.put("params", filter) }

    private fun browseBody(browseId: String, params: String? = null): JSONObject =
        JSONObject().put("context", remixCtx()).put("browseId", browseId).also { if (!params.isNullOrBlank()) it.put("params", params) }

    // La lectura de las respuestas está en YtmParse (pura y probada); acá solo se hace la petición.

    /** Canciones oficiales que coinciden con la búsqueda. */
    fun searchSongs(q: String): List<Remote> = YtmParse.songs(music("search", searchBody(q, SONGS_FILTER)))

    /** Álbumes que coinciden con la búsqueda (para poner un álbum completo y en orden antes que versiones sueltas). */
    fun searchAlbums(q: String): List<AlbumHit> = YtmParse.albumHits(music("search", searchBody(q, ALBUMS_FILTER)))

    /** Artistas que coinciden con la búsqueda. */
    fun searchArtists(q: String): List<ArtistHit> = YtmParse.artistHits(music("search", searchBody(q, ARTISTS_FILTER), NetFeature.ARTISTS))

    /** Página completa de un álbum: cabecera (nombre, artista, año, duración) y todas sus canciones en orden. */
    fun albumPage(browseId: String, f: NetFeature = NetFeature.SEARCH): AlbumPageData? =
        YtmParse.albumPage(music("browse", browseBody(browseId), f), browseId)

    /** Las canciones de un álbum, en el orden del disco. */
    fun albumTracks(browseId: String, albumName: String, albumArtist: String): List<Remote> {
        val a = albumPage(browseId) ?: return emptyList()
        return a.tracks.map { t ->
            Remote(t.videoId, t.title, t.artist.ifBlank { albumArtist }, albumName, t.durationSec,
                a.thumb.ifBlank { "https://i.ytimg.com/vi/${t.videoId}/hqdefault.jpg" })
        }
    }

    /** Página de un artista: foto, biografía, canciones top, álbumes, sencillos, colaboraciones y artistas parecidos. */
    fun artistPage(browseId: String): ArtistPageData? =
        YtmParse.artistPage(music("browse", browseBody(browseId), NetFeature.ARTISTS), browseId)

    /** "Ver todo" de álbumes o sencillos de un artista (la discografía completa). */
    fun artistReleases(link: MoreLink): List<ArtistRelease> =
        YtmParse.releases(music("browse", browseBody(link.browseId, link.params), NetFeature.ARTISTS))

    /** Todas las canciones de una lista de YouTube Music (por ejemplo, las canciones de un artista). */
    fun browseSongs(browseId: String): List<Remote> =
        YtmParse.songs(music("browse", browseBody(browseId), NetFeature.ARTISTS))

    // ---------- radio / mix de canciones parecidas ----------
    fun radio(videoId: String): List<Remote> {
        val body = JSONObject().put("context", remixCtx()).put("videoId", videoId)
            .put("playlistId", "RDAMVM$videoId").put("params", "wAEB").put("isAudioOnly", true)
            .put("tunerSettingValue", "AUTOMIX_SETTING_NORMAL")
        return YtmParse.radio(music("next", body))
    }

    private fun findAlbumPlaylist(node: Any?): String? {
        when (node) {
            is JSONObject -> for (k in node.keys()) {
                val v = node.opt(k)
                if (k == "playlistId" && v is String && v.startsWith("OLAK")) return v
                findAlbumPlaylist(v)?.let { return it }
            }
            is JSONArray -> for (i in 0 until node.length()) findAlbumPlaylist(node.opt(i))?.let { return it }
        }
        return null
    }

    /** Página de álbum de YouTube Music (browse/MPREb_...) -> lista de reproducción del álbum (OLAK5uy...). */
    fun albumPlaylistId(browseId: String): String? {
        val body = JSONObject().put("context", remixCtx()).put("browseId", browseId)
        return findAlbumPlaylist(post("music.youtube.com", "browse", body, UA_WEB, "67", REMIX_VER))
    }

    // ---------- reproducción / metadatos ----------
    private fun player(id: String, embed: Boolean = false, f: NetFeature = NetFeature.STREAM): JSONObject {
        val body = JSONObject().put("context", if (embed) embedCtx() else vrCtx()).put("videoId", id)
            .put("contentCheckOk", true).put("racyCheckOk", true)
        // Con la carrera escalonada una vía lenta ya no frena a las demás, así que cada una puede esperar lo suficiente para no fallar en redes flojas.
        val (cm, rm) = if (f == NetFeature.STREAM) 8000 to 12000 else 8000 to 12000
        val j = if (embed) post("www.youtube.com", "player", body, UA_WEB, "85", "2.0", f, cm, rm)
                else post("www.youtube.com", "player", body, UA_VR, "28", VR_VER, f, cm, rm)
        val st = j.optJSONObject("playabilityStatus")?.optString("status")
        if (st != "OK") throw IOException("Video no disponible ($st)")
        return j
    }

    /** URL directa del mejor (o más liviano) audio + momento en que vence. */
    fun audioUrl(id: String, quality: String): Pair<String, Long> =
        try { audioUrlVr(id, quality) }
        catch (e: NetBlocked) { throw e }
        catch (e: Exception) { audioUrlEmbed(id, quality) }

    /** Vías por separado: StreamResolver las corre en carrera (en paralelo y escalonadas) en vez de una tras otra. */
    fun audioUrlVr(id: String, quality: String): Pair<String, Long> = audioUrlFrom(player(id), quality)
    fun audioUrlEmbed(id: String, quality: String): Pair<String, Long> = audioUrlFrom(player(id, embed = true), quality)

    private fun audioUrlFrom(j: JSONObject, quality: String): Pair<String, Long> {
        val fm = j.optJSONObject("streamingData")?.optJSONArray("adaptiveFormats")
            ?: throw IOException("Sin formatos")
        val cands = ArrayList<JSONObject>()
        for (i in 0 until fm.length()) {
            val f = fm.getJSONObject(i)
            if (!f.optString("mimeType").startsWith("audio/") || !f.has("url")) continue
            cands.add(f)
        }
        val best = pickAudioIndex(cands.map { it.optInt("bitrate") }, quality).let { if (it < 0) null else cands[it] }
        val url = best?.optString("url")?.takeIf { it.isNotBlank() } ?: throw IOException("Sin URL de audio")
        val exp = Uri.parse(url).getQueryParameter("expire")?.toLongOrNull()?.times(1000)
            ?: (System.currentTimeMillis() + 3 * 3600_000L)
        return url to exp
    }

    /** Descripción completa desde la página del video (cliente web): no depende de que YouTube deje reproducirlo. */
    fun webDescription(id: String, f: NetFeature = NetFeature.META): String? {
        val ctx = JSONObject().put("client", JSONObject().put("clientName", "WEB").put("clientVersion", WEB_VER).put("hl", "en"))
        val j = post("www.youtube.com", "next", JSONObject().put("context", ctx).put("videoId", id), UA_WEB, "1", WEB_VER, f, 4000, 6000)
        val arr = j.optJSONObject("contents")?.optJSONObject("twoColumnWatchNextResults")?.optJSONObject("results")
            ?.optJSONObject("results")?.optJSONArray("contents") ?: return null
        for (i in 0 until arr.length()) {
            val d = arr.optJSONObject(i)?.optJSONObject("videoSecondaryInfoRenderer")?.optJSONObject("attributedDescription")
            if (d != null) return d.optString("content").ifBlank { null }
        }
        return null
    }

    /** Título / artista / álbum de un video de YouTube sin abrir yt-dlp (la hoja de descarga aparece al instante). */
    fun videoMeta(id: String, f: NetFeature = NetFeature.META): Meta {
        val j = player(id, false, f)
        val vd = j.optJSONObject("videoDetails") ?: throw IOException("Sin datos del video")
        val author = vd.optString("author")
        val desc = vd.optString("shortDescription")
        val prov = parseProvided(desc)
        val auto = prov != null || author.endsWith(" - Topic")
        val raw = vd.optString("title")
        val (title, artist) =
            if (auto && prov?.track != null) prov.track!! to (prov.artist ?: author.removeSuffix(" - Topic"))
            else cleanMeta(raw, author)
        val hs = mutableSetOf<Int>()
        j.optJSONObject("streamingData")?.optJSONArray("adaptiveFormats")?.let { fm ->
            for (i in 0 until fm.length()) {
                val f = fm.getJSONObject(i)
                val h = f.optInt("height", 0)
                if (h >= 144 && f.optString("mimeType").startsWith("video/")) hs.add(h)
            }
        }
        val thumbs = vd.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
        val thumb = thumbs?.optJSONObject((thumbs.length() - 1).coerceAtLeast(0))?.optString("url")
        return Meta(
            id = id, title = title, artist = artist, album = if (auto) prov?.album else null,
            uploader = author, thumb = thumb, duration = vd.optString("lengthSeconds").toLongOrNull() ?: 0L,
            heights = hs.sortedDescending(), autoGenerated = auto, json = "",
            year = prov?.year ?: 0, label = prov?.label
        )
    }
}
