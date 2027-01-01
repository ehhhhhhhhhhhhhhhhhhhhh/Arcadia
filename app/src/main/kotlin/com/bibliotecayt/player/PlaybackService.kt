package com.bibliotecayt.player

import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.snapshotFlow
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.bibliotecayt.App
import com.bibliotecayt.MainActivity
import com.bibliotecayt.R
import com.bibliotecayt.widget.PlayerWidgets
import com.bibliotecayt.data.AudioError
import com.bibliotecayt.data.ErrorSignals
import com.bibliotecayt.data.FailKind
import com.bibliotecayt.data.RecoverDecision
import com.bibliotecayt.data.classifyAudioError
import com.bibliotecayt.data.playMetrics
import com.bibliotecayt.data.toFailKind
import com.bibliotecayt.data.Net
import com.bibliotecayt.data.CrashLog
import com.bibliotecayt.data.NetBlocked
import com.bibliotecayt.data.NetFeature
import com.bibliotecayt.data.NetPolicy
import com.bibliotecayt.data.Security
import com.bibliotecayt.data.RecoverAction
import com.bibliotecayt.data.StallVerdict
import com.bibliotecayt.data.OFFLINE_GIVEUP_MS
import com.bibliotecayt.data.recoverStep
import com.bibliotecayt.data.shouldResetAttempts
import com.bibliotecayt.data.stallVerdict
import com.bibliotecayt.data.PlayLog
import com.bibliotecayt.data.PrevAction
import com.bibliotecayt.data.prevAction
import com.bibliotecayt.data.Played
import com.bibliotecayt.data.Playlists
import com.bibliotecayt.data.Remote
import com.bibliotecayt.data.Store
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Reproduce en segundo plano. Tocar la notificación abre la app; incluye botón ♥ y recuperación automática de trabas. */
@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private lateinit var player: ExoPlayer
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main + com.bibliotecayt.data.CrashLog.handler)
    private val handler = Handler(Looper.getMainLooper())
    private val retries = HashMap<String, Int>()
    private val localFallback = HashSet<String>()     // descargadas que no se pudieron leer y ya se pasaron a reproducir en línea
    private var recoverPending: Runnable? = null   // reintento programado (con espera); se cancela al cambiar de canción
    private var bufferingSince = 0L                // desde cuándo carga (reloj del sistema)
    private var lastProgressAt = 0L                // última vez que el buffer creció
    private var lastBuffered = 0L
    private var everReady = false                  // la canción actual ya llegó a sonar (cortes a mitad de canción ≠ arranque)
    private var offlineSince = 0L
    private var recStartedAt = 0L                  // cuándo empezó la recuperación en curso (para medir cuánto tardó)
    private var recLabel = ""
    private val likeCmd = SessionCommand(LIKE_ACTION, Bundle.EMPTY)
    private var listenedMs = 0L          // tiempo escuchado de la canción actual (para contar la reproducción)
    private var counted = false
    private var saveQueueJob: Runnable? = null

    private fun attrs() = AudioAttributes.Builder().setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).setUsage(C.USAGE_MEDIA).build()

    private val callback = object : MediaSession.Callback {
        override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult {
            val cmds = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon().add(likeCmd).build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session).setAvailableSessionCommands(cmds).build()
        }

        /**
         * Si Android cerró el proceso, el botón de reproducir de los auriculares, el Bluetooth, la pantalla de bloqueo o la
         * notificación vuelven a levantar el servicio con la cola y el segundo guardados.
         */
        override fun onPlaybackResumption(session: MediaSession, controller: MediaSession.ControllerInfo): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val r = PlayState.restore() ?: return Futures.immediateFailedFuture(UnsupportedOperationException("Sin cola guardada"))
            return Futures.immediateFuture(MediaSession.MediaItemsWithStartPosition(r.items, r.index, r.posMs))
        }

        override fun onCustomCommand(
            session: MediaSession, controller: MediaSession.ControllerInfo, customCommand: SessionCommand, args: Bundle
        ): ListenableFuture<SessionResult> {
            if (customCommand.customAction == LIKE_ACTION) {
                likeCurrent()
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }
            return super.onCustomCommand(session, controller, customCommand, args)
        }
    }

    override fun onCreate() {
        super.onCreate()
        val local = DefaultDataSource.Factory(this)
        val stream = MediaCache.streamFactory()
        Thread({ MediaCache.sweepNonMedia() }, "cache-sweep").apply { isDaemon = true; priority = Thread.MIN_PRIORITY }.start()
        val router = DataSource.Factory { RouterDataSource(stream.createDataSource(), local.createDataSource()) }

        // Prioridad: que no se corte. Empieza a sonar con ~1,5 s cargado y, si se vacía el buffer, espera ~4 s antes de seguir
        // (los datos que se bajan son los mismos; solo cambia cuánto se acumula antes de arrancar y después de un corte).
        // 6.4: el reproductor sigue pidiendo y guardando la canción ENTERA mientras suena (4–8 min por delante; el audio comprimido pesa unos
        // pocos MB). Así el tramo guardado nunca es un límite y un problema posterior con el enlace casi nunca llega a oírse.
        // Con ahorro de datos (el modo de consumo no permite precargar) se acota a 60 s. Se aplica al abrir la app.
        val bp = com.bibliotecayt.data.bufferPlan(progressive = NetPolicy.allowed(NetFeature.PREFETCH))
        val load = DefaultLoadControl.Builder().setBufferDurationsMs(bp.minMs, bp.maxMs, bp.startMs, bp.rebufferMs).build()

        player = ExoPlayer.Builder(this, ArcadiaRenderers(this))
            .setLoadControl(load)
            .setMediaSourceFactory(DefaultMediaSourceFactory(router))
            .setAudioAttributes(attrs(), App.settings.audioFocus)
            .setHandleAudioBecomingNoisy(App.settings.pauseOnUnplug)
            .build()

        // Sin esto, con la pantalla apagada Android duerme la CPU y el Wi-Fi y el streaming se corta «después de un rato»
        // aunque la app no tenga restricciones de batería. Solo mientras suena (se suelta solo al pausar).
        player.setWakeMode(C.WAKE_MODE_NETWORK)

        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        // "Anterior" (notificación, auriculares, pantalla): si ya sonaron más de N segundos reinicia la canción; si no, va a la anterior.
        // N se elige en Ajustes → Reproductor (0 = siempre la anterior).
        val sessionPlayer = object : androidx.media3.common.ForwardingPlayer(player) {
            override fun seekToPrevious() {
                when (prevAction(currentPosition, App.settings.prevRestartSec, hasPreviousMediaItem())) {
                    PrevAction.PREVIOUS -> seekToPreviousMediaItem()
                    PrevAction.RESTART -> seekTo(0L)
                }
            }
        }
        session = MediaSession.Builder(this, sessionPlayer).setSessionActivity(open).setCallback(callback).build()

        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this).setChannelId(CHANNEL).setChannelName(R.string.playback_channel).build()
                .also { it.setSmallIcon(R.drawable.ic_notification) }
        )

        // Vuelve a dejar la cola como estaba al cerrar la app (en pausa, en el mismo segundo)
        PlayState.restore()?.let { r ->
            player.setMediaItems(r.items, r.index, r.posMs)
            player.repeatMode = r.repeat
            player.playWhenReady = false
            player.prepare()
        }

        player.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                // Si falla una canción DESCARGADA queda el motivo real en el diagnóstico (Ajustes > Copia y mantenimiento > Ver diagnóstico)
                if (player.currentMediaItem?.mediaId?.startsWith("yt:") == false) {
                    CrashLog.record("Archivo descargado no reproducible (${error.errorCodeName})", error)
                }
                // Si fue el modo de consumo el que no dejó conectar, no se reintenta ni se salta de canción: se avisa y se pausa.
                val blocked = generateSequence<Throwable>(error) { it.cause }.filterIsInstance<NetBlocked>().firstOrNull()
                if (blocked != null) {
                    player.pause()
                    com.bibliotecayt.data.toast(blocked.message ?: "Conexión no permitida por el modo de consumo")
                    return
                }
                val audioErr = classifyError(error)
                val vidErr = player.currentMediaItem?.mediaId?.removePrefix("yt:").orEmpty()
                generateSequence<Throwable>(error) { it.cause }.filterIsInstance<HttpDataSource.InvalidResponseCodeException>().firstOrNull()
                    ?.let { playMetrics.httpError(vidErr, it.responseCode) }
                playMetrics.retry(vidErr)
                if (audioErr != AudioError.NETWORK && audioErr != AudioError.TIMEOUT) CrashLog.record("Reproducción: ${audioErr.label} (${error.errorCodeName})", error)
                handleFailure(audioErr, hasFormatChange(error), generateSequence<Throwable>(error) { it.cause }.take(8).any { it is ResolveFailed })
            }

            override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) = scheduleSaveQueue()
            override fun onRepeatModeChanged(repeatMode: Int) = scheduleSaveQueue()

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) {
                    offlineSince = 0L; PlaybackStatus.clear()
                    val vid = player.currentMediaItem?.mediaId?.removePrefix("yt:").orEmpty()
                    val now = SystemClock.elapsedRealtime()
                    playMetrics.firstSound(vid, now)
                    if (recStartedAt > 0L) { playMetrics.recovered(vid, recLabel, now - recStartedAt); recStartedAt = 0L }
                }
                if (!isPlaying) PlayState.savePosition(player)
                PlayerWidgets.refresh(this@PlaybackService, player)
            }

            override fun onPlaybackStateChanged(state: Int) {
                handler.removeCallbacks(watchdog)
                if (state == Player.STATE_BUFFERING) player.currentMediaItem?.mediaId?.removePrefix("yt:")?.let { playMetrics.preparing(it, SystemClock.elapsedRealtime()) }
                if (state == Player.STATE_READY) {
                    player.currentMediaItem?.mediaId?.removePrefix("yt:")?.let { playMetrics.ready(it, SystemClock.elapsedRealtime()) }
                    everReady = true
                    offlineSince = 0L
                    // Los intentos NO se reponen acá (si no, una canción que arranca y vuelve a fallar reintentaría para siempre):
                    // se reponen tras escuchar un rato seguido (ver el contador de cada segundo).
                    recoverPending?.let { handler.removeCallbacks(it) }
                    if (!PlaybackStatus.waitingUser) PlaybackStatus.clear()
                }
                // Si queda "cargando" sin avanzar, se reintenta. Se mira el avance del buffer, no solo el reloj:
                // un arranque lento que va cargando, o un enlace que todavía se está resolviendo, no es una falla.
                if (state == Player.STATE_BUFFERING && player.playWhenReady) {
                    val now = SystemClock.elapsedRealtime()
                    bufferingSince = now; lastProgressAt = now; lastBuffered = player.bufferedPosition
                    handler.postDelayed(watchdog, WATCH_EVERY_MS)
                }
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                updateLikeButton()
                listenedMs = 0L
                counted = false
                retries.clear(); everReady = false; offlineSince = 0L; recStartedAt = 0L
                mediaItem?.mediaId?.removePrefix("yt:")?.let { playMetrics.requested(it, SystemClock.elapsedRealtime()) }
                recoverPending?.let { handler.removeCallbacks(it) }
                PlaybackStatus.clear()
                if (mediaItem != null) markStarted(mediaItem)
                com.bibliotecayt.data.FroomNotify.check()
                scheduleSaveQueue()
                PlayerWidgets.refresh(this@PlaybackService, player)
            }

            override fun onMediaMetadataChanged(mediaMetadata: androidx.media3.common.MediaMetadata) =
                PlayerWidgets.refresh(this@PlaybackService, player)
        })

        // Cada segundo: cuenta el tiempo escuchado y guarda el segundo en el que vas
        scope.launch {
            var tick = 0
            while (true) {
                kotlinx.coroutines.delay(1000)
                if (!player.isPlaying) continue
                listenedMs += 1000
                if (retries.isNotEmpty() && shouldResetAttempts(listenedMs)) retries.clear()   // ya suena bien: vuelve a tener todos sus intentos
                val dur = player.duration.takeIf { it > 0 } ?: 0L
                val need = if (dur > 0) minOf(30_000L, maxOf(5_000L, dur / 2)) else 30_000L
                if (!counted && listenedMs >= need) { counted = true; player.currentMediaItem?.let { countPlay(it, dur) } }
                if (++tick % 5 == 0) PlayState.savePosition(player)
            }
        }

        // Widget «Letra» (portada + línea que suena): solo trabaja si hay uno colocado y suena algo
        scope.launch {
            while (true) {
                if (player.isPlaying && com.bibliotecayt.widget.LyricsWidgets.active(this@PlaybackService)) {
                    com.bibliotecayt.widget.LyricsWidgets.tick(this@PlaybackService, player); delay(500)
                } else delay(2500)
            }
        }
        // Entre canciones: el recorte del final, el fundido y la normalización los aplica la etapa de audio de Arcadia (GainProcessor)
        scope.launch { snapshotFlow { App.settings.transition }.collect { GainBus.trimTail = com.bibliotecayt.data.TransitionMode.trimSilence(it) } }
        scope.launch { snapshotFlow { App.settings.normalizeVolume }.collect { GainBus.normalize = it } }
        scope.launch {
            while (true) {
                val fadeMs = com.bibliotecayt.data.TransitionMode.fadeMs(App.settings.transition, App.settings.fadeSec)
                val trim = com.bibliotecayt.data.TransitionMode.trimSilence(App.settings.transition)
                if ((fadeMs > 0L || trim) && player.isPlaying) {
                    val pos = player.currentPosition
                    val dur = player.duration.takeIf { it > 0 } ?: 0L
                    GainBus.tail = com.bibliotecayt.data.inTailZone(pos, dur)
                    GainBus.edge = if (fadeMs > 0L) com.bibliotecayt.data.edgeFade(pos, dur, fadeMs) else 1f
                    delay(if (fadeMs > 0L) 120 else 500)
                } else { GainBus.edge = 1f; if (!trim) GainBus.tail = false; delay(if (fadeMs > 0L || trim) 200 else 1000) }   // al reanudar, el fundido vuelve enseguida
            }
        }
        PlaybackStatus.retryHook = { handler.post { manualRetry() } }
        scope.launch { snapshotFlow { App.settings.pauseOnUnplug }.collect { player.setHandleAudioBecomingNoisy(it) } }
        scope.launch { snapshotFlow { App.settings.audioFocus }.collect { player.setAudioAttributes(attrs(), it) } }
        scope.launch {
            combine(Store.likedIds, snapshotFlow { App.settings.notifLike }) { _, _ -> Unit }.collect { updateLikeButton(); PlayerWidgets.refreshAll(this@PlaybackService) }
        }
    }

    /** Vigila la carga: si pasa mucho tiempo sin que el buffer avance (ni se esté resolviendo el enlace), reintenta. */
    private val watchdog = object : Runnable {
        override fun run() {
            if (player.playbackState != Player.STATE_BUFFERING || !player.playWhenReady) return
            val item = player.currentMediaItem ?: return
            val now = SystemClock.elapsedRealtime()
            val buf = player.bufferedPosition
            if (buf > lastBuffered) { lastBuffered = buf; lastProgressAt = now }
            val resolving = item.mediaId.startsWith("yt:") && StreamResolver.isResolving(item.mediaId.removePrefix("yt:"))
            when (stallVerdict(now - lastProgressAt, now - bufferingSince, resolving, Net.hasNetwork(), everReady)) {
                StallVerdict.KEEP_WAITING -> {}
                StallVerdict.RETRY -> { lastProgressAt = now; handleFailure(AudioError.TIMEOUT); return }
                StallVerdict.WAIT_OFFLINE -> PlaybackStatus.info("Sin conexión. Sigo en cuanto vuelva la red…")
                StallVerdict.GIVE_UP_OFFLINE -> {
                    player.pause()
                    PlaybackStatus.stuck("Sin conexión. Dejé la reproducción en pausa; tocá Reintentar cuando vuelva la red.")
                    return
                }
            }
            handler.postDelayed(this, WATCH_EVERY_MS)
        }
    }

    /** Traduce el error de Media3 a lo que importa para decidir qué reintentar. */
    /** Clasificación central (ver ErrorClass.kt): un solo lugar decide qué pasó y qué hacer. */
    private fun classifyError(e: PlaybackException): AudioError {
        val chain = generateSequence<Throwable>(e) { it.cause }.take(8).toList()
        val http = chain.filterIsInstance<HttpDataSource.InvalidResponseCodeException>().firstOrNull()?.responseCode
        val cacheErr = chain.any { it is androidx.media3.datasource.cache.Cache.CacheException }
        val resolveErr = chain.any { it is ResolveFailed }
        return classifyAudioError(ErrorSignals(
            httpCode = http, playerCodeName = e.errorCodeName,
            message = chain.mapNotNull { it.message }.joinToString(" | "),
            fromExtraction = resolveErr, fromCache = cacheErr
        ))
    }

    private fun hasFormatChange(e: Throwable?): Boolean = generateSequence(e) { it.cause }.take(8).any { it is FormatChangedException }

    /** Reinicia la carga de la canción actual donde estaba (respeta si el usuario la dejó en pausa). */
    private fun reprepare() {
        // se conserva la posición: nunca se vuelve al principio de la canción por un reintento
        val idx = player.currentMediaItemIndex
        val pos = player.currentPosition.coerceAtLeast(0L)
        player.stop()
        player.prepare()
        if (pos > 1_000L) player.seekTo(idx, pos)
    }

    private fun postRecover(delayMs: Long, id: String, block: () -> Unit) {
        recoverPending?.let { handler.removeCallbacks(it) }
        val r = Runnable { if (player.currentMediaItem?.mediaId == id) block() }
        recoverPending = r
        handler.postDelayed(r, delayMs)
    }

    /**
     * Una canción falló (o quedó cargando de más): reintenta en escalera (mismo enlace → enlace nuevo → yt-dlp), avisa qué pasa
     * y solo pasa a la siguiente después de agotar los intentos, y nunca en silencio. Con el salto automático apagado espera al usuario.
     */
    private fun handleFailure(err: AudioError, formatChanged: Boolean = false, ladderExhausted: Boolean = false) {
        val kindIn = err.toFailKind()
        val item = player.currentMediaItem ?: return
        val id = item.mediaId
        val title = item.mediaMetadata.title?.toString() ?: ""
        val s = App.settings
        val online = Net.hasNetwork()
        // Una canción descargada cuyo archivo no se puede leer (borrado, carpeta sin permiso, archivo dañado) no se salta:
        // si hay conexión y se permite escuchar en la nube, suena en línea (una sola vez por canción) y se avisa.
        if (!id.startsWith("yt:")) {
            val vid = item.mediaMetadata.extras?.getString("vid").orEmpty()
            if (Security.isVideoId(vid) && online && NetPolicy.allowed(NetFeature.STREAM) && localFallback.add(id)) {
                PlaybackStatus.info("No se pudo leer el archivo descargado. La reproduzco en línea.")
                com.bibliotecayt.data.toast("No se pudo leer el archivo descargado. La reproduzco en línea.")
                val idx = player.currentMediaItemIndex
                player.replaceMediaItem(idx, item.buildUpon().setMediaId("yt:$vid").setUri("ytstream:$vid").build())
                StreamResolver.warm(vid)
                player.prepare()
                return
            }
        }
        val kind = when {
            !id.startsWith("yt:") -> FailKind.LOCAL_FILE
            !online && kindIn != FailKind.BAD_DATA -> FailKind.NETWORK
            else -> kindIn
        }
        val attempt = (retries[id] ?: 0) + 1
        // si ya fallaron TODAS las formas de conseguir el audio, se repite una sola vez: repetir más es esperar minutos para nada
        val tries = if (ladderExhausted && kind != FailKind.NETWORK) minOf(s.retryAttempts, 1) else s.retryAttempts
        val d0 = recoverStep(kind, attempt, tries, player.hasNextMediaItem(), s.autoSkipOnError, online, title)
        // el formato cambió: ya se limpió la caché y la URL nueva es buena: se reanuda con ella sin pedir otra
        val d = if (formatChanged && d0.action in setOf(RecoverAction.REFRESH_URL, RecoverAction.YTDLP))
            RecoverDecision(RecoverAction.RETRY_SAME, 0L, false, "Actualizando el formato de audio de $title…") else d0
        val vid = id.removePrefix("yt:")
        recStartedAt = SystemClock.elapsedRealtime(); recLabel = "${err.label} → ${d.action.name.lowercase()}"
        if (d.action != RecoverAction.WAIT_NETWORK) { retries[id] = attempt; offlineSince = 0L }
        when (d.action) {
            RecoverAction.RETRY_SAME -> {
                d.message?.let { PlaybackStatus.info(it) }
                if (d.purgeCache) MediaCache.removeSong(vid)
                postRecover(d.delayMs, id) { reprepare() }
            }
            RecoverAction.REFRESH_URL -> {
                d.message?.let { PlaybackStatus.info(it) }
                StreamResolver.invalidate(vid, useYtDlp = false)
                postRecover(d.delayMs, id) { reprepare() }
            }
            RecoverAction.YTDLP -> {
                d.message?.let { PlaybackStatus.info(it) }
                StreamResolver.invalidate(vid, useYtDlp = true, otherFormat = kind == FailKind.INCOMPATIBLE)
                if (d.purgeCache) MediaCache.removeSong(vid)       // solo si los datos guardados están corruptos
                postRecover(d.delayMs, id) { reprepare() }
            }
            RecoverAction.WAIT_NETWORK -> {
                val now = SystemClock.elapsedRealtime()
                if (offlineSince == 0L) offlineSince = now
                if (now - offlineSince >= OFFLINE_GIVEUP_MS) {
                    offlineSince = 0L
                    player.pause()
                    PlaybackStatus.stuck("Sin conexión. Dejé la reproducción en pausa; tocá Reintentar cuando vuelva la red.")
                } else {
                    d.message?.let { PlaybackStatus.info(it) }
                    postRecover(d.delayMs, id) { if (Net.hasNetwork()) reprepare() else handleFailure(AudioError.NETWORK) }
                }
            }
            RecoverAction.SKIP_NEXT -> {
                com.bibliotecayt.ui.Haptics.fire("confirm", "error")
                retries.remove(id)
                d.message?.let { com.bibliotecayt.data.toast(it) }
                player.seekToNextMediaItem(); player.prepare(); player.play()
            }
            RecoverAction.STOP -> {
                com.bibliotecayt.ui.Haptics.fire("confirm", "error")
                player.pause()
                PlaybackStatus.stuck(d.message ?: "No pude reproducir esta canción.")
            }
        }
    }

    /** "Reintentar" desde la pantalla: vuelve a empezar la canción actual con enlace nuevo y yt-dlp, con todos los intentos. */
    private fun manualRetry() {
        val item = player.currentMediaItem ?: return
        retries.clear(); offlineSince = 0L
        recoverPending?.let { handler.removeCallbacks(it) }
        PlaybackStatus.clear()
        if (item.mediaId.startsWith("yt:")) StreamResolver.invalidate(item.mediaId.removePrefix("yt:"), useYtDlp = true)
        reprepare(); player.play()
    }

    private fun scheduleSaveQueue() {
        saveQueueJob?.let { handler.removeCallbacks(it) }
        val r = Runnable { PlayState.saveQueue(player) }
        saveQueueJob = r
        handler.postDelayed(r, 1200)
    }

    /** Al empezar una canción: queda como "reproducida recientemente" (todavía no suma una reproducción). */
    private fun markStarted(m: MediaItem) {
        val md = m.mediaMetadata
        val vid = md.extras?.getString("vid")?.takeIf { it.isNotBlank() } ?: return
        val title = md.title?.toString() ?: return
        val artist = md.artist?.toString() ?: ""
        val th = md.artworkUri?.toString()
        val album = md.albumTitle?.toString()
        App.scope.launch {
            val d = App.db.dao()
            val now = System.currentTimeMillis()
            d.insertPlayed(Played(vid, title, artist, th, 0, now, album, 0L))
            d.touchLast(vid, now)
        }
    }

    /** Cuenta una reproducción cuando escuchaste lo suficiente (30 s o la mitad si es corta): suma al contador y al registro por fecha. */
    private fun countPlay(m: MediaItem, durMs: Long) {
        val md = m.mediaMetadata
        val vid = md.extras?.getString("vid")?.takeIf { it.isNotBlank() } ?: return
        val title = md.title?.toString() ?: return
        val artist = md.artist?.toString() ?: ""
        val th = md.artworkUri?.toString()
        val album = md.albumTitle?.toString()
        val dur = durMs / 1000
        App.scope.launch {
            val d = App.db.dao()
            val now = System.currentTimeMillis()
            d.insertPlayed(Played(vid, title, artist, th, 0, now, album, dur))
            d.bumpPlayed(vid, now)
            d.touchPlayedInfo(vid, album, dur)
            if (App.settings.logHistory) d.insertLog(PlayLog(videoId = vid, title = title, artist = artist, album = album, thumb = th, durationSec = dur, playedAt = now))
        }
    }

    // ---------- ♥ en la notificación ----------
    private fun currentRemote(): Remote? {
        val m = player.currentMediaItem ?: return null
        val vid = m.mediaMetadata.extras?.getString("vid")?.takeIf { it.isNotBlank() } ?: return null
        val md = m.mediaMetadata
        return Remote(vid, md.title?.toString() ?: "", md.artist?.toString() ?: "", md.albumTitle?.toString(),
            (player.duration.takeIf { it > 0 } ?: 0L) / 1000, md.artworkUri?.toString() ?: "")
    }

    private fun likeCurrent() {
        val r = currentRemote() ?: return
        App.scope.launch { Playlists.toggleLike(r) }
    }

    private fun updateLikeButton() {
        val s = session ?: return
        val r = currentRemote()
        if (r == null || !App.settings.notifLike) { s.setCustomLayout(emptyList()); return }
        val liked = r.id in Store.likedIds.value
        val b = CommandButton.Builder()
            .setDisplayName(if (liked) "Quitar de Favoritas" else "Me gusta")
            .setIconResId(if (liked) R.drawable.ic_heart_filled else R.drawable.ic_heart)
            .setSessionCommand(likeCmd).build()
        s.setCustomLayout(listOf(b))
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        PlayState.saveQueue(player)
        if (App.settings.stopOnSwipe) pauseAllPlayersAndStopSelf() else super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        PlayState.saveQueue(player)
        scope.cancel()
        PlaybackStatus.retryHook = null
        handler.removeCallbacks(watchdog)
        recoverPending?.let { handler.removeCallbacks(it) }
        session?.let { it.player.release(); it.release() }
        session = null
        super.onDestroy()
    }

    companion object {
        const val CHANNEL = "playback"
        private const val LIKE_ACTION = "com.bibliotecayt.LIKE"
        private const val WATCH_EVERY_MS = 2_000L
    }
}
