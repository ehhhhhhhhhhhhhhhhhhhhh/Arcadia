package com.bibliotecayt.ui

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.bibliotecayt.App
import com.bibliotecayt.data.*
import com.bibliotecayt.player.PlayerController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

// ---------------- utilidades compartidas ----------------
/** "3 h 20 min" / "45 min". */
fun fmtLong(sec: Long): String {
    val m = (sec / 60).toInt()
    return if (m >= 60) "${m / 60} h ${m % 60} min" else "${maxOf(m, if (sec > 0) 1 else 0)} min"
}

/** Reproduce una lista de la biblioteca desde [index] (respeta "tocar reproduce toda la lista" y el aleatorio). */
fun playList(list: List<LibSong>, index: Int, shuffle: Boolean = false) {
    PlayerController.playSongs(list, index, shuffle)
    if (App.settings.openPlayerOnPlay) openPlayer()
}

fun enqueueAll(list: List<LibSong>) { list.forEach { PlayerController.enqueue(it.toRemote()) }; toast("Agregadas a la cola") }
fun playNextAll(list: List<LibSong>) { list.asReversed().forEach { PlayerController.playNextRemote(it.toRemote()) }; toast("Se reproducen a continuación") }

@Composable
fun YesNoDialog(title: String, text: String, onYes: () -> Unit, onNo: () -> Unit) {
    AlertDialog(
        onDismissRequest = onNo, title = { Text(title) }, text = { Text(text) },
        confirmButton = { TextButton(onClick = onYes) { Text("Sí") } },
        dismissButton = { TextButton(onClick = onNo) { Text("No") } }
    )
}

@Composable
fun DetailHeader(
    cover: Any?, title: String, subtitle: String, onBack: () -> Unit, onMenu: () -> Unit,
    onPlay: () -> Unit, onShuffle: () -> Unit, round: Boolean = false, extra: @Composable () -> Unit = {}
) {
    val s = App.settings
    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver") }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onMenu) { Icon(Icons.Default.MoreVert, "Opciones") }
        }
        if (round) ArtistAvatar(cover as? String, title, Modifier.fillMaxWidth(0.5f).aspectRatio(1f))
        else Cover(cover, Modifier.fillMaxWidth(0.6f).aspectRatio(if (s.coverRatio == "r43") 4f / 3f else 1f))
        Text(title, Modifier.padding(top = 12.dp, start = 16.dp, end = 16.dp), style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(subtitle, Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            FilledTonalButton(onClick = onPlay, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp), modifier = Modifier.height(36.dp)) {
                Icon(Icons.Default.PlayArrow, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("Reproducir", style = MaterialTheme.typography.labelLarge)
            }
            OutlinedButton(onClick = onShuffle, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp), modifier = Modifier.height(36.dp)) {
                Icon(Icons.Default.Shuffle, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("Aleatorio", style = MaterialTheme.typography.labelLarge)
            }
        }
        extra()
    }
}

/** Botón "Descargar N que faltan" o la marca azul de "Descargada". */
@Composable
fun DownloadStatus(songs: List<LibSong>) {
    if (songs.isEmpty()) return
    val saved by Saved.ids.collectAsState()
    val have = songs.count { it.downloaded || it.videoId in saved }
    if (have == songs.size) {
        Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.CheckCircle, null, Modifier.size(16.dp), tint = DownloadBlue)
            Text("  Descargada", color = DownloadBlue, style = MaterialTheme.typography.labelLarge)
        }
    } else Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = { Playlists.downloadMissingSongs(songs) }, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp), modifier = Modifier.height(32.dp)) {
            Icon(Icons.Default.Download, null, Modifier.size(16.dp)); Spacer(Modifier.width(4.dp))
            Text("Descargar ${songs.size - have} que faltan", style = MaterialTheme.typography.labelMedium)
        }
        Text("· $have de ${songs.size}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ---------------- modo clásico: Biblioteca con secciones adentro ----------------
@Composable
fun LibraryScreen(onPlayVideo: (Track) -> Unit) {
    Column(Modifier.fillMaxSize()) {
        ScrollableTabRow(selectedTabIndex = UiState.libSection.coerceIn(0, 4), edgePadding = 8.dp) {
            listOf("Listas", "Álbumes", "Artistas", "Canciones", "Videos").forEachIndexed { i, t ->
                Tab(selected = UiState.libSection == i, onClick = { UiState.libSection = i }, text = { Text(t, maxLines = 1) })
            }
        }
        Box(Modifier.weight(1f)) {
            when (UiState.libSection) {
                0 -> ListsTab()
                1 -> AlbumsTab()
                2 -> ArtistsTab()
                3 -> SongsTab()
                else -> VideosTab(onPlayVideo)
            }
        }
    }
}

// ---------------- importar canciones de una carpeta ----------------
/** Pregunta cómo importar, abre el selector de carpeta y arranca. No copia: usa los archivos donde están (o los mueve). */
@Composable
fun ImportFolderFlow(onClose: () -> Unit) {
    val ctx = LocalContext.current
    var move by remember { mutableStateOf<Boolean?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching {
                ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            }
            LocalImport.start(uri, move == true)
        }
        onClose()
    }
    LaunchedEffect(move) { if (move != null) picker.launch(null) }
    if (move == null) AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Importar canciones") },
        text = { Text("Elegí la carpeta con tu música.\n\n• Usar donde están: no se copia ni se mueve nada; la app lee los archivos de esa carpeta.\n• Mover a la app: se pasan a la carpeta de la biblioteca y se borran de su lugar original.") },
        confirmButton = { TextButton(onClick = { move = false }) { Text("Usar donde están") } },
        dismissButton = {
            Row { TextButton(onClick = { move = true }) { Text("Mover") }; TextButton(onClick = onClose) { Text("Cancelar") } }
        }
    )
}

