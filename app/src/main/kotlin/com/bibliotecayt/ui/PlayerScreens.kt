package com.bibliotecayt.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.bibliotecayt.App
import com.bibliotecayt.data.*
import com.bibliotecayt.player.PlaybackStatus
import com.bibliotecayt.player.PlayerController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ---------------- Mini reproductor ----------------
@Composable
fun MiniPlayer(onClick: () -> Unit) {
    val s = App.settings
    var pos by remember { mutableFloatStateOf(0f) }
    if (s.miniProgress) LaunchedEffect(PlayerController.currentId, PlayerController.isPlaying) {
        while (true) {
            pos = PlayerController.position().toFloat()
            delay(if (PlayerController.isPlaying) 500 else 2000)
        }
    }
    Surface(tonalElevation = 3.dp, modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Column {
            Row(Modifier.padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Cover(PlayerController.artwork, Modifier.size(44.dp), 8.dp)
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(PlayerController.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
                    Text(PlayerController.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = { Haptics.fire("player"); PlayerController.toggle() }) {
                    Icon(if (PlayerController.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, "Play/Pausa")
                }
                if (s.miniNext) IconButton(onClick = { Haptics.fire("player"); PlayerController.next() }) { Icon(Icons.Default.SkipNext, "Siguiente") }
            }
            if (s.miniProgress) {
                val dur = PlayerController.durationMs.coerceAtLeast(1L).toFloat()
                LinearProgressIndicator(progress = { (pos / dur).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().height(2.dp))
            }
        }
    }
}

// ---------------- fondo del reproductor ----------------
/**
 * Va de los colores que se veían a los nuevos sin saltos. Lee el avance solo al dibujar, así la animación no obliga a
 * recomponer la pantalla en cada cuadro (cuida la batería).
 */
@Composable
private fun rememberTonesTransition(target: CoverTones, ms: Int): () -> CoverTones {
    var from by remember { mutableStateOf(target) }
    var to by remember { mutableStateOf(target) }
    val t = remember { Animatable(1f) }
    LaunchedEffect(target) {
        if (target == to) return@LaunchedEffect
        val seen = CoverPalette.lerp(from, to, t.value)          // lo que se está viendo en este momento
        from = seen; to = target
        if (ms <= 0) t.snapTo(1f) else { t.snapTo(0f); t.animateTo(1f, tween(ms, easing = LinearEasing)) }
    }
    return { CoverPalette.lerp(from, to, t.value) }
}

private fun DrawScope.drawVerticalTone(base: Int) {
    val top = Color(base)
    drawRect(Brush.verticalGradient(listOf(top, Color(CoverPalette.darken(base, 0.6f)))))
}

/** Cada borde ilumina hacia donde apunta: arriba hacia abajo, abajo hacia arriba, izquierda hacia la derecha y derecha hacia la izquierda. */
private fun DrawScope.drawEdgeGlow(t: CoverTones, intensity: Float) {
    val w = size.width; val h = size.height
    drawRect(Color(0xFF0C0F0C))
    val a = intensity.coerceIn(0.3f, 1f)
    val v = h * 0.62f; val hz = w * 0.65f
    drawRect(Brush.verticalGradient(listOf(Color(t.top).copy(alpha = a), Color.Transparent), startY = 0f, endY = v), size = Size(w, v))
    drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color(t.bottom).copy(alpha = a)), startY = h - v, endY = h), topLeft = Offset(0f, h - v), size = Size(w, v))
    drawRect(Brush.horizontalGradient(listOf(Color(t.left).copy(alpha = a * 0.9f), Color.Transparent), startX = 0f, endX = hz), size = Size(hz, h))
    drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color(t.right).copy(alpha = a * 0.9f)), startX = w - hz, endX = w), topLeft = Offset(w - hz, 0f), size = Size(hz, h))
}

/**
 * Fondo animado: tres manchas de color de la portada que se mueven muy despacio (una vuelta cada 90 s). Las frecuencias son enteras, así el
 * movimiento no salta al reiniciar el ciclo. Solo se dibuja (no se recompone) y solo existe mientras suena y el reproductor está a la vista.
 */
