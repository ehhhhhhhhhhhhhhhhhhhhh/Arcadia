package com.bibliotecayt.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bibliotecayt.App
import com.bibliotecayt.data.*
import kotlinx.coroutines.launch

/**
 * Revisión de canciones repetidas: muestra los grupos y deja elegir qué copias quitar. Nada se borra sin tu confirmación;
 * la copia sugerida para conservar (mejor calidad, con álbum) nunca viene marcada para quitar.
 */
@Composable
fun DuplicatesDialog(onDismiss: () -> Unit) {
    val tracks by Store.music.collectAsState()
    val byId = remember(tracks) { (tracks ?: emptyList()).associateBy { it.id } }
    val groups = remember(tracks) {
        findDuplicates((tracks ?: emptyList()).filter { !it.isVideo }.map {
            DupItem(it.id, it.videoId, it.title, it.artist, it.album, it.durationSec, it.sizeBytes, it.addedAt)
        })
    }
    val remove = remember { mutableStateListOf<Long>() }
    LaunchedEffect(groups) { remove.clear(); remove.addAll(groups.flatMap { g -> g.others.map { it.id } }) }
    var confirm by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val freed = remove.sumOf { byId[it]?.sizeBytes ?: 0L }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Canciones repetidas") },
        text = {
            if (groups.isEmpty()) Text("No encontré canciones repetidas en tu biblioteca.")
            else Column {
                Text("${groups.size} grupo(s). Viene marcado quitar lo que sobra; la copia que se conserva es la de mejor calidad. Revisá antes de confirmar.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                LazyColumn(Modifier.heightIn(max = 380.dp).padding(top = 8.dp)) {
                    groups.forEach { g ->
                        item(key = "h" + g.keepId) {
                            Text(g.reason, Modifier.padding(top = 10.dp, bottom = 2.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        }
                        items(g.items, key = { it.id }) { d ->
                            val keep = d.id == g.keepId
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                if (keep) Text("Se conserva", Modifier.width(88.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                else Checkbox(checked = d.id in remove, onCheckedChange = { on -> if (on) remove.add(d.id) else remove.remove(d.id) }, modifier = Modifier.width(48.dp))
                                if (!keep) Spacer(Modifier.width(40.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(d.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                                    Text(listOfNotNull(d.artist.ifBlank { null }, fmtSize(d.sizeBytes), if (d.durationSec > 0) fmtDuration(d.durationSec) else null,
                                        byId[d.id]?.quality?.ifBlank { null }).joinToString(" · "),
                                        maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (groups.isNotEmpty()) TextButton(onClick = { confirm = true }, enabled = remove.isNotEmpty()) { Text("Quitar ${remove.size} (${fmtSize(freed)})") }
            else TextButton(onClick = onDismiss) { Text("Cerrar") }
        },
        dismissButton = { if (groups.isNotEmpty()) TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
    if (confirm) ConfirmDialog(
        "¿Quitar ${remove.size} copia(s)?",
        "Se borran esos archivos del celular y se liberan ${fmtSize(freed)}. Las canciones que están en listas siguen ahí (se escuchan desde la nube si hace falta).",
        "Quitar", { confirm = false }
    ) {
        val doomed = remove.mapNotNull { byId[it] }
        scope.launch { Library.deleteAll(doomed); toast("Listo: ${doomed.size} copia(s) quitadas"); onDismiss() }
    }
}
