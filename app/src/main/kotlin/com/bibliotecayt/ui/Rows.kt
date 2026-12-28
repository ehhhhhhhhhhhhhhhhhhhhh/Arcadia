package com.bibliotecayt.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.ui.text.withLink
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bibliotecayt.App
import com.bibliotecayt.data.*
import com.bibliotecayt.download.DownloadManager
import com.bibliotecayt.player.PlayerController
import kotlinx.coroutines.launch

val DownloadBlue = Color(0xFF2196F3)

// ---------------- check azul / descargando ----------------
/** Check azul = descargada · rueda = descargando. */
@Composable
fun DownloadBadge(vid: String) {
    if (!App.settings.showDownloadBadge) return
    val saved by Saved.ids.collectAsState()
    val active by DownloadManager.activeIds.collectAsState()
    when {
        vid in saved -> TappableCheck(vid)
        vid in active -> CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
    }
}

/** El check azul: al tocarlo pregunta si querés eliminar el archivo descargado (la canción sigue en tu biblioteca). */
@Composable
private fun TappableCheck(vid: String) {
    val on = App.settings.tapCheckDeletes
    Box(
        Modifier.size(24.dp).let { if (on) it.clickable { DeleteFileUi.ask(vid) } else it },
        contentAlignment = Alignment.Center
    ) { Icon(Icons.Default.CheckCircle, if (on) "Descargada. Tocá para eliminar el archivo" else "Descargada", Modifier.size(16.dp), tint = DownloadBlue) }
}

/** Versión liviana para filas de listas largas: no observa nada, recibe los datos ya calculados. */
@Composable
private fun BadgeFor(s: LibSong, active: Set<String>) {
    if (!App.settings.showDownloadBadge) return
    when {
        s.downloaded -> TappableCheck(s.videoId)
        s.videoId in active -> CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
    }
}

private fun subOf(s: LibSong): String {
    val st = App.settings
    val parts = ArrayList<String>(4)
    parts.add(s.artist)
    if (st.rowAlbum && !s.album.isNullOrBlank()) parts.add(s.album)
    if (st.rowYear && s.year > 0) parts.add(s.year.toString())
    if (st.rowGenre && !s.genre.isNullOrBlank()) parts.add(s.genre)
    if (st.rowTrackNo) s.track?.trackNo?.takeIf { it > 0 }?.let { parts.add("Pista $it") }
    if (st.rowDuration && s.durationSec > 0) parts.add(fmtDuration(s.durationSec))
    if (st.rowQuality) s.track?.quality?.takeIf { it.isNotBlank() }?.let { parts.add(it) }
    return parts.joinToString(" · ")
}

/**
 * Igual que [subOf], pero con el artista y el álbum tocables (sin subrayado ni color: se nota solo al tocar).
 * Si el ajuste está apagado, o la fila no tiene artista conocido, es texto común.
 */
@Composable
private fun subAnnotated(s: LibSong): androidx.compose.ui.text.AnnotatedString {
    val st = App.settings
    val plain = subOf(s)
    if (!st.rowTapLinks || s.artist.isBlank() || !plain.startsWith(s.artist)) return androidx.compose.ui.text.AnnotatedString(plain)
    return androidx.compose.ui.text.buildAnnotatedString {
        withLink(androidx.compose.ui.text.LinkAnnotation.Clickable("artist") { Nav.openArtist(norm(s.artist)) }) { append(s.artist) }
        var rest = plain.removePrefix(s.artist)
        val alb = s.album
        if (st.rowAlbum && !alb.isNullOrBlank() && rest.startsWith(" · $alb")) {
            append(" · ")
            withLink(androidx.compose.ui.text.LinkAnnotation.Clickable("album") { Nav.openAlbum(norm(s.artist) + "\u0001" + norm(alb)) }) { append(alb) }
            rest = rest.removePrefix(" · $alb")
        }
        append(rest)
    }
}

// ---------------- canciones de la biblioteca (descargadas o de la nube) ----------------
/**
 * Fila de una canción. [index] muestra un número en vez de la miniatura (álbumes). [sel] activa la selección múltiple.
 * [inList] = lista de la que se puede quitar. [rightLabel] = texto extra a la derecha (por ejemplo "12 reproducciones").
 * [handle] = si no es null se muestra el ≡ para reordenar.
 */