private fun DrawScope.drawBlobs(t: CoverTones, phase: Float) {
    val w = size.width; val h = size.height
    val r = maxOf(w, h) * 0.8f
    val cols = intArrayOf(t.dominant, t.left, t.right)
    val fx = intArrayOf(1, 2, 1); val fy = intArrayOf(1, 1, 2)
    for (i in 0..2) {
        val a = phase + i * 2.0944f
        val c = Offset(w * (0.5f + 0.36f * kotlin.math.sin(a * fx[i])), h * (0.5f + 0.32f * kotlin.math.cos(a * fy[i])))
        drawCircle(Brush.radialGradient(listOf(Color(cols[i]).copy(alpha = 0.5f), Color.Transparent), center = c, radius = r), radius = r, center = c)
    }
}

private fun Modifier.playerBackground(mode: String, source: String, intensity: Float, tones: () -> CoverTones, themeBg: Color, phase: (() -> Float)? = null): Modifier = when {
    mode == PlayerBg.OFF -> this.background(themeBg)
    mode == PlayerBg.STATIC -> this.background(Brush.verticalGradient(listOf(Color(0xFF2B2752), Color(0xFF0F0E1A))))   // degradado fijo de Arcadia
    else -> this.drawBehind {
        val t = tones()
        when (source) {
            PlayerBgSource.EDGES -> drawEdgeGlow(t, intensity)
            PlayerBgSource.DOMINANT -> drawVerticalTone(t.dominant)
            else -> drawVerticalTone(t.mix)
        }
        if (phase != null) drawBlobs(t, phase())
    }
}

