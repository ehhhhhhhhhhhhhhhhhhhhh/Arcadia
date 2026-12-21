package com.bibliotecayt.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
    var newestFirst by rememberSaveable { mutableStateOf(true) }
    var showAllMine by remember(key) { mutableStateOf(false) }
    var showAllPopular by remember(key) { mutableStateOf(false) }
    var bioOpen by remember(key) { mutableStateOf(false) }
    var dlg by remember { mutableIntStateOf(0) }
    val sel = remember { Selection() }
    BackHandler(sel.active) { sel.clear() }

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
            loadingMore = true
            try {
                val got = withContext(Dispatchers.IO) { InnerTube.artistReleases(link) }
                val p = page
                if (albumsList) allAlbums = mergeReleases(p?.albums ?: emptyList(), got) else allSingles = mergeReleases(p?.singles ?: emptyList(), got)
            } catch (e: CancellationException) { throw e }
            catch (e: NetBlocked) { toast(e.message ?: "Conexión no permitida por el modo de consumo") }
            catch (e: Exception) { toast("No se pudo cargar la discografía completa") }
            finally { loadingMore = false }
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
    val photo: Any? = p?.thumb?.takeIf { it.isNotBlank() } ?: followedRow?.thumb ?: local?.cover
    val mine = local?.songs ?: emptyList()
    val popular = allSongs ?: p?.topSongs ?: emptyList()
    val following = localKey in followedKeys
    val favs by FavArtists.all.collectAsState()
    val isFav = localKey in favs
    val albumsShown = remember(p, allAlbums, newestFirst) { sortReleases(dedupeReleases(allAlbums ?: p?.albums ?: emptyList()), newestFirst) }
    val singlesShown = remember(p, allSingles, newestFirst) { sortReleases(dedupeReleases(allSingles ?: p?.singles ?: emptyList()), newestFirst) }
    val appears = remember(p, newestFirst) { sortReleases(dedupeReleases(p?.appearsOn ?: emptyList()), newestFirst) }
    val subtitle = buildList {
        if (mine.isNotEmpty()) add("${mine.size} canciones tuyas")
        p?.subscribers?.takeIf { it.isNotBlank() }?.let { add(it) }
    }.joinToString(" · ").ifBlank { "Artista" }

    fun playAll(shuffle: Boolean) {
        when {
            mine.isNotEmpty() -> playList(mine, 0, shuffle)
            popular.isNotEmpty() -> PlayerController.playRemote(popular, 0, shuffle)
            else -> Radios.startArtist(name, p?.browseId ?: knownId, RadioMode.ARTIST)
        }
    }

    fun toggleFollow() {
        scope.launch {
            Catalog.toggleFollow(name, p?.browseId ?: knownId, p?.thumb?.takeIf { it.isNotBlank() } ?: local?.cover)
            toast(if (following) "Dejaste de seguir a $name" else "Ahora seguís a $name")
        }
    }

    fun openRelease(r: ArtistRelease) = Nav.openAlbumFromArtist(r.browseId, key)

    Column(Modifier.fillMaxSize()) {
        if (sel.active) SelectionBar(sel, mine)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
            item(key = "header") {
                DetailHeader(photo, name, subtitle, onBack, { dlg = 1 }, onPlay = { playAll(false) }, onShuffle = { playAll(true) }, round = true) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (following) FilledTonalButton(onClick = { toggleFollow() }) {
                                Icon(Icons.Default.Check, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Siguiendo")
                            } else OutlinedButton(onClick = { toggleFollow() }) {
                                Icon(Icons.Default.PersonAdd, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Seguir")
                            }
                            if (Radios.enabled) FilledTonalIconButton(onClick = { Radios.startArtist(name, p?.browseId ?: knownId) }) {
                                Icon(Icons.Default.Radio, "Radio del artista")
                            }
                            // Favorito: independiente de Seguir; influye en las recomendaciones y aparece en la biblioteca
                            IconButton(onClick = {
                                Haptics.fire("like")
                                FavArtists.toggle(name, p?.browseId ?: knownId, p?.thumb?.takeIf { it.isNotBlank() } ?: local?.cover as? String)
                            }) {
                                Icon(if (isFav) Icons.Default.Favorite else Icons.Default.FavoriteBorder, if (isFav) "Quitar de artistas favoritos" else "Marcar artista como favorito",
                                    tint = if (isFav) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        if (mine.isNotEmpty()) DownloadStatus(mine)
                        if (loading) Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                            Text("  Cargando el perfil…", style = MaterialTheme.typography.bodySmall)
                        }
                        error?.let {
                            Text(it, Modifier.padding(horizontal = 16.dp, vertical = 6.dp), color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
                        }
                    }
                }
            }

            // ---- tus canciones (están al instante, sin esperar a internet) ----
            if (mine.isNotEmpty()) {
                item(key = "h_mine") { SectionTitle("Tus canciones") }
                val limit = if (showAllMine || mine.size <= 8) mine.size else 5
                itemsIndexed(mine.take(limit), key = { _, t -> "m_" + t.videoId }) { i, t ->
                    SongRow(t, onClick = { playList(mine, i) }, sel = sel)
                }
                if (mine.size > limit) item(key = "mine_more") {
                    TextButton(onClick = { showAllMine = true }, Modifier.padding(start = 8.dp)) { Text("Ver las ${mine.size} canciones") }
                }
            }

            // ---- populares ----
            if (popular.isNotEmpty()) {
                item(key = "h_pop") { SectionTitle("Populares") }
                val limit = if (showAllPopular) popular.size else minOf(5, popular.size)
                itemsIndexed(popular.take(limit), key = { _, r -> "p_" + r.id }) { i, r ->
                    RemoteRow(r) { PlayerController.playRemote(popular, i) }
                }
                if (!showAllPopular && popular.size > limit) item(key = "pop_more") {
                    TextButton(onClick = { showAllPopular = true }, Modifier.padding(start = 8.dp)) { Text("Ver más populares") }
                }
                val moreId = p?.moreSongsBrowseId
                if (showAllPopular && allSongs == null && moreId != null) item(key = "pop_all") {
                    TextButton(onClick = { loadMoreSongs(moreId) }, Modifier.padding(start = 8.dp), enabled = !loadingMore) {
                        Text(if (loadingMore) "Cargando…" else "Cargar todas las canciones del artista")
                    }
                }
            }

            // ---- discografía ----
            if (albumsShown.isNotEmpty() || singlesShown.isNotEmpty() || appears.isNotEmpty()) {
                item(key = "order") {
                    Row(Modifier.padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = newestFirst, onClick = { newestFirst = true }, label = { Text("Más nuevos primero") })
                        FilterChip(selected = !newestFirst, onClick = { newestFirst = false }, label = { Text("Más antiguos primero") })
                    }
                }
            }
            if (albumsShown.isNotEmpty()) {
                item(key = "h_albums") { SectionTitle("Álbumes") }
                item(key = "albums") { ReleaseRow(albumsShown) { openRelease(it) } }
                val link = p?.moreAlbums
                if (allAlbums == null && link != null) item(key = "albums_more") {
                    TextButton(onClick = { loadMoreReleases(link, true) }, Modifier.padding(start = 8.dp), enabled = !loadingMore) {
                        Text(if (loadingMore) "Cargando…" else "Ver todos los álbumes")
                    }
                }
            }
            if (singlesShown.isNotEmpty()) {
                item(key = "h_singles") { SectionTitle("Sencillos y EP") }
                item(key = "singles") { ReleaseRow(singlesShown) { openRelease(it) } }
                val link = p?.moreSingles
                if (allSingles == null && link != null) item(key = "singles_more") {
                    TextButton(onClick = { loadMoreReleases(link, false) }, Modifier.padding(start = 8.dp), enabled = !loadingMore) {
                        Text(if (loadingMore) "Cargando…" else "Ver todos los sencillos")
                    }
                }
            }
            if (appears.isNotEmpty()) {
                item(key = "h_appears") { SectionTitle("Colaboraciones y apariciones") }
                item(key = "appears") { ReleaseRow(appears, showArtist = true) { openRelease(it) } }
            }

            // ---- parecidos y biografía ----
            val similar = p?.similar ?: emptyList()
            if (similar.isNotEmpty()) {
                item(key = "h_sim") { SectionTitle("Artistas parecidos") }
                item(key = "sim") {
                    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(similar, key = { it.browseId.ifBlank { it.name } }) { a ->
                            Column(
                                Modifier.width(92.dp).clip(RoundedCornerShape(12.dp))
                                    .clickable { if (a.browseId.isNotBlank()) Nav.openRemoteArtist(a.name, a.browseId) }.padding(6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                PersonPhoto(a.thumb.ifBlank { null }, Modifier.size(76.dp), 38.dp)
                                Text(a.name, Modifier.padding(top = 4.dp), maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                                    style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }
            val bio = p?.bio.orEmpty()
            if (bio.isNotBlank()) {
                item(key = "h_bio") { SectionTitle("Acerca de") }
                item(key = "bio") {
                    Column(Modifier.padding(horizontal = 16.dp)) {
                        Text(bio, maxLines = if (bioOpen) Int.MAX_VALUE else 4, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                        TextButton(onClick = { bioOpen = !bioOpen }) { Text(if (bioOpen) "Ver menos" else "Ver más") }
                        Text("Datos de YouTube Music, guardados en tu celular.", style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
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
@Composable
private fun ReleaseRow(list: List<ArtistRelease>, showArtist: Boolean = false, onClick: (ArtistRelease) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
