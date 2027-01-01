package com.bibliotecayt.data

import kotlinx.coroutines.sync.withLock
import com.bibliotecayt.player.StreamResolver
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.async
import com.bibliotecayt.App
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URLEncoder

/** Datos de la canción que se pueden completar solos. */
data class SongInfo(val album: String?, val year: Int, val genre: String?, val trackNo: Int, val label: String?) {
    val missing: Boolean get() = album.isNullOrBlank() || year <= 0
}

/**
 * Completa lo que falta de una canción (álbum, año, género, n.º de pista, sello):
 *  1. Primero la DESCRIPCIÓN de YouTube: en los temas oficiales trae álbum, año (℗ / Released on) y sello.
 *  2. Solo si todavía falta algo, busca por título + artista en el catálogo de iTunes (y en YouTube Music para el álbum).
 * Nunca pisa un dato que ya tenías; si no hay red o no encuentra nada, devuelve lo mismo que recibió.
 */
object Enrich {
    private fun JSONObject.toMap(): Map<String, Any?> {
        val m = HashMap<String, Any?>()
        for (k in keys()) m[k] = if (isNull(k)) null else get(k)
        return m
    }

    private fun http(url: String): String? =
        Net.getText(NetFeature.META, url, mapOf("User-Agent" to "Arcadia/6"))

    /** Resultados de iTunes para "artista título" (hasta 15), ya convertidos a candidatos. */
    fun itunes(title: String, artist: String): List<MetaCandidate> {
        val term = URLEncoder.encode((artist + " " + cleanForLookup(title)).trim(), "UTF-8")
        val txt = http("https://itunes.apple.com/search?term=$term&media=music&entity=song&limit=15") ?: return emptyList()
        val arr = JSONObject(txt).optJSONArray("results") ?: return emptyList()
        val rows = (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.toMap() }
        return itunesCandidates(rows)
    }

