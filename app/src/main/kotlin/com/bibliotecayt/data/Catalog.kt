package com.bibliotecayt.data

import com.bibliotecayt.App
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Catálogo de álbumes y artistas de YouTube Music con copia local en la base de datos.
 * Una vez guardado, un álbum o un artista no vuelve a pedirse a internet hasta que la copia vence
 * (o hasta que el usuario toca "Actualizar"). Si no hay red o el modo de consumo no la permite, se usa lo guardado.
 */
object Catalog {
    private val dao get() = App.db.dao()
    private const val DAY = 86_400_000L
    private const val ALBUM_TTL = 60 * DAY
    private const val ARTIST_TTL = 14 * DAY

    // ---------------- serialización de la copia local ----------------
    fun albumToJson(a: AlbumPageData): String = JSONObject()
        .put("id", a.browseId).put("name", a.name).put("artist", a.artist).put("artistId", a.artistBrowseId ?: "")
        .put("year", a.year).put("kind", a.kind).put("thumb", a.thumb).put("total", a.totalSeconds)
        .put("tracks", JSONArray().also { arr ->
            a.tracks.forEach { arr.put(JSONObject().put("v", it.videoId).put("t", it.title).put("a", it.artist).put("d", it.durationSec).put("n", it.trackNo)) }
        }).toString()

    fun albumFromJson(s: String): AlbumPageData? = runCatching {
        val o = JSONObject(s)
        val arr = o.optJSONArray("tracks") ?: JSONArray()
        val tracks = (0 until arr.length()).mapNotNull { i ->
            val t = arr.optJSONObject(i) ?: return@mapNotNull null
            val v = t.optString("v"); if (v.length != 11) return@mapNotNull null
            AlbumTrackRef(v, t.optString("t"), t.optString("a"), t.optLong("d"), t.optInt("n", i + 1))
        }
        AlbumPageData(o.optString("id"), o.optString("name"), o.optString("artist"), o.optString("artistId").ifBlank { null },
            o.optInt("year"), o.optString("kind"), o.optString("thumb"), o.optLong("total"), tracks)
    }.getOrNull()

    private fun songsToJson(l: List<Remote>) = JSONArray().also { a ->
        l.forEach { a.put(JSONObject().put("i", it.id).put("t", it.title).put("a", it.artist).put("al", it.album ?: "").put("d", it.durationSec).put("th", it.thumb)) }
    }

    private fun songsFromJson(a: JSONArray?): List<Remote> = (0 until (a?.length() ?: 0)).mapNotNull { i ->
        val o = a!!.optJSONObject(i) ?: return@mapNotNull null
        Remote(o.optString("i"), o.optString("t"), o.optString("a"), o.optString("al").ifBlank { null }, o.optLong("d"), o.optString("th"))
    }

    private fun releaseToJson(l: List<ArtistRelease>) = JSONArray().also { a ->
        l.forEach { a.put(JSONObject().put("b", it.browseId).put("n", it.name).put("y", it.year).put("k", it.kind).put("th", it.thumb).put("a", it.artist)) }
    }

    private fun releasesFromJson(a: JSONArray?): List<ArtistRelease> = (0 until (a?.length() ?: 0)).mapNotNull { i ->
        val o = a!!.optJSONObject(i) ?: return@mapNotNull null
        ArtistRelease(o.optString("b"), o.optString("n"), o.optInt("y"), o.optString("k"), o.optString("th"), o.optString("a"))
    }

    private fun hitsToJson(l: List<ArtistHit>) = JSONArray().also { a ->
        l.forEach { a.put(JSONObject().put("n", it.name).put("b", it.browseId).put("th", it.thumb).put("s", it.subtitle)) }
    }

    private fun hitsFromJson(a: JSONArray?): List<ArtistHit> = (0 until (a?.length() ?: 0)).mapNotNull { i ->
        val o = a!!.optJSONObject(i) ?: return@mapNotNull null
        ArtistHit(o.optString("n"), o.optString("b"), o.optString("th"), o.optString("s"))
    }

    private fun moreToJson(m: MoreLink?) = if (m == null) JSONObject() else JSONObject().put("b", m.browseId).put("p", m.params)
    private fun moreFromJson(o: JSONObject?): MoreLink? = o?.optString("b")?.takeIf { it.isNotBlank() }?.let { MoreLink(it, o.optString("p")) }

    fun artistToJson(a: ArtistPageData): String = JSONObject()
        .put("id", a.browseId).put("name", a.name).put("bio", a.bio).put("thumb", a.thumb).put("subs", a.subscribers)
        .put("top", songsToJson(a.topSongs)).put("albums", releaseToJson(a.albums)).put("singles", releaseToJson(a.singles))
        .put("appears", releaseToJson(a.appearsOn)).put("similar", hitsToJson(a.similar))
        .put("moreAlbums", moreToJson(a.moreAlbums)).put("moreSingles", moreToJson(a.moreSingles))
        .put("moreSongs", a.moreSongsBrowseId ?: "").toString()

