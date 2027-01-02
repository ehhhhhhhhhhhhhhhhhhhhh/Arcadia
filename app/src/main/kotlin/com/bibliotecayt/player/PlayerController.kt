package com.bibliotecayt.player

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.bibliotecayt.App
import com.bibliotecayt.data.Undo
import com.bibliotecayt.data.Feedback
import com.bibliotecayt.data.orderAfterShuffleOff
import com.bibliotecayt.data.LibSong
import com.bibliotecayt.data.Online
import com.bibliotecayt.data.Reco
import com.bibliotecayt.data.Radios
import com.bibliotecayt.data.Remote
import com.bibliotecayt.data.Store
import com.bibliotecayt.data.Track
import com.bibliotecayt.data.toRemote
import com.bibliotecayt.data.trackKey
import com.bibliotecayt.data.uriOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.bibliotecayt.data.NetPolicy
import com.bibliotecayt.data.PlayerBg
import com.bibliotecayt.ui.CoverTonesStore
import java.io.File

/** Puente entre la UI y el PlaybackService. Todo el estado es observable por Compose. */
object PlayerController {
    /** Máximo de canciones que se mandan de una vez al servicio (listas enormes tardaban y podían fallar). */
    private const val CAP = 400

    private var controller: MediaController? = null
    private var connecting = false
    private val pending = mutableListOf<(MediaController) -> Unit>()