// ---------------- Reproductor (es una pestaña) ----------------
@Composable
fun PlayerTab(onClose: (() -> Unit)? = null, pull: PullToClose? = null) {
    val s = App.settings
    // Superpuesto: ocupa TODA la pantalla (también detrás de la barra de estado y la cámara), así que el contenido se corre para no
    // quedar debajo de la cámara, la barra superior, la barra de gestos ni los bordes redondeados. En modo pestaña ya lo hace la app.
    val insets = if (onClose != null) WindowInsets.systemBars.union(WindowInsets.displayCutout) else WindowInsets(0, 0, 0, 0)
    if (!PlayerController.hasItem) {
        EmptyHint("No hay nada sonando.\nElegí una canción en tu biblioteca o en Buscar.")
        return
    }
    val view = LocalView.current
    DisposableEffect(s.keepScreenOn) {
        view.keepScreenOn = s.keepScreenOn
        onDispose { view.keepScreenOn = false }
    }
    var pos by remember { mutableFloatStateOf(0f) }
    var drag by remember { mutableStateOf(false) }
    LaunchedEffect(PlayerController.currentId, PlayerController.isPlaying) {
        while (true) {
            if (!drag) pos = PlayerController.position().toFloat()
            delay(if (PlayerController.isPlaying) 250 else 1000)
        }
    }
    val dur = PlayerController.durationMs.coerceAtLeast(1L).toFloat()
    var showQueue by remember { mutableStateOf(false) }
    var menu by remember { mutableIntStateOf(0) }
    var info by remember { mutableStateOf(false) }
    var speedMenu by remember { mutableStateOf(false) }
    var sleepMenu by remember { mutableStateOf(false) }
    val lib by Store.library.collectAsState()
    val vid = PlayerController.currentVideoId
    val extra by com.bibliotecayt.data.KeptStore.rev.collectAsState()
    val song = remember(vid, lib, PlayerController.title, extra) {
        lib?.firstOrNull { it.videoId == vid }
            ?: LibSong(vid, PlayerController.title, PlayerController.artist, PlayerController.album.ifBlank { null },
                PlayerController.artwork?.toString(), (PlayerController.durationMs / 1000), null, 0L).let { base ->
                com.bibliotecayt.data.KeptStore.all()[vid]?.let { k -> base.copy(year = k.year, genre = k.genre.ifBlank { null }) } ?: base
            }
    }

    val themeBg = MaterialTheme.colorScheme.surface
    val bgMode = PlayerBg.valid(s.playerBgMode)
    val bgSource = PlayerBgSource.valid(s.playerBgSource)
    val useCover = PlayerBg.colored(bgMode)                      // fondo de color: texto blanco
    val artUrl = PlayerController.artwork?.toString()
    // Los colores se calculan de antemano (al empezar la canción): si ya están se usan en el primer cuadro, sin parpadeo;
    // si todavía no, se mantiene el color anterior hasta que lleguen y recién ahí se mezcla.
    var tones by remember { mutableStateOf(CoverTonesStore.peek(artUrl) ?: CoverPalette.NEUTRAL) }
    LaunchedEffect(artUrl, bgMode) {
        if (!PlayerBg.usesCover(bgMode)) return@LaunchedEffect
        if (artUrl == null) tones = CoverPalette.NEUTRAL else CoverTonesStore.get(artUrl)?.let { tones = it }
    }
    val shownTones = rememberTonesTransition(tones, PlayerBg.transitionMs(bgMode, s.animScale, NetPolicy.reduceVisuals()))
    val fg = if (useCover) Color.White else MaterialTheme.colorScheme.onSurface
    val fgDim = fg.copy(alpha = 0.7f)

    // Fondo animado (opcional): solo suena = se mueve; en los modos de ahorro y con la canción en pausa queda quieto
    val animBg = s.playerBgAnim && PlayerBg.usesCover(bgMode) && !NetPolicy.reduceVisuals() && PlayerController.isPlaying
    val bgPhase: (() -> Float)? = if (animBg) {
        val p = rememberInfiniteTransition(label = "playerBg").animateFloat(
            0f, 6.2831855f, infiniteRepeatable(tween(90_000, easing = LinearEasing)), label = "playerBgPhase")
        val read: () -> Float = { p.value }
        read
    } else null
    Box(Modifier.fillMaxSize().playerBackground(bgMode, bgSource, s.playerBgIntensity / 100f, shownTones, themeBg, bgPhase)) {
        val scroll = rememberScrollState()
        Column(Modifier.fillMaxSize().pullToClose(pull, scroll).verticalScroll(scroll).windowInsetsPadding(insets).padding(bottom = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (onClose != null) PressIconButton(onClick = onClose) { Icon(Icons.Default.KeyboardArrowDown, "Cerrar el reproductor", Modifier.size(30.dp), tint = fg) }
                else Spacer(Modifier.width(48.dp))
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Reproduciendo", textAlign = TextAlign.Center, style = MaterialTheme.typography.labelLarge, color = fgDim)
                    // Ajustes → Ahorro de datos y batería: contador discreto de los datos móviles gastados hoy
                    if (s.dataBadge) {
                        val used = DataMeter.mobileToday
                        val over = s.dataWarnMb > 0 && overDataLimit(s.dataWarnMb, used)
                        Text("Datos móviles hoy: " + (if (used <= 0) "0" else fmtSize(used)) + if (over) " · pasaste tu tope" else "",
                            style = MaterialTheme.typography.labelSmall, color = if (over) Color(0xFFFFB4AB) else fgDim.copy(alpha = 0.6f))
                    }
                }
                PressIconButton(onClick = { menu = 1 }) { Icon(Icons.Default.MoreVert, "Más opciones", tint = fg) }
            }
            // Portada a todo el ancho
            val pad = when (s.playerArt) { "small" -> 72.dp; "medium" -> 40.dp; else -> 16.dp }
            val coverScale = animateFloatAsState(if (PlayerController.isPlaying) 1f else 0.93f, softSpring(), label = "coverScale")
            AnimatedContent(
                targetState = PlayerController.artwork,
                modifier = Modifier.fillMaxWidth().padding(horizontal = pad).aspectRatio(1f).graphicsLayer { scaleX = coverScale.value; scaleY = coverScale.value },
                transitionSpec = {
                    (fadeIn(tween(animMs(360))) + scaleIn(initialScale = 0.9f, animationSpec = tween(animMs(360), easing = FastOutSlowInEasing))) togetherWith
                        (fadeOut(tween(animMs(220))) + scaleOut(targetScale = 1.04f, animationSpec = tween(animMs(220))))
                },
                label = "cover"
            ) { art -> Cover(art, Modifier.fillMaxSize(), s.playerRadius.dp) }
            Spacer(Modifier.height(18.dp))

            // Título, artista (toque: abre su pestaña si está en tu biblioteca), ♥ y descarga
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    // al cambiar de canción, título y artista se deslizan y se funden (sin animar el resto de la pantalla)
                    AnimatedContent(
                        targetState = NowInfo(PlayerController.title, PlayerController.artist),
                        transitionSpec = {
                            (slideInVertically(tween(animMs(300), easing = FastOutSlowInEasing)) { it / 3 } + fadeIn(tween(animMs(260)))) togetherWith
                                (slideOutVertically(tween(animMs(200))) { -it / 4 } + fadeOut(tween(animMs(160))))
                        },
                        label = "nowInfo"
                    ) { now ->
                        Column {
                            Text(now.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = fg, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            // Artista: toque = ir a su perfil (en tu biblioteca o, si no está, en YouTube Music)
                            Text(now.artist, Modifier.clip(RoundedCornerShape(6.dp)).clickable { openArtistFromPlayer(now.artist) }.padding(vertical = 4.dp, horizontal = 2.dp),
                                style = MaterialTheme.typography.titleMedium, color = fgDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    // Datos bajo el título: los que se eligieron en Ajustes → Canciones (álbum, año, género, pista)
                    val infoFields = parseFields(s.playerInfo, PLAYER_INFO_IDS)
                    if ("album" in infoFields && PlayerController.album.isNotBlank())
                        Text(PlayerController.album, Modifier.clip(RoundedCornerShape(6.dp)).clickable { openAlbumFromPlayer(PlayerController.artist, PlayerController.album) }.padding(vertical = 3.dp, horizontal = 2.dp),
                            style = MaterialTheme.typography.bodyMedium, color = fgDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val extraInfo = playerInfoLine(infoFields, song.year, song.genre, song.track?.trackNo ?: 0)
                    if (extraInfo.isNotBlank())
                        Text(extraInfo, style = MaterialTheme.typography.bodySmall, color = fgDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (s.playerOutputBtn) OutputDeviceButton(fg)
                if (s.playerDownloadBtn) PlayerDownloadButton(song, fg)
                NowHeart(song)
            }

            PlaybackBanner(fg)

            // Barra de progreso
            Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                Slider(
                    value = pos.coerceIn(0f, dur),
                    onValueChange = { drag = true; pos = it },
                    onValueChangeFinished = { PlayerController.seekTo(pos.toLong()); drag = false },
                    valueRange = 0f..dur,
                    colors = SliderDefaults.colors(thumbColor = fg, activeTrackColor = fg, inactiveTrackColor = fg.copy(alpha = 0.3f))
                )
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                    Text(fmtDuration((pos / 1000).toLong()), style = MaterialTheme.typography.labelMedium, color = fgDim)
                    Spacer(Modifier.weight(1f))
                    Text(fmtDuration((dur / 1000).toLong()), style = MaterialTheme.typography.labelMedium, color = fgDim)
                }
            }
            Spacer(Modifier.height(6.dp))

            // Controles a todo el ancho
            val accent = MaterialTheme.colorScheme.primary.takeIf { !useCover } ?: Color(0xFF7CFFB2)
            val shuffleTint by animateColorAsState(if (PlayerController.shuffle) accent else fgDim, tween(animMs(220)), label = "shuffleTint")
            val repeatTint by animateColorAsState(if (PlayerController.repeatMode == Player.REPEAT_MODE_OFF) fgDim else accent, tween(animMs(220)), label = "repeatTint")
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                PressIconButton(onClick = { PlayerController.toggleShuffle() }) { Icon(Icons.Default.Shuffle, "Aleatorio", tint = shuffleTint) }
                PressIconButton(onClick = { Haptics.fire("player"); PlayerController.prev() }) { Icon(Icons.Default.SkipPrevious, "Anterior", Modifier.size(38.dp), tint = fg) }
                if (s.seekButtons) SeekBtn(false, s.seekSeconds, fg)
                val playSrc = remember { MutableInteractionSource() }
                FilledIconButton(onClick = { Haptics.fire("player"); PlayerController.toggle() }, modifier = Modifier.size(72.dp).pressScale(playSrc, 0.9f), interactionSource = playSrc,
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = if (useCover) Color.White else MaterialTheme.colorScheme.primary,
                        contentColor = if (useCover) Color.Black else MaterialTheme.colorScheme.onPrimary)) {
                    AnimatedContent(
                        targetState = PlayerController.isPlaying,
                        transitionSpec = { (scaleIn(tween(animMs(180)), initialScale = 0.6f) + fadeIn(tween(animMs(160)))) togetherWith (scaleOut(tween(animMs(120)), targetScale = 0.6f) + fadeOut(tween(animMs(100)))) },
                        label = "playPause"
                    ) { playing -> Icon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow, "Play/Pausa", Modifier.size(40.dp)) }
                }
                if (s.seekButtons) SeekBtn(true, s.seekSeconds, fg)
                PressIconButton(onClick = { Haptics.fire("player"); PlayerController.next() }) { Icon(Icons.Default.SkipNext, "Siguiente", Modifier.size(38.dp), tint = fg) }
                PressIconButton(onClick = { PlayerController.cycleRepeat() }) {
                    Icon(if (PlayerController.repeatMode == Player.REPEAT_MODE_ONE) Icons.Default.RepeatOne else Icons.Default.Repeat, "Repetir", tint = repeatTint)
                }
            }
            Spacer(Modifier.height(4.dp))
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                Box {
                    TextButton(onClick = { speedMenu = true }) { Text("${PlayerController.speed}x", color = fg) }
                    DropdownMenu(speedMenu, { speedMenu = false }) {
                        listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f).forEach { v ->
                            DropdownMenuItem(text = { Text("${v}x") }, onClick = { PlayerController.updateSpeed(v); speedMenu = false })
                        }
                    }
                }
                Box {
                    IconButton(onClick = { sleepMenu = true }) {
                        Icon(Icons.Default.Timer, "Temporizador", tint = if (PlayerController.sleepAt > 0 || PlayerController.sleepEnd) Color(0xFF7CFFB2) else fgDim)
                    }
                    DropdownMenu(sleepMenu, { sleepMenu = false }) {
                        listOf(15, 30, 45, 60).forEach { m ->
                            DropdownMenuItem(text = { Text("Apagar en $m min") }, onClick = { PlayerController.sleepIn(m); sleepMenu = false })
                        }
                        DropdownMenuItem(text = { Text("Al terminar la canción") }, onClick = { PlayerController.sleepAfterTrack(); sleepMenu = false })
                        DropdownMenuItem(text = { Text("Desactivar") }, onClick = { PlayerController.cancelSleep(); sleepMenu = false })
                    }
                }
                // toque: radio en el modo predeterminado; mantener apretado: elegir el tipo de radio
                if (vid.length == 11 && Radios.enabled) Box(Modifier.size(48.dp).tap({ Radios.startSong(vid, song.title, song.artist) }, { menu = 7 }),
                    contentAlignment = Alignment.Center) { Icon(Icons.Default.Radio, "Radio (mantené apretado para elegir el tipo)", tint = fgDim) }
                PressIconButton(onClick = { info = true }) { Icon(Icons.Default.Info, "Información", tint = fgDim) }
                PressIconButton(onClick = { showQueue = true }) { Icon(Icons.Default.QueueMusic, "Cola", tint = fg) }
            }

            // Tarjeta de letra
            if (s.playerShowLyrics && vid.isNotBlank()) {
                Spacer(Modifier.height(12.dp))
                LyricsCard(vid, song, pos.toLong(), fg)
            }
        }

        // la cola se abre deslizándose desde abajo y se cierra igual (antes aparecía de golpe)
        androidx.compose.animation.AnimatedVisibility(
            showQueue, Modifier.fillMaxSize(),
            enter = slideInVertically(tween(animMs(300), easing = FastOutSlowInEasing)) { it / 2 } + fadeIn(tween(animMs(220))),
            exit = slideOutVertically(tween(animMs(220))) { it / 2 } + fadeOut(tween(animMs(180)))
        ) { QueueScreen(insets) { showQueue = false } }
    }

    if (menu != 0) LibSongDialogs(song, menu, { menu = it }, null, null)
    if (info) SongInfoDialog(song) { info = false }
}