// ---------------- Biblioteca (todas las canciones) ----------------
@Composable
fun SortDialog(onDismiss: () -> Unit, onShuffleNow: () -> Unit) {
    val s = App.settings
    val cur = SortKey.of(s.sortKey)
    val textual = cur == SortKey.TITLE || cur == SortKey.ARTIST || cur == SortKey.ALBUM
    @Composable
    fun Choice(selected: Boolean, label: String, onClick: () -> Unit) {
        Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            RadioButton(selected, onClick); Text(label)
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text("Ordenar canciones") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Ordenar por", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                SortKey.values().forEach { k -> Choice(cur == k, k.label) { s.sortKey = k.id } }
                if (cur == SortKey.RANDOM) {
                    TextButton(onClick = { onShuffleNow(); onDismiss() }) { Icon(Icons.Default.Shuffle, null); Spacer(Modifier.width(6.dp)); Text("Mezclar de nuevo") }
                } else {
                    Text("Dirección", Modifier.padding(top = 10.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    Choice(s.sortAsc, cur.dirLabel(true)) { s.sortAsc = true }
                    Choice(!s.sortAsc, cur.dirLabel(false)) { s.sortAsc = false }
                }
                if (textual) {
                    Text("Números y símbolos", Modifier.padding(top = 10.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    Choice(s.sortSymbols == "first", "Al principio") { s.sortSymbols = "first" }
                    Choice(s.sortSymbols == "last", "Al final") { s.sortSymbols = "last" }
                    Choice(s.sortSymbols == "mixed", "Mezclados con las letras") { s.sortSymbols = "mixed" }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Listo") } }
    )
}

@Composable
fun SongsTab() {
    val s = App.settings
    val lib by Store.library.collectAsState()
    val played by Store.played.collectAsState()
    var q by rememberSaveable { mutableStateOf("") }
    var sortDlg by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    var more by remember { mutableStateOf(false) }
    var seed by remember { mutableLongStateOf(System.nanoTime()) }
    val sel = remember { Selection() }
    BackHandler(sel.active && !PlayerUi.open) { sel.clear() }
    val spec = SortSpec(SortKey.of(s.sortKey), s.sortAsc, s.sortSymbols)

    val list by produceState(emptyList<LibSong>(), lib, played, q, spec, seed) {
        if (q.isNotEmpty()) delay(150)
        value = withContext(Dispatchers.Default) {
            val l = lib ?: emptyList()
            val f = if (q.isBlank()) l else {
                val n = norm(q)
                l.filter { norm(it.title).contains(n) || norm(it.artist).contains(n) || norm(it.album ?: "").contains(n) }
            }
            sortSongs(f, spec, played, seed)
        }
    }

    Column(Modifier.fillMaxSize()) {
        if (sel.active) SelectionBar(sel, list) else {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { SearchField(q, { q = it }, "Buscar en tu biblioteca") }
                IconButton(onClick = { sortDlg = true }) { Icon(Icons.Default.SwapVert, "Ordenar") }
                Box {
                    IconButton(onClick = { more = true }) { Icon(Icons.Default.MoreVert, "Más") }
                    DropdownMenu(more, { more = false }) {
                        DropdownMenuItem(text = { Text("Seleccionar varias") }, leadingIcon = { Icon(Icons.Default.Checklist, null) },
                            onClick = { more = false; sel.begin() })
                        DropdownMenuItem(text = { Text("Importar carpeta de música") }, leadingIcon = { Icon(Icons.Default.FolderOpen, null) },
                            onClick = { more = false; importing = true })
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${list.size} canciones · ${fmtLong(list.sumOf { it.durationSec })}", Modifier.weight(1f),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FilledTonalButton(onClick = { playList(list, 0, shuffle = true) }, enabled = list.isNotEmpty(),
                    contentPadding = PaddingValues(horizontal = 14.dp)) {
                    Icon(Icons.Default.Shuffle, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Aleatorio")
                }
                IconButton(onClick = { playList(list, 0) }, enabled = list.isNotEmpty()) { Icon(Icons.Default.PlayArrow, "Reproducir todo") }
            }
        }
        when {
            lib == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            list.isEmpty() -> EmptyHint(if (lib.orEmpty().isEmpty()) "Acá aparecen todas tus canciones: las descargadas y las que guardaste en tus listas." else "Sin resultados")
            else -> {
                // índice A–Z: solo si la lista está ordenada A → Z por título, artista o álbum
                val azKey = spec.key == SortKey.TITLE || spec.key == SortKey.ARTIST || spec.key == SortKey.ALBUM
                val azOn = azEnabled(azKey && spec.asc)
                val azTexts = if (!azOn) emptyList() else remember(list, spec.key) {
                    list.map { when (spec.key) { SortKey.ARTIST -> it.artist; SortKey.ALBUM -> it.album ?: ""; else -> it.title } }
                }
                Box(Modifier.fillMaxSize()) {
                    val kept = keepInPlace(UiState.songs, sel.active)
                    LazyColumn(state = UiState.songs, modifier = Modifier.fillMaxSize().then(kept.modifier),
                        contentPadding = PaddingValues(top = kept.top, end = if (azOn) azEndPadding() else 0.dp)) {
                        itemsIndexed(list, key = { _, x -> x.videoId }) { i, song ->
                            SongRow(song, onClick = { playList(list, i) }, sel = sel)
                        }
                    }
                    if (azOn) AzIndex(azTexts, remember { azScroller(UiState.songs) }) else FastScrollBar(list.size, remember { fastScroller(UiState.songs) })
                }
            }
        }
    }
    if (sortDlg) SortDialog({ sortDlg = false }) { seed = System.nanoTime() }
    if (importing) ImportFolderFlow { importing = false }
}

// ---------------- Álbumes ----------------
private fun filterAlbums(all: List<Album>, q: String, sort: Int, manual: List<String>, symbols: String = App.settings.sortSymbols): List<Album> {
    val n = norm(q)
    val f = if (q.isBlank()) all else all.filter {
        norm(it.name).contains(n) || norm(it.artist).contains(n) || it.songs.any { t -> norm(t.title).contains(n) }
    }
    return when (sort) {
        0 -> f.sortedWith { a, b -> nameCompare(a.name, b.name, symbols) }
        1 -> f.sortedWith { a, b -> nameCompare(a.artist, b.artist, symbols).takeIf { it != 0 } ?: nameCompare(a.name, b.name, symbols) }
        3 -> applyManualOrder(f.sortedWith { a, b -> nameCompare(a.name, b.name, symbols) }, manual) { it.key }
        else -> f.sortedByDescending { it.newest }
    }
}

private data class AlbumEntry(val album: Album, val facts: AlbumFacts)

/**
 * Los álbumes que se muestran según el filtro de Ajustes. Además de los de tu biblioteca entran los álbumes favoritos que
 * todavía no bajaste y, en "escuchados", los álbumes de los que escuchaste aunque sea una canción (también sin tenerlos).
 * Los que no tienen canciones propias se abren completos desde YouTube Music.
 */
private fun buildAlbumEntries(lib: List<Album>, favs: List<FavAlbum>, played: Map<String, Played>, liked: Set<String>, mode: String, links: Map<String, String>, saved: Map<String, SavedAlbum> = emptyMap()): List<AlbumEntry> {
    val favKeys = favs.map { it.ref }.toSet()
    val have = HashSet<String>()
    val out = ArrayList<AlbumEntry>()
    for (a in lib) {
        have.add(a.key)
        out.add(AlbumEntry(a, AlbumFacts(true, albumFavState(favKeys, null, setOf(a.key), links), a.songs.count { it.videoId in liked }, a.songs.count { played.containsKey(it.videoId) }, a.key in saved)))
    }
    val showOnly = favOnlyRefs(favs.map { it.ref }, lib.map { it.key }.toSet(), links).toSet()
    for (f in favs) if (f.ref in showOnly && have.add(f.ref)) {
        have.add(albumKeyOf(f.artist, f.name))
        out.add(AlbumEntry(Album(f.ref, f.name, f.artist, f.name, emptyList(), f.thumb, true), AlbumFacts(false, true, 0, 0)))
    }
    for (sv in saved.values) if (have.add(sv.key)) {          // guardados que no son de la biblioteca ni favoritos
        out.add(AlbumEntry(Album(sv.key, sv.name, sv.artist, sv.name, emptyList(), sv.thumb, true), AlbumFacts(false, false, 0, 0, true)))
    }
    if (mode == AlbumFilter.HEARD) {
        val groups = played.values.filter { !it.album.isNullOrBlank() && it.artist.isNotBlank() }.groupBy { albumKeyOf(it.artist, it.album ?: "") }
        for ((k, ps) in groups) if (have.add(k)) {
            val f = ps.first()
            out.add(AlbumEntry(Album(k, f.album ?: "", f.artist, f.album ?: "", emptyList(), ps.firstNotNullOfOrNull { it.thumb }, false), AlbumFacts(false, false, 0, ps.size)))
        }
    }
    return out.filter { albumVisible(mode, it.facts) }
}

@Composable
fun AlbumsTab() {
    val ak = UiState.albumKey
    BackHandler(ak != null && !PlayerUi.open) { Nav.backFromAlbum() }
    if (ak != null) AlbumScreen(ak) { Nav.backFromAlbum() } else AlbumsGrid()
}

@Composable
private fun AlbumsGrid() {
    val s = App.settings
    val all by Store.albums.collectAsState()
    val favs by Catalog.favAlbums.collectAsState()
    val links by Catalog.albumLinks.collectAsState()
    val savedAlbums by SavedAlbums.all.collectAsState()
    val played by Store.played.collectAsState()
    val liked by Store.likedIds.collectAsState()
    var q by rememberSaveable { mutableStateOf("") }
    var menu by remember { mutableStateOf(false) }
    var ordering by remember { mutableStateOf(false) }
    val sort = s.albumSort
    val filter = s.albumListFilter
    val manualSaved = s.albumManualOrder
    val list by produceState(emptyList<Album>(), all, favs, links, savedAlbums, played, liked, q, sort, filter, manualSaved, s.sortSymbols) {
        if (q.isNotEmpty()) delay(150)
        value = withContext(Dispatchers.Default) {
            val entries = buildAlbumEntries(all ?: emptyList(), favs, played, liked, filter, links, savedAlbums)
            val sorted = filterAlbums(entries.map { it.album }, q, sort, decodeOrder(manualSaved))
            if (filter == AlbumFilter.FAV_FIRST) {
                val pinned = entries.filter { albumPinned(filter, it.facts) }.map { it.album.key }.toSet()
                sorted.filter { it.key in pinned } + sorted.filter { it.key !in pinned }
            } else sorted
        }
    }
    if (ordering) { AlbumOrderScreen(list) { ordering = false }; return }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { SearchField(q, { q = it }, "Buscar álbum, artista o canción") }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Default.SwapVert, "Ordenar") }
                DropdownMenu(menu, { menu = false }) {
                    listOf("Por nombre", "Por artista", "Recientes", "Orden manual").forEachIndexed { i, label ->
                        DropdownMenuItem(text = { Text(label) }, onClick = { s.albumSort = i; menu = false },
                            leadingIcon = { if (sort == i) Icon(Icons.Default.Check, null) })
                    }
                    HorizontalDivider()
                    DropdownMenuItem(text = { Text("Ordenar a mano…") }, leadingIcon = { Icon(Icons.Default.DragHandle, null) },
                        onClick = { menu = false; ordering = true })
                    listOf("library" to "Mis álbumes", "favFirst" to "Favoritos primero", "hearted" to "Solo con ♥", "heard" to "Los que escuché").forEach { (id, label) ->
                        DropdownMenuItem(text = { Text(label) }, onClick = { s.albumListFilter = id; menu = false },
                            leadingIcon = { if (filter == id) Icon(Icons.Default.Check, null) })
                    }
                }
            }
        }
        when {
            all == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            list.isEmpty() -> EmptyHint(when {
                q.isNotBlank() -> "Sin resultados"
                filter == AlbumFilter.HEARTED -> "Todavía no marcaste ningún álbum ni canción de álbum con ♥."
                filter == AlbumFilter.HEARD -> "Acá van a aparecer los álbumes de los que escuches aunque sea una canción."
                all.orEmpty().isEmpty() -> "Acá aparecen tus álbumes: los descargados y los de canciones que guardaste en tus listas."
                else -> "Sin resultados"
            })
            else -> {
                val azOn = azEnabled(sort == 0 || sort == 1)
                val azTexts = if (!azOn) emptyList() else remember(list, sort) { list.map { if (sort == 1) it.artist else it.name } }
                Box(Modifier.fillMaxSize()) {
                    LazyVerticalGrid(
                        state = UiState.albums, columns = GridCells.Fixed(s.albumColumns.coerceIn(1, 5)),
                        contentPadding = PaddingValues(start = 10.dp, top = 10.dp, bottom = 10.dp, end = 10.dp + if (azOn) azEndPadding() else 0.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) { gridItems(list, key = { it.key }) { a -> AlbumCard(a) } }
                    if (azOn) AzIndex(azTexts, remember { azScroller(UiState.albums) }) else FastScrollBar(list.size, remember { fastScroller(UiState.albums) })
                }
            }
        }
    }
}

/** Ordenar los álbumes arrastrando. Se guarda en el momento y queda como "Orden manual". Lo nuevo se agrega al final. */
@Composable
private fun AlbumOrderScreen(current: List<Album>, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val s = App.settings
    val local = remember { mutableStateListOf<Album>().apply { addAll(applyManualOrder(current, decodeOrder(s.albumManualOrder)) { it.key }) } }
    val ls = rememberLazyListState()
    val reorder = rememberReorder(ls, 0,
        onMove = { a, b -> local.add(b, local.removeAt(a)) },
        onDrop = { _, _ ->
            // lo que no se ve ahora (por un filtro) conserva su lugar guardado, al final
            val shown = local.map { it.key }
            s.albumManualOrder = encodeOrder(shown + decodeOrder(s.albumManualOrder).filter { it !in shown })
            s.albumSort = 3
        })
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver") }
            Text("Ordenar álbumes", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            TextButton(onClick = {
                s.albumManualOrder = ""
                local.sortWith { x, y -> nameCompare(x.name, y.name, s.sortSymbols) }
            }) { Text("Restablecer") }
        }
        Text("Arrastrá ≡ para acomodarlos como quieras. El orden se guarda solo.", Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        LazyColumn(state = ls, modifier = Modifier.fillMaxSize()) {
            itemsIndexed(local, key = { _, a -> a.key }) { i, a ->
                val rowMod = if (reorder.key == a.key) Modifier.draggedLayer(reorder, a.key) else Modifier.animateItem()
                Row(rowMod.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(start = 4.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(44.dp).dragHandle(reorder, i, a.key), contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.DragHandle, "Mover", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Cover(a.cover, Modifier.size(48.dp), 6.dp)
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(a.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(a.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
fun AlbumCard(a: Album, modifier: Modifier = Modifier) {
    val s = App.settings
    var dlg by remember { mutableIntStateOf(0) }
    Box(modifier.clip(RoundedCornerShape(10.dp)).tap({
        if (a.songs.isEmpty()) {
            val b = browseIdOfRef(a.key)           // favorito de una edición concreta: se abre esa edición, no "la que se llame igual"
            if (b != null) Nav.openRemoteAlbum(b) else openAlbumByName(a.name, a.artist)
        } else Nav.openAlbum(a.key)
    }, { if (a.songs.isNotEmpty()) dlg = 1 })) {
        Column(Modifier.padding(4.dp)) {
            Box {
                Cover(a.cover, Modifier.fillMaxWidth().aspectRatio(if (s.coverRatio == "r43") 4f / 3f else 1f))
                if (a.allDownloaded && s.showDownloadBadge) Icon(
                    Icons.Default.CheckCircle, "Descargado",
                    Modifier.align(Alignment.BottomEnd).padding(6.dp).size(22.dp).background(MaterialTheme.colorScheme.surface, CircleShape),
                    tint = DownloadBlue
                )
            }
            if (s.showCoverTitle) Text(a.name, Modifier.padding(top = 6.dp, start = 2.dp, end = 2.dp), maxLines = 1,
                overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
            if (s.showCoverArtist) Text(a.artist + if (s.showAlbumCount && a.songs.isNotEmpty()) " · ${a.songs.size}" else "", Modifier.padding(horizontal = 2.dp), maxLines = 1,
                overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    AlbumDialogs(dlg, { dlg = it }, a)
}

@Composable
fun AlbumDialogs(dlg: Int, set: (Int) -> Unit, a: Album, onRemoved: () -> Unit = {}) {
    when (dlg) {
        1 -> ActionSheet(a.name, a.artist, a.cover, buildList {
            add(Act("Reproducir", Icons.Default.PlayArrow) { playList(a.songs, 0) })
            add(Act("Aleatorio", Icons.Default.Shuffle) { playList(a.songs, 0, true) })
            add(Act("Reproducir a continuación", Icons.Default.SkipNext) { playNextAll(a.songs) })
            add(Act("Agregar a la cola", Icons.Default.QueueMusic) { enqueueAll(a.songs) })
            add(Act("Agregar a una lista de reproducción…", Icons.Default.PlaylistAdd) { set(2) })
            if (!a.allDownloaded) add(Act("Descargar las que faltan", Icons.Default.Download) { Playlists.downloadMissingSongs(a.songs) })
            if (a.artist.isNotBlank()) add(Act("Ir al artista", Icons.Default.Person) { Nav.openArtist(norm(a.artist)) })
            add(Act("Editar álbum", Icons.Default.Edit) { set(3) })
            add(Act("Quitar de la biblioteca", Icons.Default.Delete, true) { set(4) })
        }) { set(0) }
        2 -> AddToPlaylistDialog(a.songs.map { it.toPlaylistSong() }) { set(0) }
        3 -> EditAlbumDialog(a) { set(0) }
        4 -> ConfirmDialog("¿Quitar \"${a.name}\" de la biblioteca?", "Se quitan las ${a.songs.size} canciones (se borran los archivos descargados por la app y se sacan de las listas).",
            "Quitar", { set(0) }) {
            App.scope.launch { Library.removeEverywhere(a.songs) }
            onRemoved()
        }
    }
}

@Composable
private fun EditAlbumDialog(a: Album, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(a.raw) }
    var artist by remember { mutableStateOf(a.artist) }
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text("Editar álbum") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("Álbum") })
                OutlinedTextField(artist, { artist = it }, singleLine = true, label = { Text("Artista") })
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val ar = artist.trim().ifBlank { a.artist }
                val al = name.trim().ifBlank { null }
                App.scope.launch {
                    val d = App.db.dao()
                    d.renameAlbum(a.artist, a.raw, ar, al)
                    a.songs.forEach { if (it.videoId.isNotBlank()) d.mirrorSongMeta(it.videoId, it.title, ar, al) }
                }
                UiState.albumKey = null
                onDismiss()
            }) { Text("Guardar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

// ---------------- Artistas ----------------
@Composable
fun ArtistsTab() {
    val ak = UiState.artistKey
    BackHandler(ak != null && !PlayerUi.open) { Nav.backFromArtist() }
    when {
        ak == null -> ArtistsList()
        // perfil completo (foto, biografía, discografía) si está activado; los artistas de la nube siempre usan el perfil
        App.settings.artistProfiles || ak.startsWith("ya:") -> ArtistScreen(ak) { Nav.backFromArtist() }
        else -> ArtistDetail(ak) { Nav.backFromArtist() }
    }
}

/** Una fila de la lista de artistas: de tu biblioteca, seguido, o las dos cosas. */
private data class ArtistEntry(
    val key: String, val name: String, val cover: Any?, val songs: Int, val albums: Int,
    val local: ArtistItem?, val browseId: String?, val followed: Boolean
)

private data class ArtistView(val followed: List<ArtistEntry>, val others: List<ArtistEntry>)

@Composable
private fun ArtistsList() {
    val s = App.settings
    val all by Store.artists.collectAsState()
    val followed by Catalog.followed.collectAsState()
    val favs by FavArtists.all.collectAsState()
    val photos by ArtistPhotos.all.collectAsState()
    LaunchedEffect(Unit) { ArtistPhotos.seed() }
    var q by rememberSaveable { mutableStateOf("") }
    var menu by remember { mutableStateOf(false) }
    val sort = s.artistSort
    // los modos (solo seguidos / todos / ambos separados) dependen de los perfiles de artista
    val mode = if (s.artistProfiles) s.artistMode else "all"
    val view by produceState(ArtistView(emptyList(), emptyList()), all, followed, favs, photos, q, sort, mode, App.settings.sortSymbols) {
        if (q.isNotEmpty()) delay(150)
        value = withContext(Dispatchers.Default) {
            val n = norm(q)
            val lib = all ?: emptyList()
            val byKey = lib.associateBy { it.key }
            val fol = followed.associateBy { it.ref }
            val sec = artistSections(mode, lib.map { it.key }, libraryArtistRefs(emptyList(), followed.map { it.ref }, favs.keys).toList())
            fun entry(k: String): ArtistEntry? {
                val l = byKey[k]; val f = fol[k]; val fv = favs[k]
                val name = l?.name ?: f?.name ?: fv?.name ?: return null
                return ArtistEntry(k, name, realArtistPhoto(fv?.thumb, f?.thumb, photos[k]), l?.songs?.size ?: 0, l?.albumCount ?: 0, l, f?.browseId ?: fv?.browseId, f != null)
            }
            fun build(keys: List<String>): List<ArtistEntry> {
                val es = keys.mapNotNull { entry(it) }.filter { q.isBlank() || norm(it.name).contains(n) }
                return if (sort == 1) es.sortedWith(compareByDescending<ArtistEntry> { it.songs }.thenBy { it.key })
                else es.sortedWith { a, b -> nameCompare(a.name, b.name, App.settings.sortSymbols) }
            }
            ArtistView(build(sec.followed), build(sec.others))
        }
    }
    val empty = view.followed.isEmpty() && view.others.isEmpty()
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { SearchField(q, { q = it }, "Buscar artista") }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Default.SwapVert, "Ordenar") }
                DropdownMenu(menu, { menu = false }) {
                    listOf("Por nombre", "Por cantidad de canciones").forEachIndexed { i, label ->
                        DropdownMenuItem(text = { Text(label) }, onClick = { s.artistSort = i; menu = false },
                            leadingIcon = { if (sort == i) Icon(Icons.Default.Check, null) })
                    }
                }
            }
        }
        when {
            all == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            empty -> EmptyHint(when {
                q.isNotBlank() -> "Sin resultados"
                mode == "followed" -> "Todavía no seguís a ningún artista. Abrí uno y tocá Seguir."
                else -> "Acá aparecen los artistas de tu biblioteca."
            })
            else -> {
                val azOn = azEnabled(sort == 0 && mode != "both")
                val flat = if (mode == "followed") view.followed else view.others
                val azTexts = if (!azOn) emptyList() else remember(flat) { flat.map { it.name } }
                Box(Modifier.fillMaxSize()) {
                    LazyColumn(state = UiState.artists, modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(end = if (azOn) azEndPadding() else 0.dp)) {
                        if (mode == "both" && view.followed.isNotEmpty()) item(key = "h_followed") { SectionTitle("Seguidos") }
                        items(view.followed, key = { "f_" + it.key }) { e -> ArtistRow(e) }
                        if (mode == "both" && view.others.isNotEmpty()) item(key = "h_others") { SectionTitle("En tu biblioteca") }
                        items(view.others, key = { "o_" + it.key }) { e -> ArtistRow(e) }
                    }
                    if (azOn) AzIndex(azTexts, remember { azScroller(UiState.artists) }) else FastScrollBar(view.followed.size + view.others.size, remember { fastScroller(UiState.artists) })
                }
            }
        }
    }
}

@Composable
private fun ArtistRow(e: ArtistEntry) {
    var dlg by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val open = { UiState.artistKey = if (e.local == null && e.browseId != null) remoteArtistKey(e.name, e.browseId) else e.key }
    Row(Modifier.fillMaxWidth().tap(open, { dlg = 1 }).padding(horizontal = 16.dp, vertical = rowVPad() + 2.dp),
        verticalAlignment = Alignment.CenterVertically) {
        ArtistAvatar(e.cover as? String, e.name, Modifier.size(rowThumb() + 8.dp))
        LaunchedEffect(e.name, e.cover) { if (e.cover == null) ArtistPhotos.request(e.name) }
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text(e.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
            val sub = buildList {
                if (e.songs > 0) add("${e.songs} canciones")
                if (e.albums > 0) add("${e.albums} álbumes")
                if (e.followed) add("Seguido")
            }.joinToString(" · ")
            if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        IconButton(onClick = { dlg = 1 }) { Icon(Icons.Default.MoreVert, "Opciones") }
    }
    if (e.local != null) ArtistDialogs(dlg, { dlg = it }, e.local)
    else if (dlg == 1) ActionSheet(e.name, "Artista que seguís", e.cover, buildList {
        if (Radios.enabled) add(Act("Iniciar radio del artista", Icons.Default.Radio) { Radios.startArtist(e.name, e.browseId) })
        add(Act("Dejar de seguir", Icons.Default.RemoveCircleOutline) { scope.launch { Catalog.toggleFollow(e.name, e.browseId, null) } })
    }) { dlg = 0 }
}

@Composable
private fun ArtistDialogs(dlg: Int, set: (Int) -> Unit, a: ArtistItem) {
    when (dlg) {
        1 -> ActionSheet(a.name, "${a.songs.size} canciones", a.cover, listOf(
            Act("Reproducir", Icons.Default.PlayArrow) { playList(a.songs, 0) },
            Act("Aleatorio", Icons.Default.Shuffle) { playList(a.songs, 0, true) },
            Act("Reproducir a continuación", Icons.Default.SkipNext) { playNextAll(a.songs) },
            Act("Agregar a la cola", Icons.Default.QueueMusic) { enqueueAll(a.songs) },
            Act("Agregar a una lista de reproducción…", Icons.Default.PlaylistAdd) { set(2) },
            Act("No recomendar a este artista", Icons.Default.Block) { dislikeArtist(a.name) }
        ).let { base ->
            if (Radios.enabled) base.toMutableList().also { it.add(4, Act("Iniciar radio del artista", Icons.Default.Radio) { Radios.startArtist(a.name) }) } else base
        }) { set(0) }
        2 -> AddToPlaylistDialog(a.songs.map { it.toPlaylistSong() }) { set(0) }
    }
}

@Composable
fun ArtistDetail(key: String, onBack: () -> Unit) {
    val artists by Store.artists.collectAsState()
    val albums by Store.albums.collectAsState()
    val list = artists ?: return
    val a = list.firstOrNull { it.key == key }
    if (a == null) { LaunchedEffect(Unit) { onBack() }; return }
    val mine = remember(albums, key) { (albums ?: emptyList()).filter { it.key.startsWith(key + "\u0001") && it.raw.isNotBlank() } }
    var dlg by remember { mutableIntStateOf(0) }
    val sel = remember { Selection() }
    BackHandler(sel.active && !PlayerUi.open) { sel.clear() }
    val photos by ArtistPhotos.all.collectAsState()
    val photo = realArtistPhoto(photos[key], photos[norm(a.name)])
    LaunchedEffect(a.name) { ArtistPhotos.seed(); if (photo == null) ArtistPhotos.request(a.name) }
    Column(Modifier.fillMaxSize()) {
        if (sel.active) SelectionBar(sel, a.songs)
        val keptState = androidx.compose.foundation.lazy.rememberLazyListState()
        val kept = keepInPlace(keptState, sel.active)
        LazyColumn(state = keptState, modifier = Modifier.fillMaxSize().then(kept.modifier), contentPadding = PaddingValues(top = kept.top, bottom = 16.dp)) {
            item(key = "header") {
                DetailHeader(photo, a.name, "${a.songs.size} canciones · ${fmtLong(a.seconds)}", onBack, { dlg = 1 },
                    onPlay = { playList(a.songs, 0) }, onShuffle = { playList(a.songs, 0, true) }, round = true) { DownloadStatus(a.songs) }
            }
            if (mine.isNotEmpty()) {
                item(key = "albums") {
                    Column {
                        SectionTitle("Álbumes")
                        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(mine, key = { it.key }) { al -> AlbumCard(al, Modifier.width(140.dp)) }
                        }
                        SectionTitle("Canciones")
                    }
                }
            }
            itemsIndexed(a.songs, key = { _, t -> t.videoId }) { i, t ->
                SongRow(t, onClick = { playList(a.songs, i) }, sel = sel)
            }
        }
    }
    ArtistDialogs(dlg, { dlg = it }, a)
}

// ---------------- Listas de reproducción ----------------
private fun libOf(s: PlaylistSong, byVid: Map<String, LibSong>): LibSong =
    byVid[s.videoId] ?: LibSong(s.videoId, s.title, s.artist, s.album, s.thumb?.takeIf { it.isNotBlank() }, s.durationSec, null, s.addedAt)

private fun sysIcon(id: Long) = when (id) {
    SYS_ALL -> Icons.Default.LibraryMusic
    SYS_DOWNLOADED -> Icons.Default.DownloadDone
    FAV_ID -> Icons.Default.Favorite
    SYS_RECENT_ADDED -> Icons.Default.NewReleases
    SYS_RECENT_PLAYED -> Icons.Default.History
    SYS_MOST_PLAYED -> Icons.Default.TrendingUp
    else -> Icons.Default.MusicOff
}

/** Canciones de una lista que se calcula sola + cantidad de reproducciones (solo en "Más reproducidas"). */
private fun virtualSongs(id: Long, lib: List<LibSong>, played: Map<String, Played>, log: List<PlayLog>, period: Period): Pair<List<LibSong>, Map<String, Int>> {
    val st = App.settings
    return when (id) {
        SYS_ALL -> sortSongs(lib, SortSpec(SortKey.of(st.sortKey), st.sortAsc, st.sortSymbols), played) to emptyMap()
        SYS_DOWNLOADED -> sortSongs(downloadedOnly(lib), SortSpec(SortKey.of(st.sortKey), st.sortAsc, st.sortSymbols), played) to emptyMap()
        SYS_RECENT_ADDED -> recentlyAdded(lib, if (st.recentLimit > 0) st.recentLimit else Int.MAX_VALUE) to emptyMap()
        SYS_RECENT_PLAYED -> recentlyPlayed(lib, played.values) to emptyMap()
        SYS_MOST_PLAYED -> {
            val r = mostPlayed(period, lib, played.values, log, System.currentTimeMillis())
            r.map { it.song } to r.associate { it.song.videoId to it.plays }
        }
        else -> unplayed(lib, played) to emptyMap()
    }
}

@Composable
fun ListsTab() {
    val pid = UiState.playlistId
    BackHandler(pid != null && !PlayerUi.open) { Nav.backFromList() }
    if (pid != null) ListDetail(pid) { UiState.playlistId = null } else ListsHome()
}

@Composable
private fun SysRow(id: Long, name: String, count: Int, seconds: Long, cover: Any?) {
    Row(
        Modifier.fillMaxWidth().clickable { UiState.playlistId = id }.padding(start = 16.dp, end = 12.dp, top = rowVPad() + 2.dp, bottom = rowVPad() + 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(rowThumb() + 8.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
            if (cover != null) Cover(cover, Modifier.matchParentSize(), 10.dp)
            Icon(sysIcon(id), null, tint = if (cover != null) Color.White else MaterialTheme.colorScheme.primary)
        }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("$count canciones" + if (seconds > 0) " · ${fmtLong(seconds)}" else "", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.Default.Lock, "Lista del sistema", Modifier.size(14.dp), tint = MaterialTheme.colorScheme.outline)
    }
}

/** Cuántas listas se ven al principio en cada grupo; el resto con «Ver más». */
private const val LIST_PREVIEW = 5

@Composable
private fun ListsHome() {
    val s = App.settings
    val lists by Store.playlists.collectAsState()
    val songsOf by Store.playlistSongs.collectAsState()
    val lib by Store.library.collectAsState()
    val played by Store.played.collectAsState()
    val saved by Saved.ids.collectAsState()
    var creating by remember { mutableStateOf(false) }
    var importSpotify by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val l = lists
    val others = remember(l) { l?.filter { it.id != FAV_ID } ?: emptyList() }
    val order = remember { mutableStateListOf<Playlist>() }
    val hidden = s.hiddenSysLists.split(",").filter { it.isNotBlank() }.mapNotNull { it.toLongOrNull() }.toSet()
    var showAllUser by rememberSaveable { mutableStateOf(false) }
    var showAllSys by rememberSaveable { mutableStateOf(false) }
    val header = 2      // título + subtítulo «Tus listas»: las propias van primero y las del sistema después
    val reorder = rememberReorder(UiState.playlists, header,
        onMove = { a, b -> order.add(b, order.removeAt(a)) },
        onDrop = { _, _ -> scope.launch { Playlists.reorderPlaylists(order.map { it.id }) } })
    LaunchedEffect(others) { if (reorder.key == null) { order.clear(); order.addAll(others) } }

    // cantidad y duración de las listas del sistema (se calcula afuera del hilo principal)
    val stats by produceState(emptyMap<Long, Pair<Int, Long>>(), lib, played, songsOf) {
        val lb = lib ?: return@produceState
        value = withContext(Dispatchers.Default) {
            SYS_LISTS.filter { isVirtualList(it.id) }.associate { sl ->
                val songs = virtualSongs(sl.id, lb, played, emptyList(), Period.ALL).first
                sl.id to (songs.size to songs.sumOf { it.durationSec })
            } + (FAV_ID to ((songsOf[FAV_ID] ?: emptyList()).let { f -> f.size to f.sumOf { it.durationSec } }))
        }
    }

    Column(Modifier.fillMaxSize()) {
        if (l != null) LazyColumn(state = UiState.playlists, contentPadding = PaddingValues(bottom = 8.dp)) {
            item(key = "t1") {
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Listas de reproducción", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    IconButton(onClick = { importSpotify = true }) { Icon(Icons.Default.Download, "Importar desde Spotify") }
                    FilledTonalButton(onClick = { creating = true }) { Icon(Icons.Default.Add, null); Spacer(Modifier.width(6.dp)); Text("Nueva") }
                }
            }
            item(key = "t2") {
                Text(v("Tus listas"), Modifier.padding(start = 16.dp, top = 6.dp, bottom = 2.dp), style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary)
            }
            val userShown = if (showAllUser || reorder.key != null) order.size else minOf(order.size, LIST_PREVIEW)
            itemsIndexed(order.take(userShown), key = { _, p -> p.id }) { i, pl ->
                val dragging = reorder.key == pl.id
                UserListRow(pl, songsOf[pl.id] ?: emptyList(), saved, Modifier.dragHandle(reorder, i, pl.id),
                    if (dragging) Modifier.draggedLayer(reorder, pl.id) else Modifier.animateItem())
            }
            if (order.size > LIST_PREVIEW) item(key = "moreUser") {
                TextButton(onClick = { showAllUser = !showAllUser }, Modifier.padding(start = 8.dp)) {
                    Text(if (showAllUser) "Ver menos" else "Ver más (${order.size - LIST_PREVIEW})")
                }
            }
            if (order.isEmpty()) item(key = "hint") {
                Text("Creá listas con canciones de la nube o de tu biblioteca. Mantené apretada una lista para ver más opciones y arrastrá ≡ para ordenarlas.",
                    Modifier.padding(24.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            item(key = "t3") {
                Text(v("Listas del sistema"), Modifier.padding(start = 16.dp, top = 14.dp, bottom = 2.dp), style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary)
            }
            val sysAll = SYS_LISTS.filter { it.id !in hidden }
            sysAll.take(if (showAllSys) sysAll.size else LIST_PREVIEW).forEach { sl ->
                item(key = "sys${sl.id}") {
                    val st = stats[sl.id] ?: (0 to 0L)
                    SysRow(sl.id, v(sl.name), st.first, st.second, null)
                }
            }
            if (sysAll.size > LIST_PREVIEW) item(key = "moreSys") {
                TextButton(onClick = { showAllSys = !showAllSys }, Modifier.padding(start = 8.dp)) {
                    Text(if (showAllSys) "Ver menos" else "Ver más (${sysAll.size - LIST_PREVIEW})")
                }
            }
        }
    }
    if (importSpotify) SpotifyImportScreen { importSpotify = false }
    if (creating) TextInputDialog(v("Nueva lista de reproducción"), "", "Crear", { creating = false }) { name ->
        scope.launch { Playlists.create(name) }
        creating = false
    }
}

@Composable
fun PlaylistDialogs(dlg: Int, set: (Int) -> Unit, pl: Playlist, songs: List<LibSong>, onDeleted: () -> Unit = {}) {
    val dao = App.db.dao()
    when (dlg) {
        1 -> {
            val acts = buildList {
                add(Act("Reproducir", Icons.Default.PlayArrow) { playList(songs, 0) })
                add(Act("Aleatorio", Icons.Default.Shuffle) { playList(songs, 0, true) })
                add(Act("Reproducir a continuación", Icons.Default.SkipNext) { playNextAll(songs) })
                add(Act("Agregar a la cola", Icons.Default.QueueMusic) { enqueueAll(songs) })
                add(Act("Descargar las que faltan", Icons.Default.Download) { Playlists.downloadMissingSongs(songs) })
                if (pl.id != FAV_ID) add(Act("Renombrar", Icons.Default.Edit) { set(2) })
                add(Act("Duplicar", Icons.Default.ContentCopy) {
                    App.scope.launch { Playlists.duplicate(pl, songs.map { it.toPlaylistSong() }) }; toast("Lista duplicada")
                })
                if (pl.id != FAV_ID) add(Act("Eliminar lista", Icons.Default.Delete, true) { set(3) })
            }
            ActionSheet(pl.name, "${songs.size} canciones", songs.firstOrNull()?.thumb, acts) { set(0) }
        }
        2 -> TextInputDialog("Renombrar lista", pl.name, "Guardar", { set(0) }) { n ->
            App.scope.launch { dao.renamePlaylist(pl.id, n) }; set(0)
        }
        3 -> ConfirmDialog("¿Eliminar \"${pl.name}\"?", "Las canciones descargadas siguen en tu biblioteca.", "Eliminar", { set(0) }) {
            App.scope.launch { Playlists.delete(pl.id) }
            onDeleted()
        }
    }
}

@Composable
private fun UserListRow(pl: Playlist, songs: List<PlaylistSong>, saved: Set<String>, handle: Modifier, modifier: Modifier) {
    val s = App.settings
    var dlg by remember { mutableIntStateOf(0) }
    val lib by Store.library.collectAsState()
    val total = songs.size
    val dl = songs.count { it.videoId in saved }
    val all = total > 0 && dl == total
    Row(
        modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).tap({ UiState.playlistId = pl.id }, { dlg = 1 })
            .padding(start = 4.dp, end = 4.dp, top = rowVPad() + 2.dp, bottom = rowVPad() + 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(40.dp).then(handle), contentAlignment = Alignment.Center) {
            Icon(Icons.Default.DragHandle, "Mover", tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Box {
            Cover(songs.firstOrNull()?.let { thumbFor(it.videoId, it.thumb) }, Modifier.size(rowThumb() + 8.dp), 10.dp)
            if (all && s.showDownloadBadge) Icon(Icons.Default.CheckCircle, "Descargada", Modifier.align(Alignment.BottomEnd).size(18.dp)
                .background(MaterialTheme.colorScheme.surface, CircleShape), tint = DownloadBlue)
        }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(pl.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("$total canciones" + (if (songs.isNotEmpty()) " · " + fmtLong(songs.sumOf { it.durationSec }) else "") +
                if (all) " · Descargada" else if (dl > 0) " · $dl descargadas" else "",
                style = MaterialTheme.typography.bodySmall, color = if (all) DownloadBlue else MaterialTheme.colorScheme.onSurfaceVariant)
        }
        IconButton(onClick = { dlg = 1 }) { Icon(Icons.Default.MoreVert, "Opciones") }
    }
    if (dlg != 0) {
        val byVid = remember(lib) { (lib ?: emptyList()).associateBy { it.videoId } }
        PlaylistDialogs(dlg, { dlg = it }, pl, songs.map { libOf(it, byVid) })
    }
}

@Composable
fun ListDetail(id: Long, onBack: () -> Unit) {
    if (isVirtualList(id)) VirtualListDetail(id, onBack) else UserListDetail(id, onBack)
}

/** Lista propia o Favoritas: se puede reordenar con ≡ y quitar canciones (deslizando o desde el menú, siempre preguntando). */
@Composable
private fun UserListDetail(id: Long, onBack: () -> Unit) {
    val lists by Store.playlists.collectAsState()
    val songsOf by Store.playlistSongs.collectAsState()
    val lib by Store.library.collectAsState()
    val scope = rememberCoroutineScope()
    val l = lists ?: return
    val pl = l.firstOrNull { it.id == id } ?: (if (id == FAV_ID) Playlist(FAV_ID, "Favoritas", 0L, -1L) else null)
    if (pl == null) { LaunchedEffect(Unit) { onBack() }; return }
    val byVid = remember(lib) { (lib ?: emptyList()).associateBy { it.videoId } }
    val src = songsOf[id] ?: emptyList()
    val order = remember(id) { mutableStateListOf<PlaylistSong>().apply { addAll(src) } }
    var pending by remember { mutableStateOf<PlaylistSong?>(null) }
    val ls = rememberLazyListState()
    val reorder = rememberReorder(ls, 1,
        onMove = { a, b -> order.add(b, order.removeAt(a)) },
        onDrop = { _, _ -> scope.launch { Playlists.reorderSongs(id, order.map { it.videoId }) } },
        onRemove = { i -> order.getOrNull(i)?.let { pending = it } })
    LaunchedEffect(src) { if (reorder.key == null) { order.clear(); order.addAll(src) } }
    val songs = order.map { libOf(it, byVid) }
    var dlg by remember { mutableIntStateOf(0) }
    val sel = remember { Selection() }
    BackHandler(sel.active && !PlayerUi.open) { sel.clear() }

    Column(Modifier.fillMaxSize()) {
        if (sel.active) SelectionBar(sel, songs, inList = id)
        val kept = keepInPlace(ls, sel.active)
        LazyColumn(state = ls, modifier = Modifier.fillMaxSize().then(kept.modifier), contentPadding = PaddingValues(top = kept.top, bottom = 16.dp)) {
            item(key = "header") {
                DetailHeader(songs.firstOrNull()?.thumb, pl.name, "${songs.size} canciones · " + fmtLong(songs.sumOf { it.durationSec }),
                    onBack, { dlg = 1 }, onPlay = { playList(songs, 0) }, onShuffle = { playList(songs, 0, true) }) { DownloadStatus(songs) }
            }
            if (songs.isEmpty()) item(key = "empty") {
                Text(if (id == FAV_ID) "Tocá el ♥ en cualquier canción para guardarla acá." else "Lista vacía. Agregá canciones desde el menú ⋮ o con el ♥ (mantenelo apretado).",
                    Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            itemsIndexed(songs, key = { _, s -> s.videoId }) { i, s ->
                val dragging = reorder.key == s.videoId
                SongRow(
                    s, onClick = { playList(songs, i) }, sel = sel, inList = id,
                    handle = if (sel.active) null else Modifier.dragHandle(reorder, i, s.videoId),
                    modifier = if (dragging) Modifier.draggedLayer(reorder, s.videoId) else Modifier.animateItem(),
                    onRemoveFromList = { order.firstOrNull { it.videoId == s.videoId }?.let { pending = it } }
                )
            }
        }
    }
    PlaylistDialogs(dlg, { dlg = it }, pl, songs, onDeleted = onBack)
    pending?.let { p ->
        YesNoDialog("¿Eliminar de la lista?", "\"${p.title}\" se quita de \"${pl.name}\". No se borra de tu biblioteca.",
            onYes = { scope.launch { Playlists.removeFrom(id, listOf(p.videoId)) }; pending = null },
            onNo = { pending = null })
    }
}

/** Todas las canciones / Agregadas / Reproducidas recientemente / Más reproducidas / No reproducidas. */
@Composable
private fun VirtualListDetail(id: Long, onBack: () -> Unit) {
    val lib by Store.library.collectAsState()
    val played by Store.played.collectAsState()
    val s = App.settings
    val name = v(SYS_LISTS.firstOrNull { it.id == id }?.name ?: "Lista")
    val period = Period.of(s.mostPlayedPeriod)
    var wrapped by remember { mutableStateOf(false) }
    var dlg by remember { mutableIntStateOf(0) }
    val sel = remember { Selection() }
    BackHandler(sel.active && !PlayerUi.open) { sel.clear() }

    val log by produceState(emptyList<PlayLog>(), id, period, played) {
        value = if (id == SYS_MOST_PLAYED && period != Period.ALL)
            withContext(Dispatchers.IO) { App.db.dao().logSince(System.currentTimeMillis() - period.days * 24L * 3600_000L) } else emptyList()
    }
    val data by produceState<Pair<List<LibSong>, Map<String, Int>>?>(null, id, lib, played, log, period) {
        val lb = lib ?: return@produceState
        value = withContext(Dispatchers.Default) { virtualSongs(id, lb, played, log, period) }
    }
    val d = data
    val songs = d?.first ?: emptyList()
    val counts = d?.second ?: emptyMap()

    Column(Modifier.fillMaxSize()) {
        if (sel.active) SelectionBar(sel, songs)
        val keptState = androidx.compose.foundation.lazy.rememberLazyListState()
        val kept = keepInPlace(keptState, sel.active)
        LazyColumn(state = keptState, modifier = Modifier.fillMaxSize().then(kept.modifier), contentPadding = PaddingValues(top = kept.top, bottom = 16.dp)) {
            item(key = "header") {
                DetailHeader(songs.firstOrNull()?.thumb, name, "${songs.size} canciones · " + fmtLong(songs.sumOf { it.durationSec }),
                    onBack, { dlg = 1 }, onPlay = { playList(songs, 0) }, onShuffle = { playList(songs, 0, true) }) {
                    if (id == SYS_MOST_PLAYED) {
                        Row(Modifier.padding(top = 10.dp, start = 12.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Period.values().forEach { p ->
                                FilterChip(selected = p == period, onClick = { s.mostPlayedPeriod = p.id }, label = { Text(p.label) })
                            }
                            FilledIconButton(onClick = { wrapped = true }, colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color.White, contentColor = Color.Black)) {
                                Icon(Icons.Default.Share, "Compartir mi resumen")
                            }
                        }
                    }
                    if (id == SYS_ALL || id == SYS_UNPLAYED) DownloadStatus(songs)
                }
            }
            if (d == null) item(key = "load") { Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
            else if (songs.isEmpty()) item(key = "empty") {
                Text(when (id) {
                    SYS_MOST_PLAYED -> "Todavía no hay reproducciones en este período."
                    SYS_RECENT_PLAYED -> "Todavía no escuchaste nada con la app."
                    SYS_UNPLAYED -> "Escuchaste todo lo que descargaste."
                    SYS_DOWNLOADED -> "Todavía no descargaste canciones. Las que descargues aparecen acá y suenan sin conexión."
                    else -> "Esta lista está vacía."
                }, Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            itemsIndexed(songs, key = { _, x -> x.videoId }) { i, x ->
                SongRow(x, onClick = { playList(songs, i) }, sel = sel,
                    index = if (id == SYS_MOST_PLAYED) i + 1 else null,
                    rightLabel = counts[x.videoId]?.let { if (it == 1) "1 vez" else "$it veces" })
            }
        }
    }
    if (dlg == 1) ActionSheet(name, "${songs.size} canciones", songs.firstOrNull()?.thumb, buildList {
        add(Act("Reproducir", Icons.Default.PlayArrow) { playList(songs, 0) })
        add(Act("Aleatorio", Icons.Default.Shuffle) { playList(songs, 0, true) })
        add(Act("Reproducir a continuación", Icons.Default.SkipNext) { playNextAll(songs) })
        add(Act("Agregar a la cola", Icons.Default.QueueMusic) { enqueueAll(songs) })
        add(Act("Guardar como lista de reproducción", Icons.Default.PlaylistAdd) {
            App.scope.launch { val pid = Playlists.create(name); Playlists.addSongs(pid, songs.map { it.toPlaylistSong() }) }
            toast("Lista creada")
        })
        add(Act("Seleccionar varias", Icons.Default.Checklist) { sel.begin() })
        if (songs.any { !it.downloaded }) add(Act("Descargar las que faltan", Icons.Default.Download) { Playlists.downloadMissingSongs(songs) })
    }) { dlg = 0 }
    if (wrapped) WrappedDialog(period) { wrapped = false }
}

// ---------------- Videos ----------------
@Composable
fun VideosTab(onPlay: (Track) -> Unit) {
    val all by remember { App.db.dao().videos() }.collectAsState(initial = emptyList<Track>())
    var q by rememberSaveable { mutableStateOf("") }
    val list = remember(all, q) { all.filter { q.isBlank() || it.title.contains(q, true) || it.artist.contains(q, true) } }
    Column(Modifier.fillMaxSize()) {
        SearchField(q, { q = it }, "Buscar video o canal")
        if (list.isEmpty()) EmptyHint(if (all.isEmpty()) "Todavía no descargaste videos" else "Sin resultados")
        else LazyColumn(state = UiState.videos) { items(list, key = { it.id }) { t -> VideoRow(t) { onPlay(t) } } }
    }
}

@Composable
fun VideoRow(t: Track, onClick: () -> Unit) {
    var dlg by remember { mutableIntStateOf(0) }
    val ctx = LocalContext.current
    Row(Modifier.fillMaxWidth().tap(onClick, { dlg = 1 }).padding(start = 16.dp, top = rowVPad(), bottom = rowVPad()),
        verticalAlignment = Alignment.CenterVertically) {
        AsyncImage(
            model = t.thumbPath?.let { File(it) }, contentDescription = null, contentScale = ContentScale.Crop,
            modifier = Modifier.width(112.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant)
        )
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(t.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
            Text("${t.artist}\n${t.quality} · ${fmtSize(t.sizeBytes)} · ${fmtDuration(t.durationSec)}", maxLines = 2,
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        IconButton(onClick = { dlg = 1 }) { Icon(Icons.Default.MoreVert, "Opciones") }
    }
    when (dlg) {
        1 -> ActionSheet(t.title, t.artist, pathModel(t.thumbPath), listOf(
            Act("Reproducir", Icons.Default.PlayArrow) { onClick() },
            Act("Compartir enlace", Icons.Default.Share) { shareText(ctx, t.sourceUrl) },
            Act("Eliminar", Icons.Default.Delete, true) { dlg = 2 }
        )) { dlg = 0 }
        2 -> ConfirmDialog("¿Eliminar \"${t.title}\"?", "Se borra el archivo de tu celular.", "Eliminar", { dlg = 0 }) {
            App.scope.launch { Library.delete(t) }
        }
    }
}
