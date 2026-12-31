package com.bibliotecayt.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.bibliotecayt.App
import com.bibliotecayt.Shared
import com.bibliotecayt.download.DlJob
import com.bibliotecayt.download.DownloadManager
import com.bibliotecayt.download.audioSpec
import com.bibliotecayt.player.PlayerController
import com.bibliotecayt.player.StreamResolver
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.resume
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.delay
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.math.sqrt
import kotlin.random.Random

private fun JSONObject.str(k: String): String? =
    if (isNull(k)) null else optString(k).trim().takeIf { it.isNotEmpty() }

object Saved {
    val ids: StateFlow<Set<String>> by lazy {
        App.db.dao().savedIds().map { it.toSet() }.stateIn(App.scope, SharingStarted.Eagerly, emptySet())
    }
}

object Online {
    private val cache = object : LinkedHashMap<String, List<Remote>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<Remote>>?): Boolean = size > 60
    }

    private suspend fun cached(key: String, load: suspend () -> List<Remote>): List<Remote> {
        synchronized(cache) { cache[key] }?.let { return it }
        return load().also { if (it.isNotEmpty()) synchronized(cache) { cache[key] = it } }
    }

    /** Ejecuta yt-dlp con el turno compartido; si el trabajo se cancela (gana otro motor) el proceso se corta de verdad. */
    private suspend fun ytdlpExecute(req: YoutubeDLRequest, pid: String): String = suspendCancellableCoroutine { cont ->
        val t = Thread({
            try { cont.resume(StreamResolver.withYtSlot(pid) { YoutubeDL.getInstance().execute(req, pid, null).out }) }
            catch (e: Throwable) { cont.resumeWithException(e) }
        }, "search-ytdlp").apply { isDaemon = true }
        cont.invokeOnCancellation { StreamResolver.cancelProcess(pid); t.interrupt() }
        t.start()
    }

    /** Búsqueda con yt-dlp: busca en YouTube, ordena (prefiere el audio oficial) y devuelve las canciones. */
    private suspend fun flat(target: String, n: Int, f: NetFeature = NetFeature.SEARCH, query: String = ""): List<Remote> {
        NetPolicy.check(f)
        App.engine.await()
        var out = ""
        var tries = 0
        while (true) {
            val req = YoutubeDLRequest(target)
            req.addOption("--flat-playlist"); req.addOption("--dump-single-json"); req.addOption("--no-warnings")
            req.addOption("--playlist-end", n.toString()); req.addOption("--socket-timeout", "15")
            req.addOption("--cache-dir", java.io.File(App.instance.cacheDir, "ytdlp").apply { mkdirs() }.absolutePath)
            try { out = ytdlpExecute(req, "search-${System.nanoTime()}"); break }
            catch (e: com.bibliotecayt.player.ResolveCancelled) { if (++tries >= 3) throw java.io.IOException("La búsqueda se interrumpió varias veces porque se estaba cargando una canción"); delay(1500) }
        }
        return withContext(Dispatchers.Default) { parseFlat(out, query) }
    }

    private fun parseFlat(out: String, query: String): List<Remote> {
        val s = out.indexOf('{'); val e = out.lastIndexOf('}')
        if (s < 0 || e <= s) return emptyList()
        val arr = JSONObject(out.substring(s, e + 1)).optJSONArray("entries") ?: return emptyList()
        val cands = ArrayList<YtCand>()
        val raw = HashMap<String, JSONObject>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.str("id") ?: continue
            if (id.length != 11) continue
            raw[id] = o
            cands.add(YtCand(id, o.str("title") ?: "", o.str("channel") ?: o.str("uploader") ?: "", o.optDouble("duration", 0.0).toLong(), i))
        }
        val res = ArrayList<Remote>()
        for (c in if (query.isBlank()) cands else rankYtResults(query, cands)) {     // sin búsqueda (radio) se respeta el orden de YouTube
            val o = raw[c.id] ?: continue
            val title = o.str("title") ?: continue
            val up = o.str("channel") ?: o.str("uploader")
            val (t, a) = if (up?.endsWith(" - Topic") == true) title to up.removeSuffix(" - Topic") else cleanMeta(title, up)
            res.add(Remote(c.id, t, a, null, c.durationSec, "https://i.ytimg.com/vi/${c.id}/hqdefault.jpg"))
        }
        return res
    }

    /** Resultado de una búsqueda: canciones, álbumes y artistas por separado (no se mezclan). */
    class SearchBundle(val songs: List<Remote>, val albums: List<AlbumHit>, val artists: List<ArtistHit>)

    private val bundles = object : LinkedHashMap<String, SearchBundle>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, SearchBundle>?): Boolean = size > 30
    }

    /** Artistas que ya forman parte de tu música (biblioteca + lo que escuchaste), para darles un empujón al ordenar. */
    @Volatile private var heardFor: List<*>? = null
    @Volatile private var heardSet: Set<String> = emptySet()

    /** Se recalcula solo cuando cambia la biblioteca (antes se normalizaban TODOS los artistas en cada búsqueda). */
    @Volatile private var affinityAt = 0L
    @Volatile private var affinityVal: Affinity? = null

    /** Tus gustos (reproducciones por artista y canción). Se arma una vez por minuto como mucho: la búsqueda no espera a la base de datos cada vez. */
    private suspend fun affinity(): Affinity? {
        val now = System.currentTimeMillis()
        affinityVal?.let { if (now - affinityAt < 60_000L) return it }
        return try {
            val rows = App.db.dao().topPlayed(600)
            val byArtist = HashMap<String, Int>(); val bySong = HashMap<String, Int>()
            for (r in rows) { byArtist.merge(norm(r.artist), r.plays, Int::plus); bySong[r.videoId] = r.plays }
            Affinity(byArtist, bySong).also { affinityVal = it; affinityAt = now }
        } catch (e: Exception) { affinityVal }
    }

    private fun heardArtists(): Set<String> {
        val lib = Store.library.value ?: return emptySet()
        if (lib === heardFor) return heardSet
        val out = HashSet<String>()
        lib.forEach { if (it.artist.isNotBlank()) out.add(norm(it.artist)) }
        heardSet = out; heardFor = lib
        return out
    }

    /**
     * Búsqueda completa. Canciones oficiales (con álbum), como en Spotify; si lo que buscaste es un álbum, primero van
     * TODAS sus canciones en el orden del disco. Además devuelve los álbumes y artistas que coinciden, por separado.
     * El orden tiene en cuenta la popularidad (posición en YouTube Music) y tus artistas. Las copias se guardan en memoria.
     */
    suspend fun searchAll(q: String, onPartial: (SearchBundle) -> Unit = {}): SearchBundle {
        NetPolicy.check(NetFeature.SEARCH)        // si el modo de consumo no deja buscar, se avisa en vez de gastar datos
        val mode = EngineMode.of(App.settings.engine)
        val key = "all:" + mode.id + ":" + q.lowercase().trim() + ":" + App.settings.artistProfiles
        synchronized(bundles) { bundles[key] }?.let { return it }
        val t0 = android.os.SystemClock.elapsedRealtime()
        val out = try {
            when (mode) {
                // Buscar con yt-dlp obliga a arrancar Python (varios segundos; medido 4–16 s): para BUSCAR se usa siempre la búsqueda
                // de YouTube Music (≈0,3 s) y yt-dlp queda de respaldo si no devuelve nada. El audio sigue saliendo según el motor elegido.
                EngineMode.YTDLP, EngineMode.INNERTUBE -> searchInnerTube(q, ytdlpBackup = true, onPartial = onPartial)
                EngineMode.RACE -> searchRace(q)
            }
        } catch (e: NetBlocked) { throw e
        } catch (e: kotlinx.coroutines.CancellationException) { throw e
        } catch (e: Exception) { playMetrics.search(mode.id, android.os.SystemClock.elapsedRealtime() - t0, false); throw e }
        playMetrics.search(mode.id, android.os.SystemClock.elapsedRealtime() - t0, true)
        if (out.songs.isNotEmpty() || out.albums.isNotEmpty() || out.artists.isNotEmpty()) synchronized(bundles) { bundles[key] = out }
        return out
    }

    /**
     * Búsqueda de YouTube Music. Las canciones se muestran APENAS llegan ([onPartial]); los álbumes, artistas y el orden fino por álbum
     * llegan después sin hacer esperar a nadie. Si no devuelve canciones, yt-dlp de respaldo.
     */
    private suspend fun searchInnerTube(q: String, ytdlpBackup: Boolean, onPartial: (SearchBundle) -> Unit = {}): SearchBundle {
        val wantArtists = App.settings.artistProfiles && NetPolicy.allowed(NetFeature.ARTISTS)
        var innerFailure: Exception? = null
        return coroutineScope {
            val sd = async(Dispatchers.IO) { try { InnerTube.searchSongs(q) } catch (e: NetBlocked) { throw e } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { innerFailure = e; emptyList() } }
            val ad = async(Dispatchers.IO) { try { InnerTube.searchAlbums(q) } catch (e: NetBlocked) { throw e } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { emptyList() } }
            val rd = async(Dispatchers.IO) {
                if (!wantArtists) emptyList() else try { InnerTube.searchArtists(q) } catch (e: NetBlocked) { emptyList() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { emptyList() }
            }
            val songs = sd.await()
            val heard = heardArtists()
            val aff = affinity()
            val first = withContext(Dispatchers.Default) { orderResults(q, songs, null, heard, aff) }
            if (first.isNotEmpty()) onPartial(SearchBundle(first, emptyList(), emptyList()))        // ya se puede ver y tocar
            val albumHits = ad.await()
            val artistHits = rd.await()
            val best = bestAlbumMatch(q, albumHits)
            // el orden del disco solo importa si lo buscado ES un álbum; no se deja esperando más de 3,5 s
            val albumTracks = best?.let { b ->
                kotlinx.coroutines.withTimeoutOrNull(3_500) {
                    try { withContext(Dispatchers.IO) { InnerTube.albumTracks(b.browseId, b.name, b.artist) } } catch (e: NetBlocked) { throw e } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { null }
                }
            }
            val ordered = if (albumTracks != null) withContext(Dispatchers.Default) { orderResults(q, songs, albumTracks, heard, aff) } else first
            val finalSongs = when {
                ordered.isNotEmpty() -> ordered
                ytdlpBackup -> flat("ytsearch20:$q", 20, query = q)     // respaldo: la búsqueda de YouTube Music no devolvió nada
                else -> throw java.io.IOException(innerFailure?.message ?: "InnerTube no devolvió resultados")
            }
            SearchBundle(finalSongs, relevantAlbums(q, albumHits, best), relevantArtists(q, artistHits))
        }
    }

    /** Carrera: InnerTube y yt-dlp a la vez; gana el primero con canciones y el otro se cancela (se corta el proceso de yt-dlp). */
    private suspend fun searchRace(q: String): SearchBundle = coroutineScope {
        val inner = async { runCatching { searchInnerTube(q, ytdlpBackup = false) } }
        val yt = async { runCatching { SearchBundle(flat("ytsearch20:$q", 20, query = q), emptyList(), emptyList()) } }
        val pending = mutableListOf(inner, yt)
        var winner: SearchBundle? = null
        var lastErr: Throwable? = null
        while (pending.isNotEmpty() && winner == null) {
            val (d, r) = select<Pair<kotlinx.coroutines.Deferred<Result<SearchBundle>>, Result<SearchBundle>>> {
                pending.forEach { dd -> dd.onAwait { res -> dd to res } }
            }
            pending.remove(d)
            r.onSuccess { if (it.songs.isNotEmpty()) winner = it }.onFailure { if (it is NetBlocked) throw it; lastErr = it }
        }
        pending.forEach { it.cancel() }      // el perdedor se cancela: yt-dlp se corta de verdad y se libera su turno
        // si ganó yt-dlp, los álbumes y artistas se completan después con InnerTube (ya no compite con nadie)
        val w = winner ?: throw (lastErr ?: java.io.IOException("Sin resultados"))
        if (w.albums.isEmpty() && w.artists.isEmpty() && App.settings.artistProfiles && NetPolicy.allowed(NetFeature.ARTISTS)) {
            runCatching { searchYtdlpMetaOnly(q, w.songs) }.getOrNull() ?: w
        } else w
    }

    private suspend fun searchYtdlpMetaOnly(q: String, songs: List<Remote>): SearchBundle {
        val albumHits = try { withContext(Dispatchers.IO) { InnerTube.searchAlbums(q) } } catch (e: NetBlocked) { throw e } catch (e: Exception) { emptyList() }
        val artistHits = try { withContext(Dispatchers.IO) { InnerTube.searchArtists(q) } } catch (e: NetBlocked) { emptyList() } catch (e: Exception) { emptyList() }
        return SearchBundle(songs, relevantAlbums(q, albumHits, bestAlbumMatch(q, albumHits)), relevantArtists(q, artistHits))
    }

    /** Solo las canciones (para quien no necesita álbumes ni artistas). */
    suspend fun search(q: String): List<Remote> = searchAll(q).songs

    /** Radio: canciones parecidas a una dada. */
    suspend fun radio(id: String): List<Remote> = cached("r:$id") {
        NetPolicy.check(NetFeature.DISCOVER)
        val r = try { withContext(Dispatchers.IO) { InnerTube.radio(id) } } catch (e: NetBlocked) { throw e } catch (e: Exception) { emptyList() }
        if (r.isNotEmpty()) r else flat("https://www.youtube.com/watch?v=$id&list=RD$id", 25, NetFeature.DISCOVER)
    }

    /** Canciones de una lista de YouTube (álbum OLAK..., playlist PL...) + nombre de la lista, vía yt-dlp. */
    private suspend fun playlistInfo(listUrl: String): Pair<String?, List<Remote>> = withContext(Dispatchers.IO) {
        NetPolicy.check(NetFeature.SEARCH)
        App.engine.await()
        val req = YoutubeDLRequest(listUrl)
        req.addOption("--flat-playlist"); req.addOption("--dump-single-json"); req.addOption("--no-warnings")
        req.addOption("--socket-timeout", "20")
        // Las playlists también compiten por el mismo motor pesado: respetar el turno único y poder cancelar el proceso.
        StreamResolver.applyToolOptions(req, StreamResolver.clientsForTools().firstOrNull())
        val out = ytdlpExecute(req, "playlist-${System.nanoTime()}")
        val st = out.indexOf('{'); val en = out.lastIndexOf('}')
        if (st < 0 || en <= st) return@withContext null to emptyList<Remote>()
        val root = JSONObject(out.substring(st, en + 1))
        val arr = root.optJSONArray("entries") ?: return@withContext null to emptyList<Remote>()
        val res = ArrayList<Remote>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.str("id") ?: continue
            if (id.length != 11) continue
            val raw = o.str("title") ?: continue
            val up = (o.str("channel") ?: o.str("uploader"))?.removeSuffix(" - Topic") ?: ""
            res.add(Remote(id, raw, up, null, o.optDouble("duration", 0.0).toLong(), "https://i.ytimg.com/vi/$id/hqdefault.jpg"))
        }
        root.str("title") to res
    }

    /** Pestaña YouTube: descargar un álbum o playlist completos (también desde music.youtube.com/browse/MPREb_...). */
    fun downloadCollection(url: String) {
        toast("Leyendo el álbum…")
        App.scope.launch {
            try {
                val listId = if (url.contains("browse/MPRE"))
                    withContext(Dispatchers.IO) { InnerTube.albumPlaylistId(url.substringAfter("browse/").substringBefore("?").substringBefore("/")) }
                else Regex("[?&]list=([A-Za-z0-9_-]+)").find(url)?.groupValues?.get(1)
                if (listId == null) { toast("No encontré la lista de canciones de esta página"); return@launch }
                val (title, entries) = playlistInfo("https://www.youtube.com/playlist?list=$listId")
                if (entries.isEmpty()) { toast("La lista está vacía o no se pudo leer"); return@launch }
                val album = title?.removePrefix("Álbum - ")?.removePrefix("Album - ")?.trim()
                val (fmt, br) = audioSpec(App.settings.audioQuality)
                val saved = Saved.ids.value
                var n = 0
                entries.filter { it.id !in saved }.forEach { r ->
                    DownloadManager.enqueue(
                        DlJob(url = r.url, videoId = r.id, title = r.title, artist = r.artist.ifBlank { "Desconocido" },
                            album = if (listId.startsWith("OLAK")) album else null, thumbUrl = r.thumb, durationSec = r.durationSec,
                            isVideo = false, audioFormat = fmt, audioBitrate = br, height = 0, squareCover = true)
                    )
                    n++
                }
                toast(if (n == 0) "Ya tenés todas las canciones" else "Descargando $n canciones de \"${album ?: "la lista"}\"")
            } catch (e: Throwable) {
                toast("No se pudo leer el álbum: " + (e.message ?: "").take(80))
            }
        }
    }

    /** Radio de una canción en el modo elegido en Ajustes (ver [Radios]). */
    fun startRadio(id: String, title: String = "", artist: String = "") = Radios.startSong(id, title, artist)
}