/**
 * Artista del reproductor: cierra el reproductor superpuesto (antes la pantalla del artista se abría DETRÁS y parecía que el botón no
 * hacía nada) y abre el perfil: el de tu biblioteca o, si todavía no está, el de YouTube Music.
 */
private fun openArtistFromPlayer(artist: String) {
    if (artist.isBlank()) return
    val keys = Store.artists.value?.map { it.key }?.toSet().orEmpty()
    Nav.fromPlayer = true
    PlayerUi.open = false
    matchArtistKey(keys, artist, ::norm)?.let { Nav.openArtist(it); return }
    val name = artistCandidates(artist).first()
    App.scope.launch {
        try {
            toast("Buscando a $name…")
            val hits = withContext(Dispatchers.IO) { InnerTube.searchArtists(name) }
            val best = hits.firstOrNull { norm(it.name) == norm(name) } ?: hits.firstOrNull()
            if (best != null) Nav.openRemoteArtist(best.name, best.browseId) else { Nav.fromPlayer = false; toast("No encontré a ese artista") }
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: NetBlocked) { Nav.fromPlayer = false; toast(e.message ?: "Conexión no permitida por el modo de consumo") }
        catch (e: Exception) { Nav.fromPlayer = false; toast("No se pudo buscar al artista. Probá de nuevo con conexión.") }
    }
}