    var hasItem by mutableStateOf(false); private set
    var isPlaying by mutableStateOf(false); private set
    /** true mientras la canción está cargando (se pidió reproducir pero todavía no suena): la UI muestra una ruedita. */
    var buffering by mutableStateOf(false); private set
    /** Precargar la siguiente / extender la cola recién cuando la canción pedida ya suena, para que no compitan por la red. */
    private var pendingWarm = false
    var shuffle by mutableStateOf(false); private set
    var repeatMode by mutableStateOf(Player.REPEAT_MODE_OFF); private set
    var durationMs by mutableStateOf(0L); private set
    var currentId by mutableStateOf<String?>(null); private set
    var currentVideoId by mutableStateOf(""); private set
    var currentIndex by mutableStateOf(0); private set
    var queueVersion by mutableStateOf(0); private set
    var title by mutableStateOf(""); private set
    var artist by mutableStateOf(""); private set
    var album by mutableStateOf(""); private set
    var artwork by mutableStateOf<Uri?>(null); private set
    var speed by mutableStateOf(1f); private set
    var sleepAt by mutableStateOf(0L); private set
    var sleepEnd by mutableStateOf(false); private set
    private var sleepJob: Job? = null
    private var originalOrder: List<String> = emptyList()   // orden antes de mezclar (para volver a desordenar)
    /** true mientras se buscan más canciones para la cola infinita (la cola muestra una ruedita de carga). */
    var extending by mutableStateOf(false); private set

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (events.contains(Player.EVENT_TIMELINE_CHANGED)) queueVersion++
            sync(player)
            // La canción que pediste ya está lista: recién ahora se precarga la siguiente y se piden más (no antes, para no
            // competir por la red con lo que estás esperando).
            if (pendingWarm && player.playbackState == Player.STATE_READY) {
                pendingWarm = false
                warmNext(player)
                controller?.let { maybeExtend(it) }
            } else if (!pendingWarm) {
                // la canción actual manda: si se queda sin buffer, la precarga de la siguiente le deja la red y se reanuda cuando se estabilice
                if (player.playbackState == Player.STATE_BUFFERING && player.playWhenReady) com.bibliotecayt.player.Prefetcher.cancelAll(yieldToPlayback = true)
                else if (player.playbackState == Player.STATE_READY && com.bibliotecayt.player.Prefetcher.yielded) { warmNext(player) }
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (mediaItem == null) return
            val c = controller ?: return
            if (sleepEnd && reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) { c.pause(); sleepEnd = false }
            pendingWarm = true
            // trabajos de la canción anterior que ya no sirven: se cortan y la canción nueva pasa al primer lugar
            mediaItem.mediaId.takeIf { it.startsWith("yt:") }?.removePrefix("yt:")?.let { com.bibliotecayt.player.Prefetcher.onBecameCurrent(it) }
            if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) { com.bibliotecayt.player.Prefetcher.cancelAll(); StreamResolver.cancelAhead(keepId = mediaItem.mediaId.removePrefix("yt:")) }
            preloadTones(c)
            // las descargadas no empiezan con "yt:": el id de YouTube viene en los extras
            (mediaItem.mediaMetadata.extras?.getString("vid")?.takeIf { it.length == 11 }
                ?: mediaItem.mediaId.removePrefix("yt:").takeIf { it.length == 11 })?.let {
                com.bibliotecayt.data.Enrich.onPlay(it, mediaItem.mediaMetadata.title?.toString().orEmpty(), mediaItem.mediaMetadata.artist?.toString().orEmpty())
            }
            mediaItem.mediaMetadata.let { m ->
                com.bibliotecayt.data.LyricsAuto.request(mediaItem.mediaId, m.title?.toString().orEmpty(), m.artist?.toString().orEmpty(), m.albumTitle?.toString(), 0L)
                com.bibliotecayt.data.AlbumAuto.onPlay(m.albumTitle?.toString(), m.artist?.toString().orEmpty())
                com.bibliotecayt.data.SavedAlbums.trigger(com.bibliotecayt.data.SaveTrigger.SONG_PLAYED, m.albumTitle?.toString(), m.artist?.toString().orEmpty(), m.artworkUri?.toString())
            }
        }
    }

    /** Calcula de antemano los colores de fondo de la canción actual y de la siguiente (el reproductor no parpadea al abrirse ni al pasar de tema). */
    private fun preloadTones(c: Player) {
        if (!PlayerBg.usesCover(PlayerBg.valid(App.settings.playerBgMode))) return
        CoverTonesStore.preload(c.currentMediaItem?.mediaMetadata?.artworkUri?.toString())
        val n = c.nextMediaItemIndex
        if (n != C.INDEX_UNSET && !NetPolicy.reduceVisuals()) CoverTonesStore.preload(c.getMediaItemAt(n).mediaMetadata.artworkUri?.toString())
    }

    fun connect(ctx: Context) {
        // No iniciar una segunda conexión si el controlador ya está conectado.
        if (connecting || controller != null) return
        connecting = true
        try {
            val token = SessionToken(ctx, ComponentName(ctx, PlaybackService::class.java))
            val future = MediaController.Builder(ctx, token).buildAsync()
            future.addListener({
                try {
                    val c = future.get()
                    controller = c
                    if (c.mediaItemCount > 0) {
                        shuffle = com.bibliotecayt.player.PlayState.shuffle
                        originalOrder = com.bibliotecayt.player.PlayState.order
                    }
                    c.addListener(listener)
                    sync(c)
                    preloadTones(c)

                    // Vaciar la cola antes de ejecutarla: un comando fallido no debe bloquear los siguientes.
                    val waiting = pending.toList()
                    pending.clear()
                    waiting.forEach { command ->
                        runCatching { command(c) }
                            .onFailure { com.bibliotecayt.data.CrashLog.record("Comando pendiente del reproductor", it) }
                    }
                } catch (e: Throwable) {
                    controller = null
                    com.bibliotecayt.data.CrashLog.record("No se pudo conectar con el servicio de reproducción", e)
                } finally {
                    // Si falla la conexión, el próximo comando puede volver a intentarlo.
                    connecting = false
                }
            }, ContextCompat.getMainExecutor(ctx))
        } catch (e: Throwable) {
            connecting = false
            controller = null
            com.bibliotecayt.data.CrashLog.record("No se pudo iniciar la conexión con el servicio de reproducción", e)
        }
    }

    private fun ctl(block: (MediaController) -> Unit) {
        val c = controller
        if (c != null) block(c) else { pending.add(block); connect(App.instance) }
    }

    private fun sync(p: Player) {
        isPlaying = p.isPlaying
        buffering = p.playWhenReady && p.mediaItemCount > 0 && (p.playbackState == Player.STATE_BUFFERING || p.playbackState == Player.STATE_IDLE)
        repeatMode = p.repeatMode
        durationMs = p.duration.coerceAtLeast(0L)
        speed = p.playbackParameters.speed
        currentIndex = p.currentMediaItemIndex
        val m = p.currentMediaItem
        hasItem = m != null
        currentId = m?.mediaId
        currentVideoId = m?.mediaMetadata?.extras?.getString("vid") ?: ""
        title = m?.mediaMetadata?.title?.toString() ?: ""
        artist = m?.mediaMetadata?.artist?.toString() ?: ""
        album = m?.mediaMetadata?.albumTitle?.toString() ?: ""
        artwork = m?.mediaMetadata?.artworkUri
    }

    /**
     * Prepara lo que viene: resuelve la URL de las próximas 2 canciones de streaming (con yt-dlp en UNA sola ejecución si las vías
     * rápidas están caídas) y baja los primeros segundos de la siguiente. Antes solo se usaba la vía rápida: con esa vía cerrada
     * por YouTube no se precargaba NADA y cada canción esperaba a yt-dlp desde cero.
     */
    private fun warmNext(c: Player) {
        if (!App.settings.prefetch) return
        if (App.settings.prefetchWifiOnly && com.bibliotecayt.data.Net.isMetered()) return
        // las reglas del modo de consumo mandan: con "Ahorro"/"Ultra ahorro" no se precarga nada
        if (!com.bibliotecayt.data.NetPolicy.allowed(com.bibliotecayt.data.NetFeature.PREFETCH)) return
        val n = c.nextMediaItemIndex
        if (n == C.INDEX_UNSET) return
        val ids = (0 until c.mediaItemCount).map { c.getMediaItemAt(it).mediaId }
        val ahead = com.bibliotecayt.data.aheadIds(ids, n - 1, 2) { false }
        if (ahead.isEmpty()) return
        val first = ids[n].takeIf { it.startsWith("yt:") }?.removePrefix("yt:")
        App.scope.launch {
            // en cuanto la PRIMERA tiene enlace se empieza a bajar su cabecera, sin esperar a las que vienen detrás
            StreamResolver.warmAhead(ahead) { id ->
                if (id == first) com.bibliotecayt.player.Prefetcher.request(id, App.settings.prefetchMode == "full", App.settings.prefetchSeconds)
            }
            if (first != null) com.bibliotecayt.player.Prefetcher.request(first, App.settings.prefetchMode == "full", App.settings.prefetchSeconds)
        }
    }

    private fun extras(vid: String) = Bundle().apply { putString("vid", vid) }

    private fun toItem(t: Track): MediaItem = MediaItem.Builder()
        .setMediaId(t.id.toString())
        .setUri(uriOf(t.filePath))
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(t.title).setArtist(t.artist).setAlbumTitle(t.album)
                .setArtworkUri(t.thumbPath?.let { Uri.fromFile(File(it)) })
                .setExtras(extras(t.videoId)).build()
        ).build()

    private fun toItem(r: Remote): MediaItem = MediaItem.Builder()
        .setMediaId("yt:" + r.id)
        .setUri("ytstream:" + r.id)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(r.title).setArtist(r.artist).setAlbumTitle(r.album)
                .setArtworkUri(if (r.thumb.isBlank()) null else Uri.parse(r.thumb))
                .setExtras(extras(r.id)).build()
        ).build()

    private fun <T> window(list: List<T>, index: Int): Pair<List<T>, Int> {
        if (list.size <= CAP) return list to index.coerceIn(0, list.lastIndex)
        val from = (index - 30).coerceAtLeast(0).coerceAtMost(list.size - CAP)
        return list.subList(from, from + CAP) to (index - from)
    }

    private fun toItemSmart(r: Remote): MediaItem = Store.trackByVid.value[r.id]?.let { toItem(it) } ?: toItem(r)
    private fun itemId(r: Remote): String = Store.trackByVid.value[r.id]?.id?.toString() ?: ("yt:" + r.id)
    private fun <T> aroundShuffled(list: List<T>, index: Int): List<T> =
        listOf(list[index]) + list.filterIndexed { i, _ -> i != index }.shuffled()

    private fun start(items: List<MediaItem>, startIdx: Int, shuf: Boolean, original: List<String>): Unit {
        // Desde el mismo toque: la URL del audio se resuelve en paralelo mientras el servicio se conecta/prepara (antes recién
        // empezaba cuando el reproductor la pedía). Si la canción es un archivo local no hace nada.
        items.getOrNull(startIdx)?.localConfiguration?.uri?.takeIf { it.scheme == "ytstream" }
            ?.let { StreamResolver.warm(it.schemeSpecificPart.trim('/')) }
        startNow(items, startIdx, shuf, original)
    }

    private fun startNow(items: List<MediaItem>, startIdx: Int, shuf: Boolean, original: List<String>) = ctl { c ->
        shuffle = shuf
        originalOrder = original
        PlayState.saveShuffle(shuf, original)
        c.shuffleModeEnabled = false
        c.setMediaItems(items, startIdx, 0L)
        c.prepare(); c.play()
    }

    /** Reproduce archivos de la biblioteca. shuffleOn: mezcla toda la lista (botones "Aleatorio"). */
    fun play(tracks: List<Track>, index: Int, shuffleOn: Boolean = false) {
        if (tracks.isEmpty()) return
        Radios.session = null
        if (shuffleOn) {
            start(tracks.shuffled().take(CAP).map { toItem(it) }, 0, true, tracks.take(CAP).map { it.id.toString() })
        } else {
            val (w, st) = window(tracks, index)
            start(w.map { toItem(it) }, st, false, w.map { it.id.toString() })
        }
    }

    /** Toque en una canción: respeta "tocar reproduce toda la lista" y el modo aleatorio activo. */
    fun playTap(tracks: List<Track>, index: Int) {
        if (tracks.isEmpty()) return
        Radios.session = null
        val i = index.coerceIn(0, tracks.lastIndex)
        val t = tracks[i]
        when {
            !App.settings.tapPlaysList -> start(listOf(toItem(t)), 0, shuffle, listOf(t.id.toString()))
            shuffle -> start(aroundShuffled(tracks, i).take(CAP).map { toItem(it) }, 0, true, window(tracks, i).first.map { it.id.toString() })
            else -> play(tracks, i, false)
        }
    }

    /** Canciones de la nube o de una playlist (si ya está descargada suena el archivo local: no gasta datos). */
    fun playRemote(list: List<Remote>, index: Int, shuffleOn: Boolean = false, single: Boolean = !App.settings.tapPlaysList) {
        if (list.isEmpty()) return
        Radios.session = null                       // una lista normal corta la radio en curso
        val i = index.coerceIn(0, list.lastIndex)
        if (shuffleOn) {
            start(list.shuffled().take(CAP).map { toItemSmart(it) }, 0, true, list.take(CAP).map { itemId(it) })
        } else if (shuffle && !single) {
            start(aroundShuffled(list, i).take(CAP).map { toItemSmart(it) }, 0, true, window(list, i).first.map { itemId(it) })
        } else if (single) {
            start(listOf(toItemSmart(list[i])), 0, shuffle, listOf(itemId(list[i])))
        } else {
            val (w, st) = window(list, i)
            start(w.map { toItemSmart(it) }, st, false, w.map { itemId(it) })
        }
    }

    private fun addAfterCurrent(c: MediaController, items: List<MediaItem>) {
        if (c.mediaItemCount == 0) { c.setMediaItems(items); c.prepare(); c.play() }
        else c.addMediaItems(c.currentMediaItemIndex + 1, items)
    }

    fun playNextTracks(t: List<Track>) = ctl { Feedback.pop(Feedback.Kind.NEXT); addAfterCurrent(it, t.map { x -> toItem(x) }) }
    fun playNextRemote(r: Remote) = ctl { Feedback.pop(Feedback.Kind.NEXT); addAfterCurrent(it, listOf(toItemSmart(r))) }
    fun enqueueTracks(t: List<Track>) = ctl { c -> Feedback.pop(Feedback.Kind.QUEUE);
        val items = t.map { toItem(it) }
        if (c.mediaItemCount == 0) { c.setMediaItems(items); c.prepare(); c.play() } else c.addMediaItems(items)
    }
    fun enqueue(r: Remote) = ctl { c -> Feedback.pop(Feedback.Kind.QUEUE);
        c.addMediaItem(toItemSmart(r))
        if (c.mediaItemCount == 1) { c.prepare(); c.play() }
    }

    // ---------- aleatorio: mezcla las SIGUIENTES y deja sonando la actual ----------
    fun toggleShuffle() = ctl { c ->
        val cur = c.currentMediaItemIndex
        val n = c.mediaItemCount
        if (!shuffle) {
            shuffle = true
            originalOrder = (0 until n).map { c.getMediaItemAt(it).mediaId }
            if (cur + 1 < n) c.replaceMediaItems(cur + 1, n, (cur + 1 until n).map { c.getMediaItemAt(it) }.shuffled())
        } else {
            shuffle = false
            if (cur + 1 < n) {
                val rest = (cur + 1 until n).map { c.getMediaItemAt(it) }
                val byId = rest.groupBy { it.mediaId }.mapValues { ArrayDeque(it.value) }      // una canción repetida en la cola no se pierde
                val order = orderAfterShuffleOff(rest.map { it.mediaId }, originalOrder, c.currentMediaItem?.mediaId)
                val sorted = order.mapNotNull { byId[it]?.removeFirstOrNull() }
                c.replaceMediaItems(cur + 1, n, if (sorted.size == rest.size) sorted else rest)
            }
        }
        PlayState.saveShuffle(shuffle, originalOrder)
    }

    // ---------- cola infinita: al acercarse al final se agregan canciones parecidas ----------
    /** La cola pide más canciones (por ejemplo al llegar al final de la lista de la cola). */
    fun loadMore() = ctl { maybeExtend(it, force = true) }

    private fun maybeExtend(c: MediaController, force: Boolean = false) {
        val s = App.settings
        if (s.infiniteQueue == "off" || extending) return
        if (!force && c.mediaItemCount - c.currentMediaItemIndex - 1 > 2) return
        val cur = c.currentMediaItem ?: return
        if (s.infiniteQueue == "cloud" && !cur.mediaId.startsWith("yt:")) return
        val vid = cur.mediaMetadata.extras?.getString("vid") ?: return
        if (vid.length != 11) return
        extending = true
        App.scope.launch {
            val more = runCatching { Radios.more(vid) }.getOrDefault(emptyList())
            withContext(Dispatchers.Main) {
                val cc = controller
                if (cc != null && more.isNotEmpty()) {
                    val have = queue().mapNotNull { it.mediaMetadata.extras?.getString("vid") }.toSet()
                    val fresh = more.filter { it.id !in have && Reco.allowed(it) }.take(15)
                    if (fresh.isNotEmpty()) {
                        cc.addMediaItems(fresh.map { toItemSmart(it) })
                        val limit = s.queueLimit
                        while (limit > 0 && cc.mediaItemCount > limit && cc.currentMediaItemIndex > 0) cc.removeMediaItem(0)
                    }
                }
                extending = false
            }
        }
    }

    /** Reproduce una lista de tu biblioteca (descargadas o de la nube). */
    fun playSongs(list: List<LibSong>, index: Int, shuffleOn: Boolean = false) {
        if (list.isEmpty()) return
        playRemote(list.map { it.toRemote() }, index, shuffleOn)
    }

    /**
     * Radio de una canción. Si ya está sonando esa canción NO se reinicia: sigue donde iba y solo se reemplaza
     * lo que viene después por canciones parecidas. Si es otra canción, arranca con ella y sigue la radio.
     */
    fun playRadio(seedId: String, radio: List<Remote>, session: Radios.Session? = null) = ctl { c ->
        Radios.session = session
        val rest = radio.filter { it.id != seedId }
        if (c.currentMediaItem?.mediaMetadata?.extras?.getString("vid") == seedId) {
            val cur = c.currentMediaItemIndex
            val items = rest.take(CAP).map { toItemSmart(it) }
            if (cur + 1 < c.mediaItemCount) c.replaceMediaItems(cur + 1, c.mediaItemCount, items) else c.addMediaItems(items)
            shuffle = false
            originalOrder = (0 until c.mediaItemCount).map { c.getMediaItemAt(it).mediaId }
            PlayState.saveShuffle(false, originalOrder)
        } else {
            val seed = radio.firstOrNull { it.id == seedId }
            val list = (if (seed != null) listOf(seed) + rest else rest).take(CAP)
            if (list.isNotEmpty()) start(list.map { toItemSmart(it) }, 0, false, list.map { itemId(it) })
        }
    }

    /** Radio sin canción de origen (de un artista o de un álbum): suena la lista completa desde el principio. */
    fun playRadioList(list: List<Remote>, session: Radios.Session?) {
        if (list.isEmpty()) return
        Radios.session = session
        val l = list.take(CAP)
        start(l.map { toItemSmart(it) }, 0, false, l.map { itemId(it) })
    }

    /**
     * Saca de la cola las canciones que se borraron. Si estaba sonando una, ExoPlayer pasa solo a la siguiente
     * (antes la app se cortaba o se quedaba tildada). Se llama en el hilo principal.
     */
    fun removeSongs(vids: Set<String>, mediaIds: Set<String>) {
        val c = controller ?: return
        for (i in c.mediaItemCount - 1 downTo 0) {
            val m = c.getMediaItemAt(i)
            val vid = m.mediaMetadata.extras?.getString("vid") ?: ""
            if ((vid.isNotBlank() && vid in vids) || m.mediaId in mediaIds) c.removeMediaItem(i)
        }
    }

    fun queue(): List<MediaItem> {
        val c = controller ?: return emptyList()
        return (0 until c.mediaItemCount).map { c.getMediaItemAt(it) }
    }

    fun shuffleNow(): Boolean = controller?.shuffleModeEnabled ?: false
    fun repeatNow(): Int = controller?.repeatMode ?: Player.REPEAT_MODE_OFF

    /** Carga una cola guardada como la cola real (canción, posición y repetición como estaban). */
    fun loadSaved(list: List<Remote>, index: Int, posMs: Long, repeat: Int) {
        if (list.isEmpty()) return
        playRemote(list, index.coerceIn(0, list.lastIndex), false, single = false)
        ctl { it.repeatMode = repeat }
        if (posMs > 3_000L) android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ controller?.seekTo(posMs) }, 700)
    }

    fun skipTo(i: Int) = ctl { it.seekToDefaultPosition(i); it.play() }
    fun moveQueue(from: Int, to: Int) = ctl { it.moveMediaItem(from, to) }
    /** Saca la canción [i] de la cola y deja un aviso para deshacer (la vuelve a poner en el mismo lugar). */
    fun removeFromQueue(i: Int) = ctl { c ->
        val item = if (i in 0 until c.mediaItemCount) c.getMediaItemAt(i) else null
        c.removeMediaItem(i)
        if (item != null) Undo.offer("Se quitó de la cola «${item.mediaMetadata.title ?: "canción"}»") {
            ctl { it.addMediaItem(i.coerceIn(0, it.mediaItemCount), item) }
        }
    }
    private var fadeJob: Job? = null

    /** Play/pausa. Con el ajuste activo, al pausar el volumen baja en unos 0,3 s; tocar play durante el fundido lo cancela y sigue sonando. */
    fun toggle() = ctl { c ->
        if (fadeJob?.isActive == true) {                       // se arrepintió: sigue sonando
            fadeJob?.cancel(); c.volume = 1f
        } else if (c.isPlaying) {
            if (App.settings.pauseFade) fadePause(c) else c.pause()
        } else {
            c.volume = 1f; c.play()
        }
    }

    private fun fadePause(c: MediaController) {
        fadeJob?.cancel()
        fadeJob = App.scope.launch(Dispatchers.Main) {
            val steps = 8
            try {
                for (i in 1..steps) { c.volume = 1f - i / steps.toFloat(); delay(36) }
                c.pause()
            } finally { c.volume = 1f }          // también si se cancela: nunca queda el volumen en cero
        }
    }
    fun pause() { controller?.pause() }
    fun next() = ctl { it.seekToNext() }
    fun prev() = ctl { it.seekToPrevious() }
    fun seekTo(ms: Long) { controller?.seekTo(ms) }
    fun seekBy(deltaMs: Long) { controller?.let { it.seekTo((it.currentPosition + deltaMs).coerceAtLeast(0L)) } }
    fun position(): Long = controller?.currentPosition ?: 0L
    /**
     * Cambia la velocidad de reproducción.
     * OJO: no se puede llamar `setSpeed`: la propiedad `speed` ya genera `setSpeed(float)` en la JVM
     * y chocaría ("Platform declaration clash"). El estado `speed` se refresca solo desde sync().
     */
    fun updateSpeed(v: Float) {
        val s = v.coerceIn(0.25f, 4f)
        speed = s // actualización inmediata de la UI; sync() la confirma con el valor real del reproductor
        ctl { it.setPlaybackSpeed(s) }
    }
    fun cycleRepeat() = ctl {
        it.repeatMode = when (it.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }
    fun stopAll() { controller?.run { stop(); clearMediaItems() } }

    fun sleepIn(minutes: Int) {
        cancelSleep()
        sleepAt = System.currentTimeMillis() + minutes * 60_000L
        sleepJob = MainScope().launch {
            // Un solo despertar largo en vez de uno por segundo (la cuenta regresiva que se ve sale de sleepAt, no de este bucle).
            // Tope de 30 s por si el reloj de espera se atrasa con el celular dormido.
            while (true) {
                val left = sleepAt - System.currentTimeMillis()
                if (left <= 0) break
                delay(minOf(left, 30_000L))
            }
            pause(); sleepAt = 0L
        }
    }
    fun sleepAfterTrack() { cancelSleep(); sleepEnd = true }
    fun cancelSleep() { sleepJob?.cancel(); sleepAt = 0L; sleepEnd = false }
}
