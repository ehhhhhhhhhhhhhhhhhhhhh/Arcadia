package com.bibliotecayt.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bibliotecayt.App
import com.bibliotecayt.data.*
import com.bibliotecayt.player.PlayerController
import kotlinx.coroutines.launch

/**
 * Letra de la canción que suena.
 * - Sincronizada: resalta la línea actual (con las vecinas más claras), la centra sola y al tocar una línea salta a ese momento.
 * - Sin sincronizar: se muestra tal cual y se avisa; no se finge sincronización.
 * - Se puede buscar dentro de la letra, editarla (si conserva los tiempos "[mm:ss.xx]" sigue sincronizada) y cambiar el tamaño.
 */
@Composable
fun LyricsCard(vid: String, song: LibSong, posMs: Long, fg: Color) {
    val s = App.settings
    val row by remember(vid) { App.db.dao().lyricsFlow(vid) }.collectAsState(initial = null)
    var busy by remember(vid) { mutableStateOf(false) }
    var edit by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var searching by remember(vid) { mutableStateOf(false) }
    var query by remember(vid) { mutableStateOf("") }
    var matchPos by remember(vid, query) { mutableIntStateOf(-1) }
    val scope = rememberCoroutineScope()

    // búsqueda automática también al abrir la tarjeta (LyricsAuto no repite si ya lo intentó hace poco)
    LaunchedEffect(vid) { if (s.lyricsAuto) LyricsAuto.request(vid, song.title, song.artist, song.album, song.durationSec) }

    fun fetch() {
        if (busy) return
        busy = true
        scope.launch {
            val withDur = song.copy(durationSec = if (song.durationSec > 0) song.durationSec else PlayerController.durationMs / 1000)
            val ok = runCatching { Lyrics.fetchAndSave(withDur) }.getOrDefault(false)
            busy = false
            if (!ok) toast("No se encontró la letra (probá escribirla vos)")
        }
    }

    Card(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        colors = CardDefaults.cardColors(containerColor = Color.Black.copy(alpha = 0.30f))
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Letra", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = fg)
                if (row != null) {
                    IconButton(onClick = { searching = !searching; if (!searching) query = "" }) {
                        Icon(Icons.Default.Search, "Buscar en la letra", tint = fg.copy(alpha = if (searching) 1f else 0.8f))
                    }
                    IconButton(onClick = { edit = true }) { Icon(Icons.Default.Edit, "Editar letra", tint = fg.copy(alpha = 0.8f)) }
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "Más", tint = fg.copy(alpha = 0.8f)) }
                        DropdownMenu(menu, { menu = false }) {
                            DropdownMenuItem(text = { Text("Letra más grande") }, onClick = { s.lyricsSize = (s.lyricsSize + 2).coerceAtMost(30) })
                            DropdownMenuItem(text = { Text("Letra más chica") }, onClick = { s.lyricsSize = (s.lyricsSize - 2).coerceAtLeast(12) })
                            DropdownMenuItem(text = { Text("Buscar de nuevo") }, onClick = { menu = false; fetch() })
                            DropdownMenuItem(text = { Text("Borrar letra") }, onClick = { menu = false; scope.launch { App.db.dao().deleteLyrics(vid) } })
                        }
                    }
                }
            }
            val r = row
            if (r == null) {
                Text(
                    "Todavía no tenés la letra de esta canción. Se busca solo cuando tocás el botón.",
                    color = fg.copy(alpha = 0.75f), style = MaterialTheme.typography.bodyMedium
                )
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button(onClick = { fetch() }, enabled = !busy) { Text(if (busy) "Buscando…" else "Buscar letra") }
                    TextButton(onClick = { edit = true }) { Text("Escribirla", color = fg) }
                    if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = fg)
                }
            } else {
                val rows = remember(r.plain, r.synced, s.lyricsSynced) { lyricRows(r.plain, r.synced, s.lyricsSynced) }
                val synced = lyricsAreSynced(rows)
                val cur = if (synced) currentLyricIndex(rows, posMs) else -1
                val matches = remember(rows, query) { searchLyricRows(rows, query) }
                val ls = rememberLazyListState()
                val density = LocalDensity.current

                // Auto-scroll: la línea que suena queda en el centro (salvo que se esté mirando una coincidencia de la búsqueda).
                LaunchedEffect(cur, synced) {
                    if (synced && cur >= 0 && !(searching && matchPos >= 0)) {
                        val itemPx = with(density) { (s.lyricsSize * 1.3f).sp.toPx() + 10.dp.toPx() }
                        val half = ls.layoutInfo.viewportSize.height / 2f
                        ls.animateScrollToItem(cur, scrollOffset = -(half - itemPx / 2f).toInt().coerceAtLeast(0))
                    }
                }
                // Ir a la coincidencia elegida.
                LaunchedEffect(matchPos, matches) {
                    val idx = matches.getOrNull(matchPos)
                    if (idx != null) ls.animateScrollToItem(idx)
                }

                if (searching) {
                    Row(Modifier.padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            query, { query = it },
                            Modifier.weight(1f), singleLine = true,
                            placeholder = { Text("Buscar en la letra") },
                            textStyle = MaterialTheme.typography.bodyMedium.copy(color = fg)
                        )
                        Text(
                            if (query.isBlank()) "" else if (matches.isEmpty()) "0" else "${(matchPos.coerceAtLeast(0)) + 1}/${matches.size}",
                            Modifier.padding(horizontal = 6.dp), color = fg.copy(alpha = 0.8f), style = MaterialTheme.typography.labelMedium
                        )
                        IconButton(onClick = { matchPos = stepMatch(matchPos, matches.size, -1) }, enabled = matches.isNotEmpty()) {
                            Icon(Icons.Default.KeyboardArrowUp, "Anterior", tint = fg)
                        }
                        IconButton(onClick = { matchPos = stepMatch(matchPos, matches.size, 1) }, enabled = matches.isNotEmpty()) {
                            Icon(Icons.Default.KeyboardArrowDown, "Siguiente", tint = fg)
                        }
                    }
                }

                LazyColumn(state = ls, modifier = Modifier.fillMaxWidth().heightIn(max = if (synced) 340.dp else 420.dp)) {
                    itemsIndexed(rows) { i, l ->
                        val isCur = synced && i == cur
                        val isMatch = i in matches
                        val isChosen = matches.getOrNull(matchPos) == i
                        val dist = if (synced && cur >= 0) kotlin.math.abs(i - cur) else 99
                        val alpha = when {
                            !synced -> 1f
                            isCur -> 1f
                            dist == 1 -> 0.8f      // contexto: la anterior y la siguiente
                            else -> 0.5f
                        }
                        val base = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .let { if (isMatch) it.background(fg.copy(alpha = if (isChosen) 0.28f else 0.14f)) else it }
                            .let { m -> l.ms?.let { ms -> m.clickable { PlayerController.seekTo(ms) } } ?: m }
                            .padding(vertical = 5.dp, horizontal = 4.dp)
                        Text(
                            if (l.text.isBlank()) (if (synced) "♪" else " ") else l.text, base,
                            fontSize = s.lyricsSize.sp, lineHeight = (s.lyricsSize * 1.3f).sp,
                            fontWeight = if (isCur || isChosen) FontWeight.Bold else FontWeight.Normal,
                            color = fg.copy(alpha = alpha)
                        )
                    }
                }
                Text(
                    if (synced) "Tocá una línea para ir a ese momento" else "Letra sin sincronizar",
                    Modifier.padding(top = 8.dp), style = MaterialTheme.typography.labelSmall, color = fg.copy(alpha = 0.6f)
                )
                if (r.edited) Text("Editada por vos", Modifier.padding(top = 2.dp), style = MaterialTheme.typography.labelSmall, color = fg.copy(alpha = 0.6f))
            }
        }
    }

    if (edit) {
        var text by remember { mutableStateOf(row?.let { editableLyrics(it.plain, it.synced) } ?: "") }
        AlertDialog(
            onDismissRequest = { edit = false },
            title = { Text("Letra de \"${song.title}\"") },
            text = {
                Column {
                    OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth().heightIn(min = 200.dp, max = 380.dp), label = { Text("Letra") })
                    Text(
                        "Si dejás los tiempos [mm:ss.xx] al inicio de cada línea, la letra sigue sincronizada.",
                        Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelSmall
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val old = row
                    val t = text.trim()
                    scope.launch {
                        if (t.isBlank()) App.db.dao().deleteLyrics(vid)
                        else {
                            val e = applyLyricsEdit(t)
                            val changed = old == null || t != editableLyrics(old.plain, old.synced).trim()
                            Lyrics.save(vid, e.plain, e.synced, changed || old?.edited == true)
                        }
                    }
                    edit = false
                }) { Text("Guardar") }
            },
            dismissButton = { TextButton(onClick = { edit = false }) { Text("Cancelar") } }
        )
    }
}