/** Álbum del reproductor: igual que el artista; si no está en tu biblioteca se busca en YouTube Music. */
private fun openAlbumFromPlayer(artist: String, album: String) {
    if (album.isBlank()) return
    val keys = Store.albums.value?.map { it.key }?.toSet().orEmpty()
    Nav.fromPlayer = true
    PlayerUi.open = false
    matchAlbumKey(keys, artist, album, ::norm)?.let { Nav.openAlbum(it); return }
    openAlbumByName(album, artistCandidates(artist).firstOrNull() ?: artist)
}

/** Lo que cambia con cada canción y se anima como una unidad. */
private data class NowInfo(val title: String, val artist: String)

private fun <T> softSpring(): FiniteAnimationSpec<T> = if (animMs(100) > 0) spring(dampingRatio = 0.6f, stiffness = 180f) else snap()
private fun <T> popSpring(): FiniteAnimationSpec<T> = if (animMs(100) > 0) spring(dampingRatio = 0.5f, stiffness = 600f) else snap()

/** Rebote al apretar: el botón se achica y vuelve con un resorte (no recompone: solo transforma la capa). */
private fun Modifier.pressScale(source: MutableInteractionSource, pressedScale: Float = 0.84f): Modifier = composed {
    val pressed by source.collectIsPressedAsState()
    val sc = animateFloatAsState(if (pressed) pressedScale else 1f, popSpring(), label = "press")
    graphicsLayer { scaleX = sc.value; scaleY = sc.value }
}