/** Descarga canciones a la biblioteca (en segundo plano, sin cortar lo que escuchás). */
object Saver {
    fun save(r: Remote, quiet: Boolean = false) {
        if (r.id in Saved.ids.value || r.id in DownloadManager.activeIds.value) return
        val (fmt, br) = audioSpec(App.settings.audioQuality)
        DownloadManager.enqueue(
            DlJob(
                url = r.url, videoId = r.id, title = r.title, artist = r.artist.ifBlank { "Desconocido" }, album = r.album,
                thumbUrl = r.thumb, durationSec = r.durationSec, isVideo = false,
                audioFormat = fmt, audioBitrate = br, height = 0, squareCover = true
            )
        )
        if (!quiet) toast("Descargando…")
    }

    /** Abre la hoja de opciones de descarga (título, artista, calidad). */
    fun saveWithOptions(r: Remote) { Shared.url = r.url }
}

/**
 * Mixes al estilo Spotify. Se arman con TODO tu historial (reproducciones acumuladas), no solo lo reciente:
 *  - Mix diario: mezcla de las radios de tus artistas más escuchados.
 *  - Radio de <artista>: canciones parecidas a tu favorita de ese artista.
 *  - Artistas nuevos: artistas que aparecen en esas radios y todavía no escuchaste.
 *  - Más de <artista> y Tus más escuchadas.
 * Se guardan en disco: la pantalla Inicio carga al instante y se refresca en segundo plano cada 12 h.
 */
