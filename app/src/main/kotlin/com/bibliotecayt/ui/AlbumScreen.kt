package com.bibliotecayt.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bibliotecayt.App
import com.bibliotecayt.data.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Pantalla de un álbum. Sirve para dos casos:
 *  - un álbum de tu biblioteca (clave normal): muestra tus canciones en el orden real del álbum y, si lo pedís
 *    (botón o automático, según Ajustes), completa con las que te faltan de YouTube Music;
 *  - un álbum de la nube que todavía no tenés (clave "yt:<browseId>"): lo muestra completo para escuchar, descargar o guardar.
 */
@Composable
fun AlbumScreen(key: String, onBack: () -> Unit) {
    val s = App.settings
    val scope = rememberCoroutineScope()
    val albums by Store.albums.collectAsState()
    val liked by Store.likedIds.collectAsState()
    val favKeys by Catalog.favAlbumKeys.collectAsState()
    val albumLinks by Catalog.albumLinks.collectAsState()
    val remoteId = key.takeIf { it.startsWith("yt:") }?.removePrefix("yt:")

    var page by remember(key) { mutableStateOf<AlbumPageData?>(null) }
    var loading by remember(key) { mutableStateOf(false) }
    var error by remember(key) { mutableStateOf<String?>(null) }
    var showAll by remember(key) { mutableStateOf(false) }
    var dlg by remember { mutableIntStateOf(0) }
    val sel = remember { Selection() }
    BackHandler(sel.active && !PlayerUi.open) { sel.clear() }

    val local: Album? = remember(albums, page, key) {
        val list = albums ?: return@remember null
        if (remoteId != null) page?.let { p -> list.firstOrNull { it.key == albumKeyOf(p.artist, p.name) } }
        else list.firstOrNull { it.key == key }
    }

    // Un álbum de la biblioteca que desapareció (se quitó) vuelve a la lista.
    LaunchedEffect(albums, key) { if (remoteId == null && albums != null && local == null) onBack() }

    suspend fun load(force: Boolean, byUser: Boolean) {
        loading = true; error = null
        try {
            val p = if (remoteId != null) Catalog.album(remoteId, force)
            else local?.let { Catalog.completeAlbum(it.name, it.artist, force) }
            if (p != null) { page = p; if (byUser) showAll = true }
            else if (byUser || remoteId != null) error = "No encontré este álbum completo en YouTube Music."
        } catch (e: CancellationException) { throw e }
        catch (e: NetBlocked) { error = e.message }
        catch (e: Exception) { error = "No se pudo cargar el álbum. Probá de nuevo con conexión." }
        finally { loading = false }
    }

    LaunchedEffect(key, local?.key) {
        if (remoteId != null) {
            page = Catalog.cachedAlbum(remoteId)
            load(false, false)
        } else if (local != null && page == null) {
            val cached = Catalog.cachedAlbumFor(local.name, local.artist)
            if (cached != null) page = cached
            else if (s.albumAutoComplete && NetPolicy.allowed(NetFeature.SEARCH)) load(false, false)
        }
    }

    val cover = local?.cover ?: page?.thumb
    val name = local?.name ?: page?.name ?: ""
    val artist = local?.artist ?: page?.artist ?: ""
    val mode = s.albumSongsMode
    val merged = remember(local, page) { mergeAlbum(local?.songs?.map { it.toRef() } ?: emptyList(), page?.tracks ?: emptyList()) }
    val displayAll = remoteId != null || showAll || mode == "all"
    val libByKey = remember(local) { local?.songs?.associateBy { it.videoId } ?: emptyMap() }

    val shown: List<MergedRow> = remember(merged, displayAll, mode, liked) {
        var r = if (displayAll) merged.rows else merged.rows.filter { it.inLibrary }
        if (mode == "favs" && remoteId == null) r = r.filter { row -> row.videoId?.let { it in liked } == true }
        r
    }
    val playable: List<LibSong> = remember(shown, cover, name, artist, libByKey) {
        shown.map { row ->
            row.local?.let { libByKey[it.key] }
                ?: LibSong(row.videoId ?: ("x_" + row.title), row.title, row.remote?.artist?.ifBlank { artist } ?: artist, name, cover, row.durationSec, null, 0L)
        }
    }

    val year = page?.year?.takeIf { it > 0 } ?: local?.songs?.maxOfOrNull { it.year }?.takeIf { it > 0 }
    val subtitle = buildList {
        if (artist.isNotBlank()) add(artist)
        if (year != null) add(year.toString())
        add("${shown.size} canciones")
        val secs = shown.sumOf { it.durationSec }
        if (secs > 0) add(fmtLong(secs))
    }.joinToString(" · ")
    // El corazón es de ESTA edición (browseId); las filas antiguas solo valen para la edición vinculada a su clave.
    val editionId = page?.browseId ?: remoteId
    val favKeysOfAlbum = setOfNotNull(albumKeyOf(artist, name), local?.key)
    val isFav = albumFavState(favKeys, editionId, favKeysOfAlbum, albumLinks)

    Column(Modifier.fillMaxSize()) {
        if (sel.active) SelectionBar(sel, playable)
        val keptState = androidx.compose.foundation.lazy.rememberLazyListState()
        val kept = keepInPlace(keptState, sel.active)
        LazyColumn(state = keptState, modifier = Modifier.fillMaxSize().then(kept.modifier), contentPadding = PaddingValues(top = kept.top, bottom = 16.dp)) {
            item(key = "header") {
                DetailHeader(cover, name, subtitle, onBack, { dlg = 1 },
                    onPlay = { if (playable.isNotEmpty()) playList(playable, 0) },
                    onShuffle = { if (playable.isNotEmpty()) playList(playable, 0, true) }) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (artist.isNotBlank()) Row(
                            Modifier.clip(RoundedCornerShape(8.dp)).clickable { Nav.openArtist(norm(artist)) }.padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Person, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(4.dp))
                            Text(artist, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                        }
                        IconButton(onClick = { scope.launch { Catalog.toggleFavAlbum(name, artist, cover, editionId, setOfNotNull(local?.key)) } }, Modifier.size(36.dp)) {
                            Icon(if (isFav) Icons.Default.Favorite else Icons.Default.FavoriteBorder, if (isFav) "Quitar el álbum de favoritos" else "Álbum favorito",
                                Modifier.size(22.dp), tint = if (isFav) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    DownloadStatus(playable)
                    when {
                        loading -> Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                            Text("  Buscando el álbum completo…", style = MaterialTheme.typography.bodySmall)
                        }
                        local != null && page == null && (s.albumCompleteBtn || mode == "all") ->
                            OutlinedButton(onClick = { scope.launch { load(false, true) } }, Modifier.padding(top = 10.dp)) {
                                Icon(Icons.Default.CloudDownload, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Completar álbum")
                            }
                        local != null && page != null && !displayAll && merged.missingCount > 0 ->
                            OutlinedButton(onClick = { showAll = true }, Modifier.padding(top = 10.dp)) {
                                Text("Ver las ${merged.rows.size} canciones del álbum (${merged.missingCount} que no tenés)")
                            }
                        local != null && page != null && displayAll && remoteId == null && mode != "all" && merged.missingCount > 0 ->
                            TextButton(onClick = { showAll = false }, Modifier.padding(top = 6.dp)) { Text("Mostrar solo las que tengo") }
                    }
                    error?.let { Text(it, Modifier.padding(horizontal = 16.dp, vertical = 6.dp), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                }
            }
            }
            itemsIndexed(shown, key = { i, row -> row.local?.key ?: row.videoId ?: "i$i" }) { i, row ->
                val number = row.trackNo.takeIf { it > 0 } ?: (i + 1)
                val song = playable.getOrNull(i) ?: return@itemsIndexed
                if (row.inLibrary) SongRow(song, onClick = { playList(playable, i) }, index = number, sel = sel)
                else AlbumMissingRow(song.toRemote(), number) { playList(playable, i) }
            }
            if (displayAll && merged.duplicates.isNotEmpty()) item(key = "dups") {
                Text("Hay ${merged.duplicates.size} copia(s) repetida(s) de canciones de este álbum en tu biblioteca; acá se muestra una sola.",
                    Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }

    when (dlg) {
        1 -> ActionSheet(name, artist, cover, buildList {
            add(Act("Reproducir", Icons.Default.PlayArrow) { if (playable.isNotEmpty()) playList(playable, 0) })
            add(Act("Aleatorio", Icons.Default.Shuffle) { if (playable.isNotEmpty()) playList(playable, 0, true) })
            add(Act("Reproducir a continuación", Icons.Default.SkipNext) { playNextAll(playable) })
            add(Act("Agregar a la cola", Icons.Default.QueueMusic) { enqueueAll(playable) })
            add(Act("Agregar a una lista de reproducción…", Icons.Default.PlaylistAdd) { dlg = 2 })
            if (playable.any { !it.downloaded }) add(Act("Descargar las que faltan", Icons.Default.Download) { Playlists.downloadMissingSongs(playable) })
            add(Act(if (isFav) "Quitar el álbum de favoritos" else "Marcar el álbum como favorito", if (isFav) Icons.Default.Favorite else Icons.Default.FavoriteBorder) {
                scope.launch { Catalog.toggleFavAlbum(name, artist, cover, editionId, setOfNotNull(local?.key)) }
            })
            add(Act("Marcar todas las canciones como favoritas", Icons.Default.Favorite) {
                val toAdd = playable.filter { it.videoId.length == 11 && it.videoId !in liked }
                scope.launch { Playlists.addSongs(FAV_ID, toAdd.map { it.toPlaylistSong(FAV_ID) }) }
                if (toAdd.isNotEmpty()) SavedAlbums.trigger(SaveTrigger.SONG_LIKED, name, artist, cover)
                toast(if (toAdd.isEmpty()) "Ya estaban todas en Favoritas" else "${toAdd.size} canciones agregadas a Favoritas")
            })
            if (Radios.enabled && playable.any { it.videoId.length == 11 }) {
                add(Act("Iniciar radio del álbum", Icons.Default.Radio) { Radios.startAlbum(playable.map { it.toRemote() }, artist) })
                add(Act("Elegir tipo de radio…", Icons.Default.Tune) { dlg = 5 })
            }
            if (artist.isNotBlank()) add(Act("Ir al artista", Icons.Default.Person) { Nav.openArtist(norm(artist)) })
            if (local != null || remoteId != null) add(Act("Actualizar los datos del álbum", Icons.Default.Refresh) { scope.launch { load(true, true) } })
            if (local != null) {
                add(Act("Editar álbum", Icons.Default.Edit) { dlg = 3 })
                add(Act("Quitar de la biblioteca", Icons.Default.Delete, true) { dlg = 4 })
            }
        }) { dlg = 0 }
        2 -> AddToPlaylistDialog(playable.map { it.toPlaylistSong() }) { dlg = 0 }
        5 -> RadioModeSheet(name, cover, { m -> Radios.startAlbum(playable.map { it.toRemote() }, artist, m) }) { dlg = 0 }
        3, 4 -> { if (local != null) AlbumDialogs(dlg, { dlg = it }, local, onRemoved = onBack) else dlg = 0 }
    }
}

/** Abre un álbum que no está en tu biblioteca buscándolo por nombre y artista (usa la copia guardada si ya se vio antes). */
fun openAlbumByName(name: String, artist: String) {
    App.scope.launch {
        try {
            val known = Catalog.cachedAlbumFor(name, artist)
            if (known != null) { Nav.openRemoteAlbum(known.browseId); return@launch }
            toast("Buscando el álbum…")
            val p = Catalog.completeAlbum(name, artist)
            if (p != null) Nav.openRemoteAlbum(p.browseId) else { Nav.fromPlayer = false; toast("No encontré este álbum en YouTube Music") }
        } catch (e: CancellationException) { throw e }
        catch (e: NetBlocked) { Nav.fromPlayer = false; toast(e.message ?: "Conexión no permitida por el modo de consumo") }
        catch (e: Exception) { Nav.fromPlayer = false; toast("No se pudo buscar el álbum. Probá de nuevo con conexión.") }
    }
}

/** Una canción del álbum que todavía no está en tu biblioteca: se puede escuchar, guardar con ♥ o descargar. */
@Composable
private fun AlbumMissingRow(r: Remote, number: Int, onClick: () -> Unit) {
    var sheet by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().tap(onClick, { sheet = true }).padding(start = 16.dp, top = rowVPad(), bottom = rowVPad()),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(number.toString(), Modifier.width(30.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.weight(1f)) {
            Text(r.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
            Row(verticalAlignment = Alignment.CenterVertically) {
                DownloadBadge(r.id)
                Icon(Icons.Default.CloudQueue, "En la nube", Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    buildString { append(" "); append(r.artist); if (r.durationSec > 0) append(" · ").append(fmtDuration(r.durationSec)) },
                    maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        HeartButton(r)
        IconButton(onClick = { sheet = true }) { Icon(Icons.Default.MoreVert, "Opciones") }
    }
    SongMenu(r, sheet, { sheet = false })
}