    fun artistFromJson(s: String): ArtistPageData? = runCatching {
        val o = JSONObject(s)
        ArtistPageData(o.optString("id"), o.optString("name"), o.optString("bio"), o.optString("thumb"), o.optString("subs"),
            songsFromJson(o.optJSONArray("top")), releasesFromJson(o.optJSONArray("albums")), releasesFromJson(o.optJSONArray("singles")),
            releasesFromJson(o.optJSONArray("appears")), hitsFromJson(o.optJSONArray("similar")),
            moreFromJson(o.optJSONObject("moreAlbums")), moreFromJson(o.optJSONObject("moreSingles")), o.optString("moreSongs").ifBlank { null })
    }.getOrNull()

    // ---------------- álbumes ----------------
    /** Copia guardada de un álbum (sin tocar la red). */
    suspend fun cachedAlbum(browseId: String): AlbumPageData? = withContext(Dispatchers.IO) {
        dao.albumCacheById(browseId)?.let { albumFromJson(it.json) }
    }

    /** Copia guardada del álbum de tu biblioteca con ese nombre y artista (sin tocar la red). */
    suspend fun cachedAlbumFor(name: String, artist: String): AlbumPageData? = withContext(Dispatchers.IO) {
        dao.albumCache(albumKeyOf(artist, name))?.let { albumFromJson(it.json) }
    }

    /**
     * El álbum de YouTube Music: usa la copia si es reciente; si no, lo pide. Lanza [NetBlocked] si el modo de consumo no deja.
     * Devuelve la copia vieja si la red falla, o null si no hay nada.
     */
    suspend fun album(browseId: String, force: Boolean = false): AlbumPageData? = withContext(Dispatchers.IO) {
        val row = dao.albumCacheById(browseId)
        val old = row?.let { albumFromJson(it.json) }
        val fresh = row != null && System.currentTimeMillis() - row.updatedAt < ALBUM_TTL
        if (old != null && fresh && !force) return@withContext old
        val page = try { InnerTube.albumPage(browseId) } catch (e: NetBlocked) { if (old != null) return@withContext old else throw e } catch (e: Exception) { null }
        if (page == null || page.tracks.isEmpty()) return@withContext old
        val ref = albumKeyOf(page.artist, page.name)
        val json = albumToJson(page); val now = System.currentTimeMillis()
        dao.refreshAlbumCache(browseId, page.year, page.thumb, json, now)     // también los vínculos con nombres de tu biblioteca
        migrateLegacyFav(ref, browseId)
        dao.putAlbumCache(AlbumCache(ref, browseId, page.name, page.artist, page.year, null, page.thumb, json, now))
        page
    }

    /**
     * Busca en YouTube Music el álbum de tu biblioteca y lo guarda. null si no se encuentra uno que convenza.
     * Prueba primero "artista principal + álbum" y, si no aparece, solo el nombre limpio (como mucho 2 consultas).
     * Guarda además un VÍNCULO con el nombre y artista de TU biblioteca: antes solo quedaba guardado con el nombre que usa
     * YouTube Music, y si difería ("Artista feat. otro", "(Deluxe)"…) el álbum se volvía a buscar y a pedir cada vez.
     */
    suspend fun completeAlbum(name: String, artist: String, force: Boolean = false): AlbumPageData? = withContext(Dispatchers.IO) {
        val ref = albumKeyOf(artist, name)
        val known = dao.albumCache(ref)
        if (known != null && !force) return@withContext album(known.browseId)
        var hit: AlbumHit? = null
        for (q in albumQueries(name, artist)) {
            hit = pickAlbumHit(name, artist, InnerTube.searchAlbums(q))
            if (hit != null) break
        }
        val h = hit ?: return@withContext null
        val page = album(h.browseId, force) ?: return@withContext null
        if (dao.albumCache(ref)?.browseId != h.browseId) {
            migrateLegacyFav(ref, h.browseId)
            dao.putAlbumCache(AlbumCache(ref, h.browseId, page.name, page.artist, page.year, null, page.thumb, albumToJson(page), System.currentTimeMillis()))
        }
        page
    }

    /** ¿Ya hay una copia del álbum de tu biblioteca con ese nombre y artista? (sin tocar la red) */
    suspend fun hasAlbumFor(name: String, artist: String): Boolean = withContext(Dispatchers.IO) { dao.albumCache(albumKeyOf(artist, name)) != null }

    // ---------------- álbumes favoritos ----------------
    val favAlbums: StateFlow<List<FavAlbum>> by lazy {
        dao.favAlbumsFlow().stateIn(App.scope, SharingStarted.Eagerly, emptyList())
    }
    val favAlbumKeys: StateFlow<Set<String>> by lazy {
        favAlbums.map { l -> l.map { it.ref }.toSet() }.stateIn(App.scope, SharingStarted.Eagerly, emptySet())
    }