@Composable
fun SongRow(
    s: LibSong, onClick: () -> Unit, modifier: Modifier = Modifier, index: Int? = null, sel: Selection? = null,
    inList: Long? = null, rightLabel: String? = null, handle: Modifier? = null, onRemoveFromList: (() -> Unit)? = null
) {
    val st = App.settings
    val active = LocalActiveIds.current
    var dlg by remember { mutableIntStateOf(0) }
    val playing = PlayerController.currentVideoId == s.videoId
    val fx = nowPlayingFx(s.videoId)
    val selecting = sel?.active == true
    val selected = sel != null && s.videoId in sel.ids
    val bg = when {
        selected -> MaterialTheme.colorScheme.primaryContainer
        fx != RowFx.NONE -> MaterialTheme.colorScheme.primary.copy(alpha = 0.08f).compositeOver(MaterialTheme.colorScheme.surface)
        else -> MaterialTheme.colorScheme.surface
    }

    fun longPress() {
        if (sel != null && st.longPress == "select") sel.start(s.videoId) else { Haptics.fire("menu", "click"); dlg = 1 }
    }

    // deslizar la fila (si está activado en Ajustes): no con ≡ de reordenar ni mientras se selecciona
    val remoteOf = remember(s) { s.toRemote() }
    val swipeTarget = SwipeTarget(
        remote = remoteOf, downloaded = s.downloaded, inList = inList != null,
        onRemoveFromList = { if (onRemoveFromList != null) onRemoveFromList() else if (inList != null) App.scope.launch { Playlists.removeFrom(inList, listOf(s.videoId)) } },
        onSelect = sel?.let { x -> { x.start(s.videoId) } },
        onAddToPlaylist = { dlg = 2 }
    )
    SwipeActionRow(swipeTarget, enabled = handle == null && !selecting) {
    Row(
        modifier.fillMaxWidth().background(bg)
            .tap({ if (selecting) sel?.toggle(s.videoId) else onClick() }, { longPress() })
            .padding(start = if (handle != null || selecting) 4.dp else 16.dp, end = 4.dp, top = rowVPad(), bottom = rowVPad()),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (selecting) {
            Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                Icon(if (selected) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked, null,
                    tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else if (handle != null) {
            Box(Modifier.size(40.dp).then(handle), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.DragHandle, "Mover", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (index != null) {
            if (fx != RowFx.NONE) {
                Box(Modifier.width(30.dp), contentAlignment = Alignment.CenterStart) { NowPlayingMark(fx, Modifier.size(24.dp)) }
            } else Text(index.toString(), Modifier.width(30.dp), style = MaterialTheme.typography.labelLarge,
                color = if (playing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
        } else if (st.rowThumbs) {
            Box(Modifier.size(rowThumb())) {
                Cover(s.thumb, Modifier.matchParentSize(), 8.dp)
                NowPlayingMark(fx, Modifier.matchParentSize())
            }
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(s.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge,
                color = if (playing) MaterialTheme.colorScheme.primary else Color.Unspecified)
            Row(verticalAlignment = Alignment.CenterVertically) {
                BadgeFor(s, active)
                if (st.importMarker && (s.videoId.startsWith("loc_") || s.videoId in LocalImported.current)) {
                    Icon(Icons.Default.MoveToInbox, "Importada de otro lado", Modifier.padding(start = if (st.showDownloadBadge && (s.downloaded || s.videoId in active)) 4.dp else 0.dp).size(13.dp),
                        tint = MaterialTheme.colorScheme.primary)
                }
                Text(subAnnotated(s), Modifier.padding(start = if ((st.showDownloadBadge && (s.downloaded || s.videoId in active)) || (st.importMarker && (s.videoId.startsWith("loc_") || s.videoId in LocalImported.current))) 4.dp else 0.dp),
                    maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (rightLabel != null) Text(rightLabel, Modifier.padding(horizontal = 6.dp), style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary)
        if (!selecting) IconButton(onClick = { dlg = 1 }) { Icon(Icons.Default.MoreVert, "Opciones") }
    }
    }
    if (dlg != 0) LibSongDialogs(s, dlg, { dlg = it }, sel, inList, onRemoveFromList)
}

/** Todos los menús y diálogos de una canción de la biblioteca. */
/** Todas las acciones del menú ⋮ de una canción, con su nombre, para elegir cuáles se ven y en qué orden (Ajustes > Menú de canciones). */
val SONG_MENU_ITEMS: List<Pair<String, String>> = listOf(
    "next" to "Reproducir a continuación", "queue" to "Agregar a la cola", "playlist" to "Agregar a una lista de reproducción",
    "like" to "Me gusta (Favoritas)", "download" to "Descargar", "downloadOpts" to "Descargar con opciones",
    "radio" to "Iniciar radio", "radioType" to "Elegir tipo de radio", "album" to "Ir al álbum", "artist" to "Ir al artista",
    "info" to "Información", "edit" to "Editar datos y portada", "select" to "Seleccionar varias", "share" to "Compartir enlace",
    "dislike" to "No me gusta (recomendar menos)", "dislikeArtist" to "No recomendar a este artista",
    "removeFromList" to "Quitar de esta lista", "deleteFile" to "Eliminar archivo descargado", "remove" to "Quitar de la biblioteca"
)

/** Aplica lo elegido en Ajustes (ocultas y orden). Las acciones propias de una pantalla ("extra…") quedan siempre al final. */
fun arrangedActs(items: List<Pair<String, Act>>): List<Act> {
    val st = App.settings
    val map = items.toMap()
    val ids = arrangeMenu(items.map { it.first }, st.menuHidden, st.menuOrder)
    val shown = ids.mapNotNull { map[it] }
    // nunca queda un menú vacío: si se ocultó todo, se muestra completo
    return if (shown.isEmpty()) items.map { it.second } else shown
}

@Composable
fun LibSongDialogs(s: LibSong, dlg: Int, set: (Int) -> Unit, sel: Selection?, inList: Long?, onRemoveFromList: (() -> Unit)? = null) {
    val ctx = LocalContext.current
    val liked by Store.likedIds.collectAsState()
    val isLiked = s.videoId in liked
    val remote = remember(s) { s.toRemote() }
    when (dlg) {
        1 -> {
            val acts = buildList<Pair<String, Act>> {
                add("next" to Act("Reproducir a continuación", Icons.Default.SkipNext) { PlayerController.playNextRemote(remote); toast("Se reproduce a continuación") })
                add("queue" to Act("Agregar a la cola", Icons.Default.QueueMusic) { PlayerController.enqueue(remote); toast("Agregada a la cola") })
                add("playlist" to Act("Agregar a una lista de reproducción…", Icons.Default.PlaylistAdd) { set(2) })
                add("like" to Act(if (isLiked) "Quitar de Favoritas" else "Me gusta (Favoritas)",
                    if (isLiked) Icons.Default.Favorite else Icons.Default.FavoriteBorder) { App.scope.launch { Playlists.toggleLike(remote) } })
                if (!s.downloaded && s.videoId.length == 11) {
                    add("download" to Act("Descargar", Icons.Default.Download) { Saver.save(remote) })
                    add("downloadOpts" to Act("Descargar con opciones…", Icons.Default.Download) { Saver.saveWithOptions(remote) })
                }
                if (s.videoId.length == 11 && Radios.enabled) {
                    add("radio" to Act("Iniciar radio", Icons.Default.Radio) { Radios.startSong(s.videoId, s.title, s.artist) })
                    add("radioType" to Act("Elegir tipo de radio…", Icons.Default.Tune) { set(7) })
                }
                if (!s.album.isNullOrBlank()) add("album" to Act("Ir al álbum", Icons.Default.Album) { Nav.openAlbum(norm(s.artist) + "\u0001" + norm(s.album)) })
                if (s.artist.isNotBlank()) add("artist" to Act("Ir al artista", Icons.Default.Person) { Nav.openArtist(norm(s.artist)) })
                add("info" to Act("Información", Icons.Default.Info) { set(4) })
                if (s.downloaded) add("edit" to Act("Editar datos y portada", Icons.Default.Edit) { set(3) })
                if (sel != null) add("select" to Act("Seleccionar varias", Icons.Default.Checklist) { sel.start(s.videoId) })
                if (s.videoId.length == 11) add("share" to Act("Compartir enlace", Icons.Default.Share) { shareText(ctx, remote.url) })
                add("dislike" to Act("No me gusta (recomendar menos)", Icons.Default.ThumbDown) { dislikeSong(s.videoId, s.title) })
                if (s.artist.isNotBlank()) add("dislikeArtist" to Act("No recomendar a este artista", Icons.Default.Block) { dislikeArtist(s.artist) })
                if (inList != null) add("removeFromList" to Act("Quitar de esta lista", Icons.Default.RemoveCircleOutline) {
                    if (onRemoveFromList != null) onRemoveFromList() else App.scope.launch { Playlists.removeFrom(inList, listOf(s.videoId)) }
                })
                if (s.downloaded) add("deleteFile" to Act("Eliminar archivo descargado", Icons.Default.DeleteSweep, true) { set(6) })
                add("remove" to Act("Quitar de la biblioteca", Icons.Default.Delete, true) { set(5) })
            }
            ActionSheet(s.title, s.artist, s.thumb, arrangedActs(acts)) { set(0) }
        }
        2 -> AddToPlaylistDialog(listOf(s.toPlaylistSong())) { set(0) }
        3 -> s.track?.let { EditSongDialog(it) { set(0) } } ?: set(0)
        4 -> SongInfoDialog(s) { set(0) }
        7 -> RadioModeSheet(s.title, s.thumb, { m -> Radios.startSong(s.videoId, s.title, s.artist, m) }) { set(0) }
        5 -> ConfirmDialog("¿Quitar \"${s.title}\" de la biblioteca?",
            if (s.downloaded) "Se borra el archivo de tu celular (si lo bajó la app) y se saca de todas las listas." else "Se saca de todas las listas.",
            "Quitar", { set(0) }) { App.scope.launch { Library.removeEverywhere(listOf(s)) } }
        6 -> ConfirmDialog("¿Eliminar el archivo de \"${s.title}\"?",
            "Se libera el espacio. Si está en alguna lista, sigue ahí para escucharla en la nube.", "Eliminar", { set(0) }) {
            s.track?.let { t -> App.scope.launch { Library.delete(t) } }
        }
    }
}

fun dislikeSong(vid: String, title: String) {
    App.scope.launch {
        App.db.dao().putDislike(Dislike(vid, "song", title, System.currentTimeMillis()))
        Reco.refilter()
    }
    toast("Listo: se va a recomendar menos de esto")
}

fun dislikeArtist(artist: String) {
    App.scope.launch {
        App.db.dao().putDislike(Dislike(norm(artist), "artist", artist, System.currentTimeMillis()))
        Reco.refilter()
    }
    toast("No se te va a recomendar más a $artist")
}

// ---------------- información de la canción ----------------
@Composable
private fun InfoLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(label, Modifier.weight(0.42f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value.ifBlank { "—" }, Modifier.weight(0.58f), style = MaterialTheme.typography.bodyMedium)
    }
}

/** Una línea de detalle elegible (ver DETAIL_FIELD_IDS). Los datos del archivo solo existen si está descargada. */
@Composable
private fun DetailLine(id: String, s: LibSong, t: Track?, d: FileDetails?) {
    when (id) {
        "album" -> InfoLine("Álbum", s.album ?: "")
        "year" -> InfoLine("Año", if (s.year > 0) s.year.toString() else "")
        "genre" -> InfoLine("Género", s.genre ?: "")
        "trackNo" -> if (t != null) InfoLine("N.º de pista", if (t.trackNo > 0) t.trackNo.toString() else "")
        "duration" -> InfoLine("Duración", if ((d?.durationSec ?: s.durationSec) > 0) fmtDuration(d?.durationSec ?: s.durationSec) else "")
        "label" -> if (t != null) InfoLine("Sello", t.label ?: "")
        "quality" -> if (t != null) InfoLine("Calidad elegida", t.quality)
        "size" -> if (t != null) InfoLine("Tamaño", fmtSize(d?.sizeBytes ?: t.sizeBytes))
        "path" -> if (t != null) InfoLine("Ubicación", t.filePath)
    }
}

@Composable
private fun InfoTitle(t: String) {
    Text(t, Modifier.padding(top = 12.dp, bottom = 4.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
}

/** Botón (i): datos de la canción + datos técnicos del archivo + historial de reproducción. */
@Composable
fun SongInfoDialog(s: LibSong, onDismiss: () -> Unit) {
    val played by Store.played.collectAsState()
    val p = played[s.videoId]
    val det by produceState<FileDetails?>(null, s.track?.id) { value = s.track?.let { FileInfo.read(it) } }
    val t = s.track
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text("Información") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                InfoTitle("Canción")
                InfoLine("Título", s.title)
                InfoLine("Artista", s.artist)
                // los datos elegidos en Ajustes, en el orden elegido
                parseFields(App.settings.detailFields, DETAIL_FIELD_IDS).forEach { f -> DetailLine(f, s, t, det) }
                if (t == null) {
                    Text("Todavía no está descargada: descargala para ver los datos técnicos del archivo.",
                        Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    InfoTitle("Archivo")
                    val d = det
                    InfoLine("Velocidad de bits", d?.bitrate ?: "…")
                    InfoLine("Frecuencia", d?.sampleRate ?: "…")
                    InfoLine("Profundidad de bits", d?.bitDepth ?: "…")
                    InfoLine("Formato", d?.format ?: "…")
                    InfoLine("Codificación", d?.codec ?: "…")
                    InfoLine("Canales", d?.channels ?: "…")
                }
                if (s.videoId.startsWith("loc_") || s.videoId in LocalImported.current) InfoLine("Importada", "Sí, de otro lado")
                InfoTitle("Historial")
                InfoLine("Fecha en que se agregó", fmtDate(s.addedAt))
                if (t != null) InfoLine("Fecha de modificación", fmtDate(det?.modifiedAt ?: 0L))
                InfoLine("Última reproducción", fmtDate(if (p != null && p.plays > 0) p.lastAt else 0L))
                InfoLine("Veces reproducida", (p?.plays ?: 0).toString())
                if (t != null && t.sourceUrl.isNotBlank()) InfoLine("Origen", t.sourceUrl)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cerrar") } }
    )
}

// ---------------- editar datos y portada ----------------
@Composable
fun EditSongDialog(t0: Track, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val all by Store.music.collectAsState()
    val t = all?.firstOrNull { it.id == t0.id } ?: t0            // se refresca cuando cambia la portada
    var title by remember { mutableStateOf(t0.title) }
    var artist by remember { mutableStateOf(t0.artist) }
    var album by remember { mutableStateOf(t0.album ?: "") }
    var year by remember { mutableStateOf(if (t0.year > 0) t0.year.toString() else "") }
    var genre by remember { mutableStateOf(t0.genre ?: "") }
    var no by remember { mutableStateOf(if (t0.trackNo > 0) t0.trackNo.toString() else "") }
    var label by remember { mutableStateOf(t0.label ?: "") }
    var busy by remember { mutableStateOf(false) }
    var showCoverEditor by remember { mutableStateOf(false) }
    if (showCoverEditor) CoverEditorDialog(t) { showCoverEditor = false }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) scope.launch {
            toast(if (Covers.setFromUri(t, uri)) "Portada cambiada" else "No se pudo usar esa imagen")
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text("Editar datos") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Cover(t.thumbPath?.let { "file://$it" }, Modifier.size(84.dp), 10.dp)
                    Column(Modifier.padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        TextButton(onClick = { picker.launch("image/*") }) { Text("Cambiar portada") }
                        TextButton(onClick = { showCoverEditor = true }, enabled = t.thumbPath != null) { Text("Editar portada") }
                        TextButton(onClick = {
                            scope.launch {
                                toast(if (Covers.saveCoverToGallery(t.thumbPath, t.title)) "Portada guardada en la galería" else "No se pudo guardar la portada")
                            }
                        }, enabled = t.thumbPath != null) { Text("Guardar en galería") }
                    }
                }
                OutlinedTextField(title, { title = it }, singleLine = true, label = { Text("Título") })
                OutlinedTextField(artist, { artist = it }, singleLine = true, label = { Text("Artista") })
                OutlinedTextField(album, { album = it }, singleLine = true, label = { Text("Álbum") })
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(year, { year = it.filter(Char::isDigit).take(4) }, singleLine = true, label = { Text("Año") }, modifier = Modifier.weight(1f))
                    OutlinedTextField(no, { no = it.filter(Char::isDigit).take(3) }, singleLine = true, label = { Text("N.º") }, modifier = Modifier.weight(1f))
                }
                OutlinedTextField(genre, { genre = it }, singleLine = true, label = { Text("Género") })
                OutlinedTextField(label, { label = it }, singleLine = true, label = { Text("Sello") })
                OutlinedButton(enabled = !busy, onClick = {
                    busy = true
                    scope.launch {
                        val i = Enrich.complete(t.videoId, title, artist, t.durationSec, album, year.toIntOrNull() ?: 0, genre, no.toIntOrNull() ?: 0, label,
                            useDescription = t.videoId.length == 11)
                        if (album.isBlank()) album = i.album ?: ""
                        if (year.isBlank() && i.year > 0) year = i.year.toString()
                        if (genre.isBlank()) genre = i.genre ?: ""
                        if (no.isBlank() && i.trackNo > 0) no = i.trackNo.toString()
                        if (label.isBlank()) label = i.label ?: ""
                        busy = false
                        toast("Datos completados (revisalos y guardá)")
                    }
                }) { Text(if (busy) "Buscando…" else "Buscar datos que faltan") }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val ti = title.trim().ifBlank { t.title }
                val ar = artist.trim().ifBlank { t.artist }
                val al = album.trim().ifBlank { null }
                App.scope.launch {
                    val d = App.db.dao()
                    d.updateFull(t.id, ti, ar, al, year.toIntOrNull() ?: 0, genre.trim().ifBlank { null }, no.toIntOrNull() ?: 0, label.trim().ifBlank { null })
                    if (t.videoId.isNotBlank()) d.mirrorSongMeta(t.videoId, ti, ar, al)
                }
                onDismiss()
            }) { Text("Guardar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

// ---------------- barra de selección múltiple ----------------
@Composable
fun SelectionBar(sel: Selection, songs: List<LibSong>, inList: Long? = null) {
    val chosen = songs.filter { it.videoId in sel.ids }
    var dlg by remember { mutableIntStateOf(0) }
    Surface(tonalElevation = 4.dp, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { sel.clear() }) { Icon(Icons.Default.Close, "Cancelar") }
            Text("${chosen.size} seleccionadas", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            IconButton(onClick = { sel.selectAll(songs.map { it.videoId }) }) { Icon(Icons.Default.SelectAll, "Seleccionar todo") }
            IconButton(enabled = chosen.isNotEmpty(), onClick = { dlg = 1 }) { Icon(Icons.Default.MoreVert, "Acciones") }
        }
    }
    when (dlg) {
        1 -> ActionSheet("${chosen.size} canciones", null, null, buildList {
            add(Act("Reproducir", Icons.Default.PlayArrow) { PlayerController.playSongs(chosen, 0); sel.clear() })
            add(Act("Reproducir a continuación", Icons.Default.SkipNext) {
                chosen.asReversed().forEach { PlayerController.playNextRemote(it.toRemote()) }; toast("Se reproducen a continuación"); sel.clear()
            })
            add(Act("Agregar a la cola", Icons.Default.QueueMusic) { chosen.forEach { PlayerController.enqueue(it.toRemote()) }; toast("Agregadas a la cola"); sel.clear() })
            add(Act("Agregar a una lista de reproducción…", Icons.Default.PlaylistAdd) { dlg = 2 })
            add(Act("Me gusta (Favoritas)", Icons.Default.Favorite) {
                App.scope.launch { Playlists.addSongs(FAV_ID, chosen.map { it.toPlaylistSong() }) }; toast("Agregadas a Favoritas"); sel.clear()
            })
            if (chosen.any { !it.downloaded }) add(Act("Descargar las que faltan", Icons.Default.Download) { Playlists.downloadMissingSongs(chosen); sel.clear() })
            if (inList != null) add(Act("Quitar de esta lista", Icons.Default.RemoveCircleOutline) {
                App.scope.launch { Playlists.removeFrom(inList, chosen.map { it.videoId }) }; sel.clear()
            })
            if (chosen.any { it.downloaded }) add(Act("Eliminar archivos descargados", Icons.Default.DeleteSweep, true) { dlg = 4 })
            add(Act("Quitar de la biblioteca", Icons.Default.Delete, true) { dlg = 3 })
        }) { dlg = 0 }
        2 -> AddToPlaylistDialog(chosen.map { it.toPlaylistSong() }) { dlg = 0; sel.clear() }
        3 -> ConfirmDialog("¿Quitar ${chosen.size} canciones de la biblioteca?", "Se borran los archivos descargados por la app y se sacan de todas las listas.", "Quitar", { dlg = 0 }) {
            App.scope.launch { Library.removeEverywhere(chosen) }; sel.clear()
        }
        4 -> ConfirmDialog("¿Eliminar los archivos de ${chosen.count { it.downloaded }} canciones?", "Las que estén en listas siguen ahí para escucharlas en la nube.", "Eliminar", { dlg = 0 }) {
            App.scope.launch { Library.deleteAll(chosen.mapNotNull { it.track }) }; sel.clear()
        }
    }
}

// ---------------- ♥ y canciones de la nube ----------------
/**
 * ♥ como Spotify. Toque: según Ajustes (guardar en Favoritas / elegir lista / descargar / descargar con opciones).
 * Mantener apretado: siempre elegir en qué lista guardarla.
 */
@Composable
fun HeartButton(r: Remote) {
    val liked by Store.likedIds.collectAsState()
    var pick by remember { mutableStateOf(false) }
    val isLiked = r.id in liked
    Box(
        Modifier.size(48.dp).tap({
            when (App.settings.heartAction) {
                "pick" -> pick = true
                "download" -> Saver.save(r)
                "ask" -> Saver.saveWithOptions(r)
                else -> {
                    Haptics.fire("like", "click")
                    App.scope.launch { Playlists.toggleLike(r) }
                    if (!isLiked && App.settings.autoDownloadLiked) Saver.save(r, quiet = true)
                }
            }
        }, { pick = true }),
        contentAlignment = Alignment.Center
    ) {
        Icon(if (isLiked) Icons.Default.Favorite else Icons.Default.FavoriteBorder, "Me gusta",
            tint = if (isLiked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (pick) AddToPlaylistDialog(listOf(r.toSong())) { pick = false }
}

/** Menú de una canción de la nube (resultados, mixes, listas). [extra] agrega acciones propias. */
@Composable
fun SongMenu(r: Remote, show: Boolean, onHide: () -> Unit, extra: List<Act> = emptyList()) {
    val ctx = LocalContext.current
    var dlg by remember { mutableIntStateOf(0) }
    val saved by Saved.ids.collectAsState()
    val liked by Store.likedIds.collectAsState()
    if (show) {
        val acts = buildList<Pair<String, Act>> {
            add("next" to Act("Reproducir a continuación", Icons.Default.SkipNext) { PlayerController.playNextRemote(r); toast("Se reproduce a continuación") })
            add("queue" to Act("Agregar a la cola", Icons.Default.QueueMusic) { PlayerController.enqueue(r); toast("Agregada a la cola") })
            add("playlist" to Act("Agregar a una lista de reproducción…", Icons.Default.PlaylistAdd) { dlg = 1 })
            add("like" to Act(if (r.id in liked) "Quitar de Favoritas" else "Me gusta (Favoritas)",
                if (r.id in liked) Icons.Default.Favorite else Icons.Default.FavoriteBorder) { App.scope.launch { Playlists.toggleLike(r) } })
            if (r.id !in saved && r.id.length == 11) {
                add("download" to Act("Descargar", Icons.Default.Download) { Saver.save(r) })
                add("downloadOpts" to Act("Descargar con opciones…", Icons.Default.Download) { Saver.saveWithOptions(r) })
            }
            if (r.id.length == 11 && Radios.enabled) {
                add("radio" to Act("Iniciar radio", Icons.Default.Radio) { Radios.startSong(r.id, r.title, r.artist) })
                add("radioType" to Act("Elegir tipo de radio…", Icons.Default.Tune) { dlg = 2 })
            }
            if (r.id.length == 11) add("share" to Act("Compartir enlace", Icons.Default.Share) { shareText(ctx, r.url) })
            add("dislike" to Act("No me gusta (recomendar menos)", Icons.Default.ThumbDown) { dislikeSong(r.id, r.title) })
            if (r.artist.isNotBlank()) add("dislikeArtist" to Act("No recomendar a este artista", Icons.Default.Block) { dislikeArtist(r.artist) })
            extra.forEachIndexed { i, x -> add("extra$i" to x) }
        }
        ActionSheet(r.title, r.artist + (r.album?.let { " · $it" } ?: ""), r.thumb, arrangedActs(acts), onHide)
    }
    if (dlg == 1) AddToPlaylistDialog(listOf(r.toSong())) { dlg = 0 }
    if (dlg == 2) RadioModeSheet(r.title, r.thumb, { m -> Radios.startSong(r.id, r.title, r.artist, m) }) { dlg = 0 }
}

/**
 * Fila de una canción de la nube (resultados de búsqueda, álbumes y artistas online).
 * [quickAction] = botón rápido junto al corazón: "next" (a continuación), "queue" (a la cola) o "none".
 */
@Composable
fun RemoteRow(r: Remote, quickAction: String = "none", onClick: () -> Unit) {
    var sheet by remember { mutableStateOf(false) }
    var addDlg by remember { mutableStateOf(false) }
    val fx = nowPlayingFx(r.id)
    val bg = if (fx != RowFx.NONE) MaterialTheme.colorScheme.primary.copy(alpha = 0.08f).compositeOver(MaterialTheme.colorScheme.surface) else MaterialTheme.colorScheme.surface
    val saved by Saved.ids.collectAsState()
    val target = SwipeTarget(remote = r, downloaded = r.id in saved, onAddToPlaylist = { addDlg = true })
    SwipeActionRow(target) {
    Row(
        Modifier.fillMaxWidth().background(bg).tap(onClick, { Haptics.fire("menu", "click"); sheet = true }).padding(start = 16.dp, top = rowVPad(), bottom = rowVPad()),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(rowThumb() + 8.dp)) {
            Cover(r.thumb, Modifier.matchParentSize(), 8.dp)
            NowPlayingMark(fx, Modifier.matchParentSize())
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(r.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge,
                color = if (fx != RowFx.NONE) MaterialTheme.colorScheme.primary else Color.Unspecified)
            Row(verticalAlignment = Alignment.CenterVertically) {
                DownloadBadge(r.id)
                val sub = buildString {
                    append(r.artist)
                    if (!r.album.isNullOrBlank()) append(" · ").append(r.album)
                    if (r.durationSec > 0) append(" · ").append(fmtDuration(r.durationSec))
                }
                Text(sub, Modifier.padding(start = 4.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        when (quickAction) {
            "next" -> IconButton(onClick = { PlayerController.playNextRemote(r); toast("Suena a continuación") }) {
                Icon(Icons.Default.QueuePlayNext, "Reproducir a continuación")
            }
            "queue" -> IconButton(onClick = { PlayerController.enqueue(r); toast("Agregada a la cola") }) {
                Icon(Icons.Default.PlaylistAdd, "Agregar a la cola")
            }
        }
        HeartButton(r)
        IconButton(onClick = { sheet = true }) { Icon(Icons.Default.MoreVert, "Opciones") }
    }
    }
    SongMenu(r, sheet, { sheet = false })
    if (addDlg) AddToPlaylistDialog(listOf(r.toSong())) { addDlg = false }
}

// ---------------- listas de reproducción ----------------
@Composable
fun AddToPlaylistDialog(songs: List<PlaylistSong>, onDismiss: () -> Unit) {
    val lists by Store.playlists.collectAsState()
    var creating by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun add(pid: Long) {
        scope.launch {
            Playlists.addSongs(pid, songs)
            toast("Agregado a la lista")
            onDismiss()
        }
    }

    if (creating) {
        TextInputDialog(v("Nueva lista de reproducción"), "", "Crear", { creating = false }) { name ->
            scope.launch { add(Playlists.create(name)) }
        }
    } else {
        AlertDialog(
            onDismissRequest = onDismiss, title = { Text(v("Guardar en…")) },
            text = {
                Column {
                    TextButton(onClick = { creating = true }) {
                        Icon(Icons.Default.Add, null); Spacer(Modifier.width(8.dp)); Text(v("Nueva lista"))
                    }
                    LazyColumn(Modifier.heightIn(max = 280.dp)) {
                        items(lists ?: emptyList(), key = { it.id }) { pl ->
                            Row(Modifier.fillMaxWidth().clickable { add(pl.id) }.padding(vertical = 12.dp, horizontal = 8.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                if (pl.id == FAV_ID) { Icon(Icons.Default.Favorite, null, tint = MaterialTheme.colorScheme.primary); Spacer(Modifier.width(12.dp)) }
                                Text(if (pl.id == FAV_ID) v(pl.name) else pl.name)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = onDismiss) { Text("Cerrar") } }
        )
    }
}
