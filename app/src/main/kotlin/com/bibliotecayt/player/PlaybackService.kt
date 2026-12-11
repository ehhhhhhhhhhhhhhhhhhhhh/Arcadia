package com.bibliotecayt.player

import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.snapshotFlow
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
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
import com.bibliotecayt.data.NetBlocked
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
import kotlinx.coroutines.launch

/** Reproduce en segundo plano. Tocar la notificación abre la app; incluye botón ♥ y recuperación automática de trabas. */
@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private lateinit var player: ExoPlayer
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val handler = Handler(Looper.getMainLooper())
    private var stall: Runnable? = null
    private val retries = HashMap<String, Int>()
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
        val router = DataSource.Factory { RouterDataSource(stream.createDataSource(), local.createDataSource()) }

        // Buffers chicos para arrancar rápido: empieza a sonar con ~0,5 s cargado (antes esperaba bastante más)
        val load = DefaultLoadControl.Builder().setBufferDurationsMs(15_000, 50_000, 500, 1_500).build()

        player = ExoPlayer.Builder(this)
            .setLoadControl(load)
            .setMediaSourceFactory(DefaultMediaSourceFactory(router))
            .setAudioAttributes(attrs(), App.settings.audioFocus)
            .setHandleAudioBecomingNoisy(App.settings.pauseOnUnplug)
            .build()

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
                // Si fue el modo de consumo el que no dejó conectar, no se reintenta ni se salta de canción: se avisa y se pausa.
                val blocked = generateSequence<Throwable>(error) { it.cause }.filterIsInstance<NetBlocked>().firstOrNull()
                if (blocked != null) {
                    player.pause()
                    com.bibliotecayt.data.toast(blocked.message ?: "Conexión no permitida por el modo de consumo")
                    return
                }
                recover()
            }

            override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) = scheduleSaveQueue()
            override fun onRepeatModeChanged(repeatMode: Int) = scheduleSaveQueue()

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (!isPlaying) PlayState.savePosition(player)
                PlayerWidgets.refresh(this@PlaybackService, player)
            }

            override fun onPlaybackStateChanged(state: Int) {
                stall?.let { handler.removeCallbacks(it) }
                if (state == Player.STATE_READY) player.currentMediaItem?.let { retries.remove(it.mediaId) }
                // Si queda "cargando" demasiado, se reintenta (antes se quedaba trabada para siempre)
                if (state == Player.STATE_BUFFERING && player.playWhenReady) {
                    val r = Runnable { if (player.playbackState == Player.STATE_BUFFERING) recover() }
                    stall = r
                    handler.postDelayed(r, STALL_MS)
                }
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                updateLikeButton()
                listenedMs = 0L
                counted = false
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
                val dur = player.duration.takeIf { it > 0 } ?: 0L
                val need = if (dur > 0) minOf(30_000L, maxOf(5_000L, dur / 2)) else 30_000L
                if (!counted && listenedMs >= need) { counted = true; player.currentMediaItem?.let { countPlay(it, dur) } }
                if (++tick % 5 == 0) PlayState.savePosition(player)
            }
        }

        scope.launch { snapshotFlow { App.settings.skipSilence }.collect { player.skipSilenceEnabled = it } }
        scope.launch { snapshotFlow { App.settings.pauseOnUnplug }.collect { player.setHandleAudioBecomingNoisy(it) } }
        scope.launch { snapshotFlow { App.settings.audioFocus }.collect { player.setAudioAttributes(attrs(), it) } }
        scope.launch {
            combine(Store.likedIds, snapshotFlow { App.settings.notifLike }) { _, _ -> Unit }.collect { updateLikeButton(); PlayerWidgets.refreshAll(this@PlaybackService) }
        }
    }

    /** Reintenta la canción actual: 1.º otra URL, 2.º yt-dlp y caché limpia, 3.º pasa a la siguiente. */
    private fun recover() {
        val item = player.currentMediaItem ?: return
        val id = item.mediaId
        if (!id.startsWith("yt:")) {                     // archivo local ilegible: sigue con la próxima
            if (player.hasNextMediaItem()) { player.seekToNextMediaItem(); player.prepare(); player.play() }
            return
        }
        val n = (retries[id] ?: 0) + 1
        retries[id] = n
        val vid = id.removePrefix("yt:")
        if (n <= 3) {
            StreamResolver.invalidate(vid, useYtDlp = n >= 2)
            if (n >= 2) MediaCache.removeSong(vid)
            player.stop(); player.prepare(); player.play()
        } else {
            retries.remove(id)
            if (player.hasNextMediaItem()) { player.seekToNextMediaItem(); player.prepare(); player.play() }
        }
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
        stall?.let { handler.removeCallbacks(it) }
        session?.let { it.player.release(); it.release() }
        session = null
        super.onDestroy()
    }

    companion object {
        const val CHANNEL = "playback"
        private const val LIKE_ACTION = "com.bibliotecayt.LIKE"
        private const val STALL_MS = 8_000L
    }
}