@Composable
private fun PressIconButton(onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val src = remember { MutableInteractionSource() }
    IconButton(onClick, modifier.pressScale(src), interactionSource = src, content = content)
}

@Composable
private fun SeekBtn(forward: Boolean, secs: Int, tint: Color) {
    IconButton(onClick = { PlayerController.seekBy((if (forward) secs else -secs) * 1000L) }) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(if (forward) Icons.Default.FastForward else Icons.Default.FastRewind, null, Modifier.size(22.dp), tint = tint)
            Text("${secs}s", fontSize = 9.sp, lineHeight = 9.sp, color = tint)
        }
    }
}

/** ♥ del reproductor (como Spotify): según Ajustes guarda en Favoritas o deja elegir lista. */
@Composable
private fun NowHeart(song: LibSong) {
    if (song.videoId.isBlank()) return
    val liked by Store.likedIds.collectAsState()
    val on = song.videoId in liked
    val r = remember(song.videoId, song.title) { song.toRemote() }
    var pick by remember { mutableStateOf(false) }
    // «pop» al marcar ♥ (no al abrir la pantalla con la canción ya marcada) y el color se funde
    val pop = remember { Animatable(1f) }
    var shown by remember { mutableStateOf(on) }
    LaunchedEffect(on) {
        if (on && !shown && animMs(100) > 0) { pop.snapTo(0.5f); pop.animateTo(1f, spring(dampingRatio = 0.35f, stiffness = 380f)) }
        shown = on
    }
    val heartTint by animateColorAsState(if (on) Color(0xFFFF4D8D) else Color.White.copy(alpha = 0.85f), tween(animMs(200)), label = "heart")
    Box(Modifier.size(48.dp).tap({
        when (App.settings.heartAction) {
            "pick" -> pick = true
            "download" -> Saver.save(r)
            "ask" -> Saver.saveWithOptions(r)
            else -> App.scope.launch { Playlists.toggleLike(r) }
        }
    }, { pick = true }), contentAlignment = Alignment.Center) {
        Icon(if (on) Icons.Default.Favorite else Icons.Default.FavoriteBorder, "Me gusta",
            tint = heartTint, modifier = Modifier.size(28.dp).graphicsLayer { scaleX = pop.value; scaleY = pop.value })
    }
    if (pick) AddToPlaylistDialog(listOf(r.toSong())) { pick = false }
}

