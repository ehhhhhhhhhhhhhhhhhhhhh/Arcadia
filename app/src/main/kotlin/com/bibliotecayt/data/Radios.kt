package com.bibliotecayt.data

import com.bibliotecayt.App
import com.bibliotecayt.player.PlayerController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Radios inteligentes. Se pueden empezar desde una canción, un álbum o un artista, en tres modos:
 *  - artist:   solo canciones de ese artista (nunca de otros);
 *  - similar:  canciones parecidas, de varios artistas, sin que uno solo llene la lista;
 *  - discover: artistas que todavía no tenés en tu música.
 * El modo por defecto se elige en Ajustes (y se puede elegir otro al empezar). Las radios se pueden desactivar.
 * La lógica de filtrado vive en ArtistLogic.kt (probada en la JVM); acá solo se juntan los datos y se pone a sonar.
 */
object Radios {
    /** Radio en curso: sirve para que, al agregarse canciones al final de la cola, se respete el modo elegido. */
    data class Session(val mode: String, val artist: String, val artistId: String?)

    @Volatile var session: Session? = null

    val enabled: Boolean get() = App.settings.radioEnabled
    fun defaultMode(): String = RadioMode.valid(App.settings.radioMode)

    fun modeLabel(m: String) = when (m) {
        RadioMode.ARTIST -> "Solo de este artista"
        RadioMode.DISCOVER -> "Descubrir artistas nuevos"
        else -> "Canciones parecidas"
    }

    fun modeHint(m: String) = when (m) {
        RadioMode.ARTIST -> "Únicamente canciones del artista, sin mezclar otros"
        RadioMode.DISCOVER -> "Artistas que todavía no tenés en tu biblioteca"
        else -> "De varios artistas con el mismo estilo"
    }

    // ---------------------------------------------------------------- datos
    /** Artistas que ya son parte de tu música: biblioteca y artistas que seguís (nombres comparables). */
    private fun known(): Set<String> {
        val out = HashSet<String>()
        Store.library.value?.forEach { if (it.artist.isNotBlank()) out.addAll(artistNames(it.artist)) }
        Catalog.followed.value.forEach { out.add(normLoose(it.name)) }
        FavArtists.all.value.values.forEach { out.add(normLoose(it.name)) }
        return out
    }

    private fun blocked(r: Remote): Boolean = !Reco.allowed(r)

    private fun smart() = App.settings.radioSmart

    /** Título y artista de una canción por su id, si es de tu biblioteca. */
    fun seedInfo(id: String): Pair<String, String> {
        val t = Store.trackByVid.value[id]
        if (t != null) return t.title to t.artist
        val l = Store.library.value?.firstOrNull { it.videoId == id }
        return (l?.title ?: "") to (l?.artist ?: "")
    }

    /** Canciones de un artista, listas para sonar: populares primero y luego el resto mezclado. */
    suspend fun artistList(name: String, browseId: String?): List<Remote> {
        val mine = (Store.library.value ?: emptyList()).filter { it.videoId.length == 11 && isByArtist(it.artist, name) }.map { it.toRemote() }
        var page: ArtistPageData? = null
        var blockedErr: NetBlocked? = null
        try { page = Catalog.artist(name, browseId) } catch (e: NetBlocked) { blockedErr = e } catch (e: Exception) { }
        if (page == null && mine.isEmpty() && blockedErr != null) throw blockedErr
        val popular = page?.topSongs ?: emptyList()
        val moreId = page?.moreSongsBrowseId
        val more = if (moreId != null && NetPolicy.allowed(NetFeature.ARTISTS))
            runCatching { withContext(Dispatchers.IO) { InnerTube.browseSongs(moreId) } }.getOrDefault(emptyList()) else emptyList()
        var list = artistRadioList(name, popular, more + mine, ::blocked, System.nanoTime())
        if (list.size < 12 && popular.isNotEmpty() && NetPolicy.allowed(NetFeature.DISCOVER)) {
            // artista con pocas canciones conocidas: se completa con la radio de su tema más popular, pero solo con SU música
            val extra = runCatching { Online.radio(popular.first().id) }.getOrDefault(emptyList())
            list = (list + shapeRadio(RadioMode.ARTIST, "", name, "", extra, emptySet(), ::blocked, false)).distinctBy { it.id }
        }
        return list
    }

    /** Radio de una canción en el modo pedido. Devuelve la lista y el modo realmente usado (puede cambiar si no hay resultados). */
    suspend fun songList(seedId: String, title: String, artist: String, mode: String): Pair<List<Remote>, String> {
        var m = RadioMode.valid(mode)
        if (m == RadioMode.ARTIST && artist.isBlank()) m = RadioMode.SIMILAR
        if (m == RadioMode.ARTIST) return artistList(artist, null).filter { it.id != seedId } to m
        val raw = Online.radio(seedId)
        val out = shapeRadio(m, seedId, artist, title, raw, known(), ::blocked, smart())
        if (m == RadioMode.DISCOVER && out.size < 5) {
            val alt = shapeRadio(RadioMode.SIMILAR, seedId, artist, title, raw, known(), ::blocked, smart())
            if (alt.size > out.size) return alt to RadioMode.SIMILAR
        }
        return out to m
    }