object Reco {
    var sections by mutableStateOf<List<Section>>(emptyList()); private set
    var loading by mutableStateOf(false); private set
    private var loadedDisk = false
    private var updatedAt = 0L
    private val file by lazy { File(App.instance.filesDir, "reco.json") }

    /** ¿Se puede recomendar esta canción? (fuera lo que marcaste con "No recomendar" y los artistas descartados) */
    fun allowed(r: Remote): Boolean = r.id !in Store.dislikedSongs.value && norm(r.artist) !in Store.dislikedArtists.value

    /** Saca de las listas ya armadas lo que acabás de descartar (sin esperar a la próxima actualización). */
    fun refilter() {
        val cur = sections
        if (cur.isEmpty()) return
        sections = cur.map { s -> s.copy(items = s.items.filter { allowed(it) }) }.filter { it.items.size >= 3 }
        writeDisk()
    }

    /** Cambió algo en Ajustes → Recomendaciones: la próxima vez que se abra Inicio se arman de nuevo (sin gastar datos en el momento). */
    @Volatile private var dirty = false
    fun settingsChanged() { dirty = true }

    fun ensure(force: Boolean) {
        if (loading) return
        App.scope.launch {
            if (!loadedDisk) { loadedDisk = true; readDisk() }
            val stale = dirty || recoStale(App.settings.recoRefreshHours, updatedAt, System.currentTimeMillis(), sections.isNotEmpty())
            if (!force && !stale) return@launch
            loading = true
            dirty = false
            try { build(force) } catch (e: Throwable) { } finally { loading = false }
        }
    }