/** Botón de descarga junto al ♥: flecha = no descargada, rueda = bajando, check azul = descargada. */
@Composable
private fun PlayerDownloadButton(song: LibSong, tint: Color) {
    val active = LocalActiveIds.current
    val saved by Saved.ids.collectAsState()
    val done = song.downloaded || song.videoId in saved
    val busy = song.videoId in active
    val canDelete = done && App.settings.tapCheckDeletes
    Box(Modifier.size(48.dp).clickable(enabled = canDelete || (!done && !busy && song.videoId.length == 11)) {
        if (done) DeleteFileUi.ask(song.videoId) else Saver.save(song.toRemote())
    }, contentAlignment = Alignment.Center) {
        when {
            done -> Icon(Icons.Default.CheckCircle, if (canDelete) "Descargada. Tocá para eliminar el archivo" else "Descargada", tint = DownloadBlue, modifier = Modifier.size(28.dp))
            busy -> CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp, color = tint)
            song.videoId.length == 11 -> Icon(Icons.Default.ArrowCircleDown, "Descargar", tint = tint.copy(alpha = 0.85f), modifier = Modifier.size(28.dp))
        }
    }
}

// ---------------- avisos de reproducción ----------------
/** "Reintentando…", "Sin conexión…" o "No pude reproducir X" con Reintentar / Siguiente. Solo aparece cuando algo no anda. */
@Composable
private fun PlaybackBanner(fg: Color) {
    val msg = PlaybackStatus.message ?: return
    val waiting = PlaybackStatus.waitingUser
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp)
            .background(Color.Black.copy(alpha = 0.30f), androidx.compose.foundation.shape.RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (waiting) Icon(Icons.Default.Info, null, Modifier.size(18.dp), tint = fg)
            else CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = fg)
            Text(msg, Modifier.weight(1f).padding(start = 10.dp), style = MaterialTheme.typography.bodySmall, color = fg)
        }
        if (waiting) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = { PlaybackStatus.retryNow() }) { Text("Reintentar", color = fg) }
            TextButton(onClick = { PlaybackStatus.clear(); PlayerController.next() }) { Text("Siguiente", color = fg) }
        }
    }
}