    /** Más canciones para la cola infinita respetando la radio en curso (o parecidas "limpias" si no hay una). */
    suspend fun more(vid: String): List<Remote> {
        val s = session
        if (s == null) {
            val raw = Online.radio(vid)
            return if (smart()) shapeRadio(RadioMode.SIMILAR, vid, "", "", raw, known(), ::blocked, true) else raw
        }
        if (s.mode == RadioMode.ARTIST && s.artist.isNotBlank()) return artistList(s.artist, s.artistId)
        return shapeRadio(s.mode, vid, s.artist, "", Online.radio(vid), known(), ::blocked, smart())
    }

    // ---------------------------------------------------------------- arrancar
    private fun disabledMsg() = toast("Las radios están desactivadas (Ajustes > Artistas y radios)")

    private fun fail(e: Throwable, mode: String, artist: String) {
        if (e is NetBlocked) toast(e.message ?: "Conexión no permitida por el modo de consumo")
        else toast(when (mode) {
            RadioMode.ARTIST -> "No encontré más canciones de ${artist.ifBlank { "este artista" }}"
            else -> "No se pudo armar la radio. Probá de nuevo con conexión."
        })
    }

    private fun emptyMsg(mode: String, artist: String) = toast(when (mode) {
        RadioMode.ARTIST -> "No encontré canciones de ${artist.ifBlank { "este artista" }} para la radio"
        RadioMode.DISCOVER -> "No encontré artistas nuevos parecidos"
        else -> "No se pudo armar la radio"
    })

    /** Radio desde una canción. [mode] null = el modo por defecto de Ajustes. */
    fun startSong(id: String, title: String = "", artist: String = "", mode: String? = null) {
        if (!enabled) { disabledMsg(); return }
        val (t0, a0) = seedInfo(id)
        val t = title.ifBlank { t0 }; val a = artist.ifBlank { a0 }
        val want = mode ?: defaultMode()
        toast("Armando radio…")
        App.scope.launch {
            try {
                val (list, used) = songList(id, t, a, want)
                if (list.isEmpty()) { emptyMsg(used, a); return@launch }
                if (used != want) toast("Casi no hay artistas nuevos: te armé una radio de canciones parecidas")
                val sess = Session(used, a, null)
                withContext(Dispatchers.Main) { PlayerController.playRadio(id, list, sess) }
            } catch (e: Exception) { if (e is kotlinx.coroutines.CancellationException) throw e; fail(e, want, a) }
        }
    }

    /** Radio desde un artista (sus canciones, otros parecidos o artistas nuevos). */
    fun startArtist(name: String, browseId: String? = null, mode: String? = null) {
        if (!enabled) { disabledMsg(); return }
        val want = mode ?: defaultMode()
        toast("Armando radio de $name…")
        App.scope.launch {
            try {
                val own = artistList(name, browseId)
                val list: List<Remote>
                var used = want
                if (want == RadioMode.ARTIST) list = own
                else {
                    val seed = own.firstOrNull() ?: run { emptyMsg(RadioMode.ARTIST, name); return@launch }
                    val (l, u) = songList(seed.id, seed.title, name, want)
                    used = u
                    // arranca con un par de temas del artista y sigue con la radio pedida
                    list = if (u == RadioMode.DISCOVER) l else (own.take(2) + l).distinctBy { it.id }
                }
                if (list.isEmpty()) { emptyMsg(used, name); return@launch }
                val sess = Session(used, name, browseId)
                withContext(Dispatchers.Main) { PlayerController.playRadioList(list, sess) }
            } catch (e: Exception) { if (e is kotlinx.coroutines.CancellationException) throw e; fail(e, want, name) }
        }
    }

    /** Radio desde un álbum: suena el álbum en su orden real y después sigue la radio del modo elegido. */
    fun startAlbum(tracks: List<Remote>, artist: String, mode: String? = null) {
        if (!enabled) { disabledMsg(); return }
        val playable = tracks.filter { it.id.length == 11 }
        if (playable.isEmpty()) { toast("Este álbum no tiene canciones para armar la radio"); return }
        val want = mode ?: defaultMode()
        toast("Armando radio del álbum…")
        App.scope.launch {
            try {
                val seed = playable.first()
                val (l, used) = if (want == RadioMode.ARTIST && artist.isNotBlank()) artistList(artist, null) to RadioMode.ARTIST
                else songList(seed.id, seed.title, artist, want)
                val have = playable.map { it.id }.toSet()
                val list = playable + l.filter { it.id !in have }
                val sess = Session(used, artist, null)
                withContext(Dispatchers.Main) { PlayerController.playRadioList(list, sess) }
            } catch (e: Exception) { if (e is kotlinx.coroutines.CancellationException) throw e; fail(e, want, artist) }
        }
    }
}