    /** Clave de biblioteca → edición de YouTube Music vinculada (para saber a qué edición pertenece un favorito antiguo). */
    val albumLinks: StateFlow<Map<String, String>> by lazy {
        dao.albumLinksFlow().map { l -> l.associate { it.ref to it.browseId } }.stateIn(App.scope, SharingStarted.Eagerly, emptyMap())
    }

    /**
     * Corazón del álbum. Solo agrega o quita filas de "álbumes favoritos" de ESTA edición (ver AlbumIdentity.kt):
     * no toca canciones, me gusta de canciones, historial, descargas, listas ni otros álbumes con el mismo nombre.
     * [browseId] = la edición de YouTube Music si se conoce; [alsoKeys] = otras claves de biblioteca del mismo álbum.
     */
    suspend fun toggleFavAlbum(name: String, artist: String, thumb: String?, browseId: String? = null, alsoKeys: Set<String> = emptySet()) {
        val key = albumKeyOf(artist, name)
        val refs = dao.favAlbumsOnce().map { it.ref }.toSet()
        val links = dao.albumCacheAll().associate { it.ref to it.browseId }
        when (val plan = planFavToggle(refs, browseId, alsoKeys + key, key, links)) {
            is FavPlan.Add -> { dao.putFavAlbum(FavAlbum(plan.ref, name, artist, thumb, System.currentTimeMillis())); SavedAlbums.trigger(SaveTrigger.ALBUM_LIKED, name, artist, thumb) }
            is FavPlan.Remove -> { plan.refs.forEach { dao.removeFavAlbum(it) }; SavedAlbums.onAlbumUnliked(name, artist) }
        }
    }

    /** Antes de cambiar la edición vinculada a [key], el favorito antiguo con esa clave pasa a su propia edición. */
    private suspend fun migrateLegacyFav(key: String, newBrowseId: String) {
        val old = dao.albumCache(key)?.browseId
        val refs = dao.favAlbumsOnce()
        val row = refs.firstOrNull { it.ref == key } ?: return
        val to = legacyFavMigration(refs.map { it.ref }.toSet(), key, old, newBrowseId) ?: return
        dao.removeFavAlbum(key)
        dao.putFavAlbum(row.copy(ref = to))
    }

    // ---------------- artistas ----------------
    suspend fun cachedArtist(name: String): ArtistPageData? = withContext(Dispatchers.IO) {
        dao.artistCache(norm(name))?.let { artistFromJson(it.json) }
    }

    fun artistIsFresh(updatedAt: Long) = System.currentTimeMillis() - updatedAt < ARTIST_TTL

    /** Copia guardada + si está vencida. */
    suspend fun cachedArtistWithAge(name: String): Pair<ArtistPageData, Boolean>? = withContext(Dispatchers.IO) {
        val row = dao.artistCache(norm(name)) ?: return@withContext null
        val a = artistFromJson(row.json) ?: return@withContext null
        a to artistIsFresh(row.updatedAt)
    }

    /** Página del artista por nombre: guardada si es reciente; si no, la busca y la guarda. Lanza [NetBlocked] si no se permite. */
    suspend fun artist(name: String, browseId: String? = null, force: Boolean = false): ArtistPageData? = withContext(Dispatchers.IO) {
        val row = dao.artistCache(norm(name))
        val old = row?.let { artistFromJson(it.json) }
        if (old != null && row != null && artistIsFresh(row.updatedAt) && !force) return@withContext old
        try {
            val id = browseId ?: old?.browseId?.takeIf { it.isNotBlank() }
                ?: InnerTube.searchArtists(name).firstOrNull { normLoose(it.name) == normLoose(name) || similarity(it.name, name) >= 0.9 }?.browseId
                ?: return@withContext old
            val page = InnerTube.artistPage(id) ?: return@withContext old
            dao.putArtistCache(ArtistCache(norm(name), page.name, id, page.thumb, page.bio, artistToJson(page), System.currentTimeMillis()))
            page
        } catch (e: NetBlocked) { if (old != null) old else throw e } catch (e: Exception) { old }
    }

    val followed: StateFlow<List<FollowedArtist>> by lazy {
        dao.followedFlow().stateIn(App.scope, SharingStarted.Eagerly, emptyList())
    }
    val followedKeys: StateFlow<Set<String>> by lazy {
        followed.map { l -> l.map { it.ref }.toSet() }.stateIn(App.scope, SharingStarted.Eagerly, emptySet())
    }

    suspend fun toggleFollow(name: String, browseId: String?, thumb: String?) {
        val ref = norm(name)
        if (ref in followedKeys.value) dao.unfollow(ref)
        else dao.putFollowed(FollowedArtist(ref, name, browseId, thumb, System.currentTimeMillis()))
    }

    /** Borra las copias guardadas de álbumes y artistas (se vuelven a pedir cuando haga falta). */
    suspend fun clearCache() = withContext(Dispatchers.IO) { dao.clearAlbumCache(); dao.clearArtistCache() }
}