// ---------------- letra (la tarjeta está en LyricsCard.kt) y cola ----------------
@Composable
private fun QueueScreen(insets: WindowInsets, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    // Copia local de la cola con identificadores estables (ver data/QueueMirror.kt): mover o quitar canciones muy seguido
    // no se pisa con los avisos atrasados del servicio, y la fila que arrastrás no cambia de identidad a mitad del gesto.
    val mirror = remember {
        QueueMirror<MediaItem> { it.mediaId }.also { it.reconcile(PlayerController.queue(), PlayerController.currentIndex, System.currentTimeMillis()) }
    }
    var rows by remember { mutableStateOf(mirror.rows()) }
    // Mientras arrastrás una fila la copia local manda: si la cola real (todavía sin el cambio) la pisaba pasado el plazo,
    // la fila volvía a su lugar a mitad del gesto y la lista quedaba "trabada" (sobre todo al subir una canción muy arriba).
    var dragging by remember { mutableStateOf(false) }
    LaunchedEffect(PlayerController.queueVersion, PlayerController.currentIndex, dragging) {
        if (!dragging && mirror.reconcile(PlayerController.queue(), PlayerController.currentIndex, System.currentTimeMillis())) rows = mirror.rows()
    }
    // Pasado el plazo sin cambios, si la copia no coincide con la cola real (una orden falló), manda la real.
    LaunchedEffect(rows, dragging) {
        if (dragging) return@LaunchedEffect
        delay(QueueMirror.GRACE_MS + 100)
        if (mirror.reconcile(PlayerController.queue(), PlayerController.currentIndex, System.currentTimeMillis())) rows = mirror.rows()
    }
    // Se abre posicionada en la canción que está sonando (con la anterior a la vista), no al principio de la cola.
    // Solo al abrir: si después cambia la canción no se mueve sola mientras mirás; el botón ◎ vuelve a la actual.
    val scope = rememberCoroutineScope()
    val ls = rememberLazyListState(initialFirstVisibleItemIndex = mirror.currentIndex().coerceIn(0, mirror.size))
    val reorder = rememberReorder(ls, 1,
        onMove = { a, b -> if (mirror.move(a, b, System.currentTimeMillis())) rows = mirror.rows() },
        onDrop = { a, b -> if (a != b) { mirror.touch(System.currentTimeMillis()); PlayerController.moveQueue(a, b) } },
        onRemove = { i -> mirror.remove(i, System.currentTimeMillis())?.let { PlayerController.removeFromQueue(i); rows = mirror.rows() } })

    SideEffect { if (dragging != (reorder.key != null)) dragging = reorder.key != null }
    // mientras se arrastra se mantiene "edición en curso" para que la cola real no pise la copia
    LaunchedEffect(reorder.key) { while (reorder.key != null) { mirror.touch(System.currentTimeMillis()); delay(300) } }
    // al acercarse al final pide más canciones (cola infinita)
    val nearEnd by remember { derivedStateOf { val l = ls.layoutInfo; l.totalItemsCount > 0 && (l.visibleItemsInfo.lastOrNull()?.index ?: 0) >= l.totalItemsCount - 4 } }
    LaunchedEffect(nearEnd, rows.size) { if (nearEnd && !PlayerController.extending && reorder.key == null) PlayerController.loadMore() }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(insets)) {
            Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver") }
                Text("Cola (${rows.size})", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                IconButton(onClick = { scope.launch { ls.animateScrollToItem(mirror.currentIndex().coerceIn(0, mirror.size)) } }) {
                    Icon(Icons.Default.MyLocation, "Ir a la canción que suena")
                }
            }
            Text("Arrastrá ≡ para ordenar. Si la deslizás hacia el costado, se quita de la cola.", Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            LazyColumn(state = ls, modifier = Modifier.fillMaxSize()) {
                item(key = "top") { Spacer(Modifier.height(4.dp)) }
                itemsIndexed(rows, key = { _, it -> it.uid }) { i, qi ->
                    val m = qi.item
                    val cur = qi.uid == mirror.currentUid
                    val rowMod = if (reorder.key == qi.uid) Modifier.draggedLayer(reorder, qi.uid) else Modifier.animateItem()
                    val on = MaterialTheme.colorScheme.primary
                    Row(rowMod.fillMaxWidth().background(MaterialTheme.colorScheme.surface).clickable { mirror.indexOf(qi.uid).takeIf { it >= 0 }?.let { PlayerController.skipTo(it) } }
                        .padding(start = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(44.dp).dragHandle(reorder, i, qi.uid), contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.DragHandle, "Mover", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Cover(m.mediaMetadata.artworkUri, Modifier.size(44.dp), 6.dp)
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(m.mediaMetadata.title?.toString() ?: "", maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (cur) on else Color.Unspecified)
                            Text(m.mediaMetadata.artist?.toString() ?: "", maxLines = 1, overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        var qm by remember { mutableStateOf(false) }
                        Box {
                            IconButton(onClick = { qm = true }) { Icon(Icons.Default.MoreVert, "Opciones") }
                            DropdownMenu(qm, { qm = false }) {
                                if (!cur) DropdownMenuItem(text = { Text("Reproducir a continuación") }, onClick = {
                                    qm = false
                                    val from = mirror.indexOf(qi.uid); val at = mirror.currentIndex()
                                    if (from >= 0 && at >= 0) {
                                        val to = at + (if (from > at) 1 else 0)
                                        if (mirror.move(from, to, System.currentTimeMillis())) { PlayerController.moveQueue(from, to); rows = mirror.rows() }
                                    }
                                })
                                DropdownMenuItem(text = { Text("Quitar de la cola") }, onClick = {
                                    qm = false
                                    val i = mirror.indexOf(qi.uid)
                                    if (i >= 0 && mirror.remove(i, System.currentTimeMillis()) != null) { PlayerController.removeFromQueue(i); rows = mirror.rows() }
                                })
                            }
                        }
                    }
                }
                if (PlayerController.extending) item(key = "loading") {
                    Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(12.dp))
                            Text("Cargando más canciones…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

// ---------------- Video ----------------
@Composable
fun VideoPlayerScreen(t: Track, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val exo = remember {
        ExoPlayer.Builder(ctx).build().apply {
            setMediaItem(MediaItem.fromUri(uriOf(t.filePath)))
            prepare()
            playWhenReady = true
        }
    }
    LaunchedEffect(Unit) { PlayerController.pause() }
    DisposableEffect(Unit) { onDispose { exo.release() } }
    BackHandler(onBack = onClose)

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(modifier = Modifier.fillMaxSize(), factory = { c -> PlayerView(c).apply { this.player = exo; useController = true } })
        IconButton(onClick = onClose, modifier = Modifier.align(Alignment.TopStart).statusBarsPadding()) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver", tint = Color.White)
        }
    }
}