    private suspend fun build(force: Boolean) {
        val st = App.settings
        val dao = App.db.dao()
        val now = System.currentTimeMillis()
        val noArtists = Store.dislikedArtists.value
        val noSongs = Store.dislikedSongs.value
        val plan = planFor(st.recoMode)
        val source = RecoSource.valid(st.recoSource)
        val novelty = RecoNovelty.valid(st.recoNovelty)

        // de qué se parte: lo escuchado, tus ♥ o ambos (según Ajustes → Recomendaciones)
        val hist = dao.topPlayed(80).map { RecoSeed(it.videoId, it.title, it.artist, it.thumb, it.plays, it.lastAt) }
        val likes = (Store.playlistSongs.value[FAV_ID] ?: emptyList()).map { RecoSeed(it.videoId, it.title, it.artist, it.thumb, 3, 0L) }
        val seeds = selectSeeds(hist, likes, source, now)
            .filter { it.videoId !in noSongs && norm(it.artist) !in noArtists }
        if (seeds.isEmpty()) return

        val perList = st.recoPerList
        val rnd = if (force) Random(now) else Random(now / (12 * 3600_000L))

        // lo que ya conocés: artistas y canciones (para "parecidas", "descubrir" y los filtros de novedad)
        val knownArtists = (hist.map { it.artist.lowercase() } + likes.map { it.artist.lowercase() } +
            (Store.music.value ?: emptyList()).map { it.artist.lowercase() }).toSet()
        val savedIds = Saved.ids.value
        val knownSongs = (hist.map { it.videoId } + likes.map { it.videoId } + savedIds).toSet()
        val dropSaved = !st.recoIncludeSaved
        fun ok(r: Remote) = allowed(r) && passesNovelty(novelty, r.id in knownSongs, r.artist.lowercase() in knownArtists)
        fun isKnown(r: Remote) = r.artist.lowercase() in knownArtists

        val followedRefs = Catalog.followedKeys.value
        val favRefs = FavArtists.all.value.keys
        val artistPlays = seeds.filter { it.artist.isNotBlank() }.groupBy { it.artist }
            .map { (a, l) -> a to (l.sumOf { it.plays.coerceAtLeast(1) } + artistBoost(norm(a), followedRefs, favRefs)) }
            .sortedByDescending { it.second }.take(plan.artistPool)
        val picked = pickArtists(artistPlays, st.recoCount.coerceIn(1, 5), plan.pick, rnd)
        val seedOf = picked.associateWith { a -> seeds.filter { it.artist == a }.maxByOrNull { it.plays }!! }

        val gate = Semaphore(3)
        val radios: Map<String, List<Remote>> = coroutineScope {
            picked.map { a -> async { gate.withPermit { a to runCatching { Online.radio(seedOf.getValue(a).videoId) }.getOrDefault(emptyList()).filter { ok(it) } } } }
                .awaitAll().toMap()
        }

        val off = st.recoOff
        val out = ArrayList<Section>()
        // Mix diario: intercala las radios de varios artistas
        val lists = radios.values.filter { it.isNotEmpty() }
        if (recoSectionOn(off, "mix") && lists.isNotEmpty()) {
            val mix = ArrayList<Remote>()
            val max = lists.maxOf { it.size }
            for (i in 0 until max) lists.forEach { l -> l.getOrNull(i)?.let { mix.add(it) } }
            val dedup = arrangeByNovelty(mix.distinctBy { it.id }, ::isKnown, plan, perList * 2)
            if (dedup.size >= 5) out.add(Section("Tu mix diario", dedup))
        }
        // Radio por artista
        if (recoSectionOn(off, "radios")) picked.forEach { a ->
            val l = arrangeByNovelty(radios[a]?.filter { !(dropSaved && it.id in savedIds) } ?: emptyList(), ::isKnown, plan, perList)
            if (l.size >= 4) out.add(Section("Radio de $a", l))
        }
        // Artistas nuevos relacionados (artistas que todavía no escuchaste)
        if (recoSectionOn(off, "newartists")) {
            val seen = HashSet<String>()
            val newArtists = radios.values.flatten().filter { it.artist.isNotBlank() && it.artist.lowercase() !in knownArtists && allowed(it) && seen.add(it.artist.lowercase()) }.take(plan.newArtistsMax)
            if (newArtists.size >= 3) out.add(Section("Descubrí artistas nuevos", newArtists, kind = 1))
        }
        // Más del artista que más escuchás
        if (recoSectionOn(off, "more")) picked.firstOrNull()?.let { top ->
            val more = runCatching { Online.search(top) }.getOrDefault(emptyList()).filter { !(dropSaved && it.id in savedIds) && ok(it) }
            val l = arrangeByNovelty(more, ::isKnown, plan, perList)
            if (l.size >= 4) out.add(Section("Más de $top", l))
        }
        // Lo que más escuchás (de siempre), o tus favoritas si partís solo de los ♥
        if (recoSectionOn(off, "top")) {
            val fav = seeds.take(perList).map { Remote(it.videoId, it.title, it.artist, null, 0, it.thumb ?: "https://i.ytimg.com/vi/${it.videoId}/hqdefault.jpg") }
            if (fav.size >= 3) out.add(Section(if (source == RecoSource.LIKES) "Tus favoritas" else "Tus más escuchadas", fav))
        }

        if (out.isNotEmpty()) { sections = out; updatedAt = System.currentTimeMillis(); writeDisk() }
    }

    private fun writeDisk() = runCatching {
        val arr = JSONArray()
        sections.forEach { s ->
            val items = JSONArray()
            s.items.forEach { r ->
                items.put(JSONObject().put("id", r.id).put("t", r.title).put("a", r.artist).put("al", r.album ?: "")
                    .put("d", r.durationSec).put("th", r.thumb))
            }
            arr.put(JSONObject().put("title", s.title).put("kind", s.kind).put("items", items))
        }
        file.writeText(JSONObject().put("at", updatedAt).put("sections", arr).toString())
    }

    private fun readDisk() {
        runCatching {
            if (!file.exists()) return
            val root = JSONObject(file.readText())
            updatedAt = root.optLong("at", 0L)
            val arr = root.getJSONArray("sections")
            sections = (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                val its = o.getJSONArray("items")
                Section(o.getString("title"), (0 until its.length()).map { k ->
                    val r = its.getJSONObject(k)
                    Remote(r.getString("id"), r.getString("t"), r.getString("a"), r.optString("al").ifBlank { null }, r.optLong("d"), r.getString("th"))
                }, o.optInt("kind", 0))
            }
        }
    }

    fun clear() {
        sections = emptyList(); updatedAt = 0L
        runCatching { file.delete() }
    }
}