    /** Resultados de MusicBrainz (gratis y sin cuenta) para «artista título»: respaldo para año y género cuando iTunes no tiene la canción. */
    fun musicBrainz(title: String, artist: String): List<MetaCandidate> {
        val q = URLEncoder.encode("recording:\"${cleanForLookup(title).replace("\"", "")}\" AND artist:\"${artist.replace("\"", "")}\"", "UTF-8")
        val txt = http("https://musicbrainz.org/ws/2/recording/?query=$q&fmt=json&limit=5") ?: return emptyList()
        val arr = JSONObject(txt).optJSONArray("recordings") ?: return emptyList()
        val rows = (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }.map { r ->
            val credit = r.optJSONArray("artist-credit")
            val who = (0 until (credit?.length() ?: 0)).joinToString("") { i -> credit?.optJSONObject(i)?.let { it.optString("name") + it.optString("joinphrase") } ?: "" }
            val tags = r.optJSONArray("tags")
            val topTag = (0 until (tags?.length() ?: 0)).mapNotNull { tags?.optJSONObject(it) }.maxByOrNull { it.optInt("count") }?.optString("name")
            mapOf<String, Any?>("title" to r.optString("title"), "artist" to who, "date" to r.optString("first-release-date"),
                "album" to r.optJSONArray("releases")?.optJSONObject(0)?.optString("title"), "genre" to topTag, "lengthMs" to r.optLong("length"))
        }
        return musicBrainzCandidates(rows)
    }

    suspend fun complete(
        videoId: String, title: String, artist: String, durationSec: Long,
        album: String?, year: Int, genre: String?, trackNo: Int, label: String?,
        useDescription: Boolean = true, onPartial: suspend (SongInfo) -> Unit = {}
    ): SongInfo = withContext(Dispatchers.IO) {
        var al = album?.takeIf { it.isNotBlank() }
        var yr = year
        var gn = genre?.takeIf { it.isNotBlank() }
        var no = trackNo
        var lb = label?.takeIf { it.isNotBlank() }

        // 1) descripción de YouTube y catálogo de iTunes A LA VEZ (así tarda lo que la más lenta, no la suma)
        coroutineScope {
            val wantDesc = useDescription && videoId.length == 11 && (al == null || yr <= 0 || gn == null)
            val wantItunes = al == null || yr <= 0 || gn == null || no <= 0
            val dj = async { if (wantDesc) orNull { description(videoId) } else null }
            val ij = async { if (wantItunes) orNull { pickBest(title, artist, durationSec, itunes(title, artist)) } else null }
            dj.await()?.let { d ->                       // lo que dice la descripción tiene prioridad
                if (al == null) al = d.album?.takeIf { it.isNotBlank() }
                if (yr <= 0) yr = d.year
                if (gn == null) gn = d.genre
                if (lb == null) lb = d.label
            }
            ij.await()?.let { best ->
                if (al == null) al = best.album
                if (yr <= 0) yr = best.year
                if (gn == null) gn = best.genre
                if (no <= 0) no = best.trackNo
            }
        }
        // lo que ya se encontró se guarda enseguida, sin esperar a los respaldos
        onPartial(SongInfo(al, yr, gn, no, lb))
        // 2b) respaldo para año y género: MusicBrainz (solo si iTunes no los trajo)
        if (yr <= 0 || gn == null) {
            try {
                val best = pickBest(title, artist, durationSec, musicBrainz(title, artist))
                if (best != null) {
                    if (yr <= 0) yr = best.year
                    if (gn == null) gn = best.genre
                    if (al == null) al = best.album
                }
            } catch (e: CancellationException) { throw e } catch (e: NetBlocked) { throw e } catch (e: Exception) { }
        }
        // 3) último intento solo para el álbum: YouTube Music
        if (al == null) {
            try {
                val cands = remoteCandidates(InnerTube.searchSongs((artist + " " + cleanForLookup(title)).trim()))
                pickBest(title, artist, durationSec, cands)?.album?.let { al = it }
            } catch (e: CancellationException) { throw e } catch (e: NetBlocked) { throw e } catch (e: Exception) { }
        }
        SongInfo(al, yr, gn, no, lb)
    }

    private inline fun <T> orNull(block: () -> T): T? =
        try { block() } catch (e: CancellationException) { throw e } catch (e: NetBlocked) { throw e } catch (e: Exception) { null }

    private fun description(videoId: String): DescInfo? {
        orNull { InnerTube.webDescription(videoId) }?.let { return descInfo(it) }
        val m = InnerTube.videoMeta(videoId)                     // respaldo: solo sirve lo de subidas oficiales
        return if (m.autoGenerated) DescInfo(m.album, m.year, null, m.label) else null
    }

    /** Completa una canción de la biblioteca y guarda lo que encontró (en dos tiempos). Devuelve true si cambió algo. */
    private suspend fun enrichStored(t: Track): Boolean {
        val dao = App.db.dao()
        var saved = SongInfo(t.album, t.year, t.genre, t.trackNo, t.label)
        var changed = false
        suspend fun save(info: SongInfo) {
            if (info == saved) return
            dao.fillMeta(t.id, info.album, info.year, info.genre, info.trackNo, info.label)
            if (info.album != saved.album) dao.mirrorSongMeta(t.videoId, t.title, t.artist, info.album)
            saved = info; changed = true
        }
        save(complete(t.videoId, t.title, t.artist, t.durationSec, t.album, t.year, t.genre, t.trackNo, t.label,
            useDescription = t.videoId.length == 11, onPartial = { save(it) }))
        return changed
    }

    /** Canción que no está descargada: el año y el género se guardan aparte (sin tocar la base). */
    private suspend fun enrichStreamed(videoId: String, title: String, artist: String) {
        val old = KeptStore.all()[videoId]
        if (old != null && old.year > 0 && old.genre.isNotBlank()) return
        fun save(info: SongInfo) {
            if (info.year <= 0 && info.genre.isNullOrBlank()) return
            KeptStore.put(videoId, KeptInfo(info.year, info.genre ?: "", info.label ?: "", old?.trackNo ?: 0, old?.discNo ?: 0))
        }
        save(complete(videoId, title, artist, 0L, null, old?.year ?: 0, old?.genre, old?.trackNo ?: 0, old?.label,
            onPartial = { save(it) }))
    }

    private val downloadedQueue = kotlinx.coroutines.sync.Mutex()

    /** Tras una descarga: completa los datos en segundo plano, de a una (iTunes limita las consultas). */
    fun afterDownload(videoId: String, album: String?, artist: String) {
        App.scope.launch(Dispatchers.IO) {
            var finalAlbum = album
            try {
                downloadedQueue.withLock {
                    val t = App.db.dao().trackByVid(videoId) ?: return@withLock
                    if (App.settings.metaAuto && NetPolicy.allowed(NetFeature.META) && metaNeeds(t.album, t.year, t.genre)) {
                        enrichStored(t)
                        finalAlbum = App.db.dao().trackByVid(videoId)?.album ?: finalAlbum
                        delay(1500)
                    }
                }
            } catch (e: CancellationException) { throw e } catch (e: Exception) { }
            AlbumAuto.onSaved(finalAlbum, artist)                       // completa el álbum solo (si está activado)
        }
    }

    /** Completa (a mano, desde Ajustes) las canciones descargadas a las que les falta álbum, año o género. [onProgress] recibe (hechas, total). */
    suspend fun fillMissing(onProgress: (Int, Int) -> Unit): Int {
        val todo = App.db.dao().musicOnce().filter { it.videoId.isNotBlank() && metaNeeds(it.album, it.year, it.genre) }
        var changed = 0
        todo.forEachIndexed { i, t ->
            onProgress(i, todo.size)
            if (enrichStored(t)) changed++
            delay(1500)   // iTunes limita a ~20 consultas por minuto
        }
        onProgress(todo.size, todo.size)
        return changed
    }

    private val triedPrefs get() = App.instance.getSharedPreferences("meta_auto", android.content.Context.MODE_PRIVATE)

    /**
     * Completado AUTOMÁTICO en segundo plano: unos segundos después de abrir la app revisa de a poco las canciones que
     * no tienen álbum, año o género (si «Completar año y datos extra solos» está activo y el modo de consumo lo permite).
     * Lo que no se encuentra no se vuelve a intentar hasta pasadas dos semanas.
     */
    private val inFlight = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    /**
     * Una canción acaba de empezar a sonar: se buscan enseguida año y género. Espera a que el audio ya esté resuelto
     * (como mucho 6 s) para no competir con la reproducción; son pedidos de pocos KB fuera del hilo principal.
     */
    fun onPlay(videoId: String, title: String, artist: String) {
        if (!App.settings.metaAuto || videoId.length != 11 || !inFlight.add(videoId)) return
        App.scope.launch(Dispatchers.IO) {
            try {
                if (!NetPolicy.allowed(NetFeature.META)) return@launch
                delay(400)
                var waited = 0
                while (StreamResolver.isResolving(videoId) && waited < 6_000) { delay(300); waited += 300 }
                val t = App.db.dao().trackByVid(videoId)
                if (t != null && !metaNeeds(t.album, t.year, t.genre)) return@launch
                // clave "t2_": lo que la versión anterior no encontró se vuelve a probar
                val sp = triedPrefs
                val now = System.currentTimeMillis()
                if (now - sp.getLong("t2_$videoId", 0L) < META_PLAY_RETRY_MS) return@launch
                if (t != null) enrichStored(t) else if (title.isNotBlank()) enrichStreamed(videoId, title, artist)
                sp.edit().putLong("t2_$videoId", System.currentTimeMillis()).apply()
            } catch (e: CancellationException) { throw e } catch (e: Exception) { } finally { inFlight.remove(videoId) }
        }
    }

    /** Devuelve cuántas canciones revisó (0 = no había nada que hacer o no está permitido): quien la llama decide cuándo volver a mirar. */
    suspend fun autoFill(): Int {
        if (!App.settings.metaAuto || !NetPolicy.allowed(NetFeature.META)) return 0
        val sp = triedPrefs
        val rows = App.db.dao().musicOnce()
        val tried = rows.mapNotNull { t -> t.videoId.takeIf { it.isNotBlank() }?.let { it to sp.getLong("t_$it", 0L) } }.filter { it.second > 0L }.toMap()
        val batch = metaBatch(rows.map { MetaRow(it.id, it.videoId, it.album, it.year, it.genre) }, tried, System.currentTimeMillis())
        val byId = rows.associateBy { it.id }
        var checked = 0
        for (b in batch) {
            val t = byId[b.id] ?: continue
            try {
                enrichStored(t); checked++
                sp.edit().putLong("t_${t.videoId}", System.currentTimeMillis()).apply()
            } catch (e: CancellationException) { throw e } catch (e: NetBlocked) { break } catch (e: Exception) { }
            delay(1500)
        }
        return checked
    }
}
