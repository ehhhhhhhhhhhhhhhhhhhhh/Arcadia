package com.bibliotecayt.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.shape.CircleShape
import coil.compose.AsyncImage
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bibliotecayt.App
import com.bibliotecayt.data.*
import com.bibliotecayt.player.PlayerController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Perfil de un artista. Sirve para dos casos:
 *  - un artista de tu biblioteca (clave = nombre normalizado): muestra primero TUS canciones al instante y,
 *    en segundo plano, completa con foto, biografía, populares y discografía de YouTube Music;
 *  - un artista de la nube (clave "ya:<id>:<nombre>", por ejemplo desde la búsqueda), aunque no tengas nada suyo.
 * El perfil se guarda en el celular: la próxima vez abre al instante y solo se actualiza si la copia está vieja
 * (o si tocás "Actualizar"). Con el modo de consumo que no permite artistas se ve solo lo guardado.
 */
@Composable
fun ArtistScreen(key: String, onBack: () -> Unit) {
    val s = App.settings
    val scope = rememberCoroutineScope()
    val ref = remember(key) { parseArtistKey(key) }
    val localKey = remember(ref) { norm(ref.name) }
    val artists by Store.artists.collectAsState()
    val followedKeys by Catalog.followedKeys.collectAsState()
    val followedList by Catalog.followed.collectAsState()

    val local: ArtistItem? = artists?.firstOrNull { it.key == localKey }
    val followedRow = followedList.firstOrNull { it.ref == localKey }
    val name = local?.name ?: followedRow?.name ?: ref.name
    val knownId = ref.browseId ?: followedRow?.browseId

    var page by remember(key) { mutableStateOf<ArtistPageData?>(null) }
    var loading by remember(key) { mutableStateOf(false) }
    var error by remember(key) { mutableStateOf<String?>(null) }
    var allAlbums by remember(key) { mutableStateOf<List<ArtistRelease>?>(null) }
    var allSingles by remember(key) { mutableStateOf<List<ArtistRelease>?>(null) }
    var allSongs by remember(key) { mutableStateOf<List<Remote>?>(null) }
    var loadingMore by remember(key) { mutableStateOf(false) }
    var pending by remember(key) { mutableIntStateOf(0) }
    var newestFirst by rememberSaveable { mutableStateOf(true) }
    var tab by rememberSaveable(key) { mutableIntStateOf(0) }   // 0 = canciones del artista, 1 = tus canciones
    var tabTouched by remember(key) { mutableStateOf(false) }
    val artistPhotos by ArtistPhotos.all.collectAsState()
    var bioOpen by remember(key) { mutableStateOf(false) }
    var dlg by remember { mutableIntStateOf(0) }
    val sel = remember { Selection() }
    BackHandler(sel.active && !PlayerUi.open) { sel.clear() }

    // Un artista de tu biblioteca que desapareció (sin canciones y sin seguir) vuelve a la lista.
    LaunchedEffect(artists, key) { if (!ref.isRemote && artists != null && local == null && localKey !in followedKeys && localKey !in FavArtists.all.value) onBack() }

    suspend fun load(force: Boolean) {
        loading = true; error = null
        try {
            val p = Catalog.artist(name, knownId, force)
            if (p != null) page = p
            else if (force || page == null) error = "No encontré el perfil de este artista en YouTube Music."
        } catch (e: CancellationException) { throw e }
        catch (e: NetBlocked) { error = e.message }
        catch (e: Exception) { error = "No se pudo cargar el perfil. Probá de nuevo con conexión." }
        finally { loading = false }
    }

    // Carga progresiva: 1) lo tuyo (ya está en pantalla), 2) la copia guardada, 3) internet solo si hace falta y se permite.
    LaunchedEffect(key) {
        val cached = Catalog.cachedArtistWithAge(name)
        if (cached != null) page = cached.first
        if (cached?.second != true) {
            if (NetPolicy.allowed(NetFeature.ARTISTS)) load(false)
            else if (cached == null) error = "Con el modo de consumo actual no se baja el perfil. Acá ves lo que ya tenés guardado."
        }
    }

    fun loadMoreReleases(link: MoreLink, albumsList: Boolean) {
        scope.launch {
            pending++; loadingMore = true
            try {
                val got = withContext(Dispatchers.IO) { InnerTube.artistReleases(link) }
                val p = page
                if (albumsList) allAlbums = mergeReleases(p?.albums ?: emptyList(), got) else allSingles = mergeReleases(p?.singles ?: emptyList(), got)
            } catch (e: CancellationException) { throw e }
            catch (e: NetBlocked) { toast(e.message ?: "Conexión no permitida por el modo de consumo") }
            catch (e: Exception) { toast("No se pudo cargar la discografía completa") }
            finally { pending--; loadingMore = pending > 0 }
        }
    }

    fun loadMoreSongs(browseId: String) {
        scope.launch {
            loadingMore = true
            try {
                val got = withContext(Dispatchers.IO) { InnerTube.browseSongs(browseId) }
                if (got.isNotEmpty()) allSongs = got
            } catch (e: CancellationException) { throw e }
            catch (e: NetBlocked) { toast(e.message ?: "Conexión no permitida por el modo de consumo") }
            catch (e: Exception) { toast("No se pudieron cargar todas las canciones") }
            finally { loadingMore = false }
        }
    }

    val p = page
    val photo: String? = realArtistPhoto(p?.thumb, followedRow?.thumb, artistPhotos[localKey])
    val context = androidx.compose.ui.platform.LocalContext.current
    val orderPrefs = remember { context.getSharedPreferences("artist_order", android.content.Context.MODE_PRIVATE) }
    var savedOrder by remember(localKey) { mutableStateOf(decodeOrder(orderPrefs.getString(localKey, "").orEmpty())) }
    val base = local?.songs ?: emptyList()
    val mine = remember(base, savedOrder) { applyManualOrder(base, savedOrder) { it.videoId } }
    // «Reordenar» activa las barritas ≡ en «Tus canciones»; el orden queda guardado por artista
    var reordering by remember(key) { mutableStateOf(false) }
    val dragList = remember(key) { mutableStateListOf<LibSong>() }
    LaunchedEffect(mine) { dragList.clear(); dragList.addAll(mine) }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    var allSheet by remember(key) { mutableStateOf(false) }
    val popular = allSongs ?: p?.topSongs ?: emptyList()
    val following = localKey in followedKeys
    val favs by FavArtists.all.collectAsState()
    val isFav = localKey in favs
    val albumsShown = remember(p, allAlbums, newestFirst) { sortReleases(dedupeReleases(allAlbums ?: p?.albums ?: emptyList()), newestFirst) }
    val singlesShown = remember(p, allSingles, newestFirst) { sortReleases(dedupeReleases(allSingles ?: p?.singles ?: emptyList()), newestFirst) }
    val appears = remember(p, newestFirst) { sortReleases(dedupeReleases(p?.appearsOn ?: emptyList()), newestFirst) }
    val subtitle = p?.subscribers?.takeIf { it.isNotBlank() } ?: "Artista"

    // La discografía completa se completa sola (se desliza hacia el lado), si el modo de consumo lo permite.
    LaunchedEffect(p?.browseId, p?.moreAlbums, p?.moreSingles) {
        val pg = p ?: return@LaunchedEffect
        if (!NetPolicy.allowed(NetFeature.ARTISTS)) return@LaunchedEffect
        pg.moreAlbums?.let { if (allAlbums == null) loadMoreReleases(it, true) }
        pg.moreSingles?.let { if (allSingles == null) loadMoreReleases(it, false) }
    }
    // Sin conexión o sin perfil, si tenés canciones de este artista se abre directo en "Tus canciones".
    LaunchedEffect(error, mine.size, popular.size) {
        if (!tabTouched && error != null && popular.isEmpty() && mine.isNotEmpty()) tab = 1
    }

    fun playAll(shuffle: Boolean) {
        when {
            mine.isNotEmpty() -> playList(mine, 0, shuffle)
            popular.isNotEmpty() -> PlayerController.playRemote(popular, 0, shuffle)
            else -> Radios.startArtist(name, p?.browseId ?: knownId, RadioMode.ARTIST)
        }
    }

    fun toggleFollow() {
        scope.launch {
            Catalog.toggleFollow(name, p?.browseId ?: knownId, p?.thumb?.takeIf { it.isNotBlank() } ?: photo)
            toast(if (following) "Dejaste de seguir a $name" else "Ahora seguís a $name")
        }
    }

    fun openRelease(r: ArtistRelease) = Nav.openAlbumFromArtist(r.browseId, key)

    if (allSheet) AllSongsSheet(name, popular.distinctBy { it.id }, loadingMore) { allSheet = false }

    Column(Modifier.fillMaxSize()) {
        if (sel.active) SelectionBar(sel, mine)
        // filas que hay antes de la primera canción (cabecera, nombre, botones, biografía, estado, descargas, pestañas y «Reordenar»)
        val songsFrom = 3 + (if (p?.bio.orEmpty().isNotBlank()) 1 else 0) + (if (loading || error != null) 1 else 0) + (if (mine.isNotEmpty()) 1 else 0) + 2
        val reorder = rememberReorder(listState, songsFrom,
            onMove = { a, b -> if (a in dragList.indices && b in dragList.indices) dragList.add(b, dragList.removeAt(a)) },
            onDrop = { _, _ ->
                val keys = dragList.map { it.videoId }
                savedOrder = keys
                orderPrefs.edit().putString(localKey, encodeOrder(keys)).apply()
            })
        val kept = keepInPlace(listState, sel.active)
        LazyColumn(modifier = Modifier.fillMaxSize().then(kept.modifier), state = listState, contentPadding = PaddingValues(top = kept.top, bottom = 16.dp)) {
            item(key = "header") {
                ArtistHero(photo, name, onBack) { dlg = 1 }
            }
            item(key = "name") {
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(name, style = MaterialTheme.typography.headlineMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    // «Seguir» discreto, a la derecha del nombre
                    FollowButton(following, { toggleFollow() })
                }
            }
            // reproducir y aleatorio: afuera pero chicos
            item(key = "play") {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    FilledTonalButton(onClick = { playAll(false) }, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp), modifier = Modifier.height(36.dp)) {
                        Icon(Icons.Default.PlayArrow, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("Reproducir", style = MaterialTheme.typography.labelLarge)
                    }
                    OutlinedButton(onClick = { playAll(true) }, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp), modifier = Modifier.height(36.dp)) {
                        Icon(Icons.Default.Shuffle, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("Aleatorio", style = MaterialTheme.typography.labelLarge)
                    }
                    if (Radios.enabled) IconButton(onClick = { Radios.startArtist(name, p?.browseId ?: knownId) }, Modifier.size(36.dp)) {
                        Icon(Icons.Default.Radio, "Radio del artista", Modifier.size(20.dp))
                    }
                }
            }
            // descripción del artista (donde antes estaban los botones grandes)
            val bio = p?.bio.orEmpty()
            if (bio.isNotBlank()) {
                item(key = "bio") {
                    Column(Modifier.padding(horizontal = 16.dp).animateContentSize()) {
                        Text(bio, maxLines = if (bioOpen) Int.MAX_VALUE else 3, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        TextButton(onClick = { bioOpen = !bioOpen }, contentPadding = PaddingValues(0.dp)) { Text(if (bioOpen) "Ver menos" else "Ver más") }
                    }
                }
            }
            if (loading || error != null) item(key = "status") {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                    if (loading) Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text("  Cargando el perfil…", style = MaterialTheme.typography.bodySmall)
                    }
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                }
            }
            if (mine.isNotEmpty()) item(key = "dl") { Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp), contentAlignment = Alignment.Center) { DownloadStatus(mine) } }

            // dos secciones: lo del artista (se abre sola) y lo tuyo
            item(key = "tabs") {
                TabRow(selectedTabIndex = tab, containerColor = Color.Transparent) {
                    Tab(selected = tab == 0, onClick = { tab = 0; tabTouched = true }, text = { Text("Canciones") })
                    Tab(selected = tab == 1, onClick = { tab = 1; tabTouched = true }, text = { Text(if (mine.isEmpty()) "Tus canciones" else "Tus canciones (${mine.size})") })
                }
            }

            if (tab == 1) {
                if (mine.isEmpty()) item(key = "mine_empty") {
                    Text("Todavía no tenés canciones de $name en tu biblioteca.", Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium)
                }
                if (mine.size > 1) item(key = "mine_bar") {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { reordering = !reordering; sel.clear() }) {
                            Icon(if (reordering) Icons.Default.Check else Icons.Default.DragHandle, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp)); Text(if (reordering) "Listo" else "Reordenar")
                        }
                    }
                }
                val shown: List<LibSong> = if (reordering) dragList else mine
                itemsIndexed(shown, key = { _, t -> "m_" + t.videoId }) { i, t ->
                    val k = "m_" + t.videoId
                    SongRow(t, onClick = { playList(shown.toList(), i) }, modifier = Modifier.draggedLayer(reorder, k),
                        sel = if (reordering) null else sel, handle = if (reordering) Modifier.dragHandle(reorder, i, k) else null)
                }
            }

            // ---- populares / todas las canciones por popularidad ----
            if (tab == 0 && popular.isNotEmpty()) {
                item(key = "h_pop") { SectionTitle("Populares") }
                itemsIndexed(popular.take(5), key = { _, r -> "p_" + r.id }) { i, r ->
                    RemoteRow(r) { PlayerController.playRemote(popular, i) }
                }
                val moreId = p?.moreSongsBrowseId
                if (popular.size > 5 || moreId != null) item(key = "pop_more") {
                    TextButton(onClick = {
                        allSheet = true
                        if (moreId != null && allSongs == null && !loadingMore) loadMoreSongs(moreId)
                    }, Modifier.padding(start = 8.dp)) { Text("Mostrar más") }
                }
            }

            // ---- discografía ----
            if (tab == 0 && (albumsShown.isNotEmpty() || singlesShown.isNotEmpty() || appears.isNotEmpty())) {
                item(key = "order") {
                    Row(Modifier.padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = newestFirst, onClick = { newestFirst = true }, label = { Text("Más nuevos primero") })
                        FilterChip(selected = !newestFirst, onClick = { newestFirst = false }, label = { Text("Más antiguos primero") })
                    }
                }
            }
            if (tab == 0 && albumsShown.isNotEmpty()) {
                item(key = "h_albums") { SectionTitle("Álbumes") }
                item(key = "albums") { ReleaseRow(albumsShown, order = newestFirst) { openRelease(it) } }
                val link = p?.moreAlbums
                if (allAlbums == null && link != null) item(key = "albums_more") {
                    TextButton(onClick = { loadMoreReleases(link, true) }, Modifier.padding(start = 8.dp), enabled = !loadingMore) {
                        Text(if (loadingMore) "Cargando…" else "Ver todos los álbumes")
                    }
                }
            }
            if (tab == 0 && singlesShown.isNotEmpty()) {
                item(key = "h_singles") { SectionTitle("Sencillos y EP") }
                item(key = "singles") { ReleaseRow(singlesShown, order = newestFirst) { openRelease(it) } }
                val link = p?.moreSingles
                if (allSingles == null && link != null) item(key = "singles_more") {
                    TextButton(onClick = { loadMoreReleases(link, false) }, Modifier.padding(start = 8.dp), enabled = !loadingMore) {
                        Text(if (loadingMore) "Cargando…" else "Ver todos los sencillos")
                    }
                }
            }
            if (tab == 0 && appears.isNotEmpty()) {
                item(key = "h_appears") { SectionTitle("Colaboraciones y apariciones") }
                item(key = "appears") { ReleaseRow(appears, showArtist = true, order = newestFirst) { openRelease(it) } }
            }

            // ---- parecidos y biografía ----
            val similar = p?.similar ?: emptyList()
            if (tab == 0 && similar.isNotEmpty()) {
                item(key = "h_sim") { SectionTitle("Artistas parecidos") }
                item(key = "sim") {
                    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(similar, key = { it.browseId.ifBlank { it.name } }) { a ->
                            Column(
                                Modifier.width(92.dp).clip(RoundedCornerShape(12.dp))
                                    .clickable { if (a.browseId.isNotBlank()) Nav.openRemoteArtist(a.name, a.browseId) }.padding(6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                ArtistAvatar(a.thumb.ifBlank { null }, a.name, Modifier.size(76.dp))
                                Text(a.name, Modifier.padding(top = 4.dp), maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                                    style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }
        }
    }

    when (dlg) {
        1 -> ActionSheet(name, subtitle, photo, buildList {
            add(Act("Reproducir", Icons.Default.PlayArrow) { playAll(false) })
            add(Act("Aleatorio", Icons.Default.Shuffle) { playAll(true) })
            if (Radios.enabled) {
                add(Act("Iniciar radio del artista", Icons.Default.Radio) { Radios.startArtist(name, p?.browseId ?: knownId) })
                add(Act("Elegir tipo de radio…", Icons.Default.Tune) { dlg = 3 })
            }
            if (mine.isNotEmpty()) {
                add(Act("Reproducir a continuación", Icons.Default.SkipNext) { playNextAll(mine) })
                add(Act("Agregar a la cola", Icons.Default.QueueMusic) { enqueueAll(mine) })
                add(Act("Agregar a una lista de reproducción…", Icons.Default.PlaylistAdd) { dlg = 2 })
            }
            add(Act(if (following) "Dejar de seguir" else "Seguir", if (following) Icons.Default.RemoveCircleOutline else Icons.Default.PersonAdd) { toggleFollow() })
            add(Act("Actualizar el perfil", Icons.Default.Refresh) { scope.launch { load(true) } })
            add(Act("No recomendar a este artista", Icons.Default.Block) { dislikeArtist(name) })
        }) { dlg = 0 }
        2 -> AddToPlaylistDialog(mine.map { it.toPlaylistSong() }) { dlg = 0 }
        3 -> RadioModeSheet(name, photo, { m -> Radios.startArtist(name, p?.browseId ?: knownId, m) }) { dlg = 0 }
    }
}

/** Fila horizontal de discos (álbumes, sencillos o apariciones). */
/** Todas las canciones del artista en orden de popularidad, en una hoja que se cierra deslizando. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun AllSongsSheet(name: String, songs: List<Remote>, loading: Boolean, onDismiss: () -> Unit) {
    androidx.compose.material3.ModalBottomSheet(onDismissRequest = onDismiss,
        sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Text("Populares de $name", Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.titleMedium,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (loading) androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp))
        LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false), contentPadding = PaddingValues(bottom = 24.dp)) {
            itemsIndexed(songs, key = { _, r -> r.id }) { i, r -> RemoteRow(r) { PlayerController.playRemote(songs, i) } }
        }
    }
}

@Composable
private fun ReleaseRow(list: List<ArtistRelease>, showArtist: Boolean = false, order: Boolean = true, onClick: (ArtistRelease) -> Unit) {
    val row = androidx.compose.foundation.lazy.rememberLazyListState()
    // al cambiar «más nuevos / más antiguos» la fila vuelve al principio (no se queda en el disco que estabas mirando)
    var shownOrder by rememberSaveable { mutableStateOf(order) }
    LaunchedEffect(order) { if (shownOrder != order) { row.scrollToItem(0); shownOrder = order } }
    LazyRow(state = row, contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(list, key = { it.browseId.ifBlank { it.name + it.year } }) { r ->
            Column(Modifier.width(124.dp).clip(RoundedCornerShape(12.dp)).clickable { onClick(r) }.padding(6.dp)) {
                Cover(r.thumb.ifBlank { null }, Modifier.size(112.dp), 10.dp)
                Text(r.name, Modifier.padding(top = 4.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                val sub = listOfNotNull(
                    r.artist.takeIf { showArtist && it.isNotBlank() },
                    r.year.takeIf { it > 0 }?.toString(),
                    r.kind.takeIf { it.isNotBlank() && !showArtist }
                ).joinToString(" · ")
                if (sub.isNotBlank()) Text(sub, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Hoja para elegir el tipo de radio (solo del artista / parecidas / descubrir). Marca cuál es la predeterminada de Ajustes. */
@Composable
fun RadioModeSheet(title: String, cover: Any?, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    ActionSheet("Radio de $title", "Elegí cómo querés escuchar", cover, RadioMode.all.map { m ->
        Act(Radios.modeLabel(m) + if (m == Radios.defaultMode()) " (tu predeterminada)" else "", when (m) {
            RadioMode.ARTIST -> Icons.Default.Person
            RadioMode.DISCOVER -> Icons.Default.Explore
            else -> Icons.Default.Radio
        }) { onPick(m) }
    }, onDismiss)
}


/** Foto panorámica arriba (llena el ancho, sin bordes) con «volver» a la izquierda y «opciones» a la derecha. */
@Composable
private fun ArtistHero(photo: String?, name: String, onBack: () -> Unit, onMenu: () -> Unit) {
    val bg = MaterialTheme.colorScheme.background
    Box(Modifier.fillMaxWidth().aspectRatio(1.6f)) {
        if (!photo.isNullOrBlank()) AsyncImage(
            model = photo, contentDescription = null, contentScale = ContentScale.Crop,
            alignment = androidx.compose.ui.BiasAlignment(0f, -0.4f), modifier = Modifier.fillMaxSize()
        ) else Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
            Text(artistInitial(name), style = MaterialTheme.typography.displayLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Box(Modifier.fillMaxWidth().fillMaxHeight(0.4f).align(Alignment.BottomCenter).background(Brush.verticalGradient(listOf(Color.Transparent, bg))))
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            val scrim = Modifier.size(40.dp).background(Color.Black.copy(alpha = 0.35f), CircleShape)
            val tint = IconButtonDefaults.iconButtonColors(contentColor = Color.White)
            IconButton(onClick = onBack, scrim, colors = tint) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver") }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onMenu, scrim, colors = tint) { Icon(Icons.Default.MoreVert, "Opciones") }
        }
    }
}
