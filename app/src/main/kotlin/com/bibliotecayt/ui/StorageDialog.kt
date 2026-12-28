package com.bibliotecayt.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.bibliotecayt.data.*
import kotlinx.coroutines.launch

/** "Limpiar espacio": muestra cuánto ocupa cada cosa que sobra y borra solo lo que tildás. */
@Composable
fun StorageDialog(onDismiss: () -> Unit) {
    var report by remember { mutableStateOf<StorageReport?>(null) }
    var tmp by remember { mutableStateOf(true) }
    var cache by remember { mutableStateOf(false) }
    var thumbs by remember { mutableStateOf(true) }
    var media by remember { mutableStateOf(false) }       // por prudencia, los archivos sueltos NO vienen tildados
    val scope = rememberCoroutineScope()
    var stale by remember { mutableStateOf<List<Track>>(emptyList()) }
    var dropStale by remember { mutableStateOf(false) }      // nunca viene tildado: se borran archivos del celular
    LaunchedEffect(Unit) { report = Storage.scan(); stale = staleTracks() }

    @Composable fun line(on: Boolean, set: (Boolean) -> Unit, title: String, sub: String, enabled: Boolean) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Checkbox(on && enabled, set, enabled = enabled)
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyMedium)
                Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }

    val r = report
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Limpiar espacio") },
        text = {
            if (r == null) Text("Midiendo…") else Column {
                line(tmp, { tmp = it }, "Restos de descargas interrumpidas", fmtSize(r.tmpBytes), r.tmpBytes > 0)
                line(cache, { cache = it }, "Caché de audio (canciones escuchadas en la nube)", fmtSize(r.streamCacheBytes) + " · se vuelve a llenar al escuchar", r.streamCacheBytes > 0)
                line(thumbs, { thumbs = it }, "Portadas que ninguna canción usa", "${r.orphanThumbs.size} archivo(s) · ${fmtSize(totalSize(r.orphanThumbs))}", r.orphanThumbs.isNotEmpty())
                line(dropStale, { dropStale = it }, "Descargas que no escuchás hace más de ${STALE_DAYS / 30} meses",
                    "${stale.size} canción(es) · ${fmtSize(stale.sumOf { it.sizeBytes })} · no incluye favoritas; se borran del celular", stale.isNotEmpty())
                line(media, { media = it }, "Audios o videos que no están en tu biblioteca", "${r.orphanMedia.size} archivo(s) · ${fmtSize(totalSize(r.orphanMedia))} · revisalo: se borran del celular", r.orphanMedia.isNotEmpty())
            }
        },
        confirmButton = {
            TextButton(enabled = r != null, onClick = {
                scope.launch {
                    var f = Storage.clean(r!!, tmp, cache, thumbs, media)
                    if (dropStale && stale.isNotEmpty()) { f += stale.sumOf { it.sizeBytes }; Library.deleteAll(stale) }
                    toast("Listo: se liberaron ${fmtSize(f)}"); onDismiss()
                }
            }) { Text("Limpiar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}
