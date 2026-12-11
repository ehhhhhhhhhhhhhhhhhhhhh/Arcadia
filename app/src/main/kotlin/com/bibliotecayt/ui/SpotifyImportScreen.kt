package com.bibliotecayt.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.bibliotecayt.data.*
import kotlinx.coroutines.launch

/** Qué filas se muestran en la revisión. */
private enum class ReviewFilter(val label: String) { REVIEW("Para revisar"), SURE("Seguras"), NONE("Sin resultado"), ALL("Todas") }

/**
 * Importar listas de Spotify: elegís un archivo (CSV o JSON exportado) o pegás el enlace de una lista pública.
 * Se buscan las canciones en YouTube Music, lo seguro se acepta solo y lo dudoso lo revisás vos antes de crear la lista.
 */
@Composable
fun SpotifyImportScreen(onClose: () -> Unit) {
    val S = SpotifyImport
    Dialog(onDismissRequest = { if (S.stage == ImportStage.SEARCHING) S.pause(); onClose() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Importar desde Spotify", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    IconButton(onClick = { if (S.stage == ImportStage.SEARCHING) S.pause(); onClose() }) { Icon(Icons.Default.Close, "Cerrar") }
                }
                when (S.stage) {
                    ImportStage.START -> StartView()
                    ImportStage.CHOOSE -> ChooseView()
                    ImportStage.SEARCHING -> SearchingView()
                    ImportStage.REVIEW -> ReviewView { n ->
                        toast(if (n > 0) "Lista creada con $n canciones" else "No quedó ninguna canción para importar")
                        if (n > 0) { S.reset(); onClose() }
                    }
                }
            }
        }
    }
}

@Composable
private fun StartView() {
    val S = SpotifyImport
    var link by remember { mutableStateOf("") }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) S.loadFile(uri) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Solo se leen los nombres (título, artista, álbum y duración). El audio nunca sale de Spotify: cada canción se busca en YouTube Music y vos revisás lo que no esté claro antes de crear la lista.")
        SectionTitle("Con un archivo (lo más completo)")
        Text("• Un CSV de tu lista (por ejemplo, el que genera Exportify).\n• Un JSON de “Descargar tus datos” de Spotify: Playlist1.json, YourLibrary.json o el historial.", style = MaterialTheme.typography.bodyMedium)
        Button(enabled = !S.busy, onClick = { picker.launch(arrayOf("text/csv", "text/comma-separated-values", "application/json", "text/plain", "*/*")) }) { Text("Elegir archivo") }
        SectionTitle("Con un enlace")
        OutlinedTextField(link, { link = it }, singleLine = true, label = { Text("Enlace de una lista o álbum público") }, modifier = Modifier.fillMaxWidth())
        OutlinedButton(enabled = !S.busy && link.isNotBlank(), onClick = { S.loadLink(link) }) { Text("Leer enlace") }
        Text("Con el enlace se leen solo las primeras canciones de la lista y solo si es pública; es la parte más frágil porque depende de cómo arme Spotify su página. Para listas largas usá el archivo.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (S.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (S.message.isNotBlank()) Text(S.message, color = MaterialTheme.colorScheme.error)
        if (S.rows.isNotEmpty()) TextButton(onClick = { S.reset() }) { Text("Descartar la importación anterior") }
    }
}

@Composable
private fun ChooseView() {
    val S = SpotifyImport
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("El archivo trae varias listas. Elegí cuál importar:")
        S.choices.forEach { p ->
            OutlinedCard(Modifier.fillMaxWidth().clickable { S.choose(p) }) {
                Column(Modifier.padding(12.dp)) {
                    Text(p.name ?: "Lista", style = MaterialTheme.typography.titleMedium)
                    Text("${p.items.size} canciones", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        TextButton(onClick = { S.reset() }) { Text("Volver") }
    }
}

@Composable
private fun SearchingView() {
    val S = SpotifyImport
    val total = S.rows.size.coerceAtLeast(1)
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Buscando en YouTube Music…", style = MaterialTheme.typography.titleMedium)
        LinearProgressIndicator(progress = { S.done.toFloat() / total }, Modifier.fillMaxWidth())
        Text("${S.done} de ${S.rows.size} canciones", style = MaterialTheme.typography.bodyMedium)
        if (S.message.isNotBlank()) Text(S.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("Es una búsqueda por canción; podés pausar y seguir después. Si cerrás esta pantalla, lo ya buscado se conserva.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedButton(onClick = { S.pause() }) { Text("Pausar y revisar lo encontrado") }
    }
}

@Composable
private fun ReviewView(onSaved: (Int) -> Unit) {
    val S = SpotifyImport
    val scope = rememberCoroutineScope()
    var filter by remember { mutableStateOf(ReviewFilter.REVIEW) }
    val rows = S.rows
    val searched = rows.filter { it.searched }
    val sure = searched.count { it.level == MatchLevel.SURE }
    val doubt = searched.count { it.level == MatchLevel.DOUBTFUL }
    val none = searched.count { it.level == MatchLevel.NONE }
    val missing = rows.size - searched.size
    val shown = remember(filter, rows, searched.size, S.acceptDoubtful) {
        rows.filter { r ->
            when (filter) {
                ReviewFilter.ALL -> true
                ReviewFilter.REVIEW -> r.searched && r.level == MatchLevel.DOUBTFUL
                ReviewFilter.SURE -> r.searched && r.level == MatchLevel.SURE
                ReviewFilter.NONE -> r.searched && r.level == MatchLevel.NONE
            }
        }
    }
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(S.name, { S.name = it }, singleLine = true, label = { Text("Nombre de la lista") }, modifier = Modifier.fillMaxWidth())
            Text("Seguras: $sure · Para revisar: $doubt · Sin resultado: $none" + if (missing > 0) " · Sin buscar: $missing" else "",
                style = MaterialTheme.typography.bodyMedium)
            if (S.message.isNotBlank()) Text(S.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(checked = S.acceptDoubtful, onCheckedChange = { S.applyAcceptDoubtful(it) })
                Text("Aceptar también las dudosas", Modifier.padding(start = 10.dp), style = MaterialTheme.typography.bodyMedium)
            }
            if (missing > 0) OutlinedButton(onClick = { S.startSearch() }) { Text("Buscar las que faltan") }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ReviewFilter.values().forEach { f ->
                    FilterChip(selected = filter == f, onClick = { filter = f }, label = { Text(f.label) })
                }
            }
        }
        if (shown.isEmpty()) Text("No hay canciones en esta vista.", Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)) {
            items(shown) { r -> ReviewRow(r) }
        }
        val n = S.chosenCount()
        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { S.reset() }) { Text("Empezar de nuevo") }
            Spacer(Modifier.weight(1f))
            Button(enabled = n > 0 && !S.busy, onClick = { scope.launch { onSaved(S.save(S.name)) } }) { Text("Crear lista ($n)") }
        }
    }
}

@Composable
private fun ReviewRow(r: ImportRow) {
    var open by remember(r) { mutableStateOf(r.level != MatchLevel.SURE) }
    val chosen = r.chosen?.let { r.cands.getOrNull(it) }
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { open = !open }) {
            Column(Modifier.weight(1f)) {
                Text(r.item.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
                Text(listOf(r.item.artist, r.item.album.orEmpty(), if (r.item.durationSec > 0) fmtDuration(r.item.durationSec) else "").filter { it.isNotBlank() }.joinToString(" · "),
                    maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(
                when {
                    !r.searched -> if (r.failed) "Falló" else "Sin buscar"
                    chosen != null -> "✓ ${chosen.score}"
                    r.cands.isEmpty() -> "Sin resultado"
                    else -> "No importar"
                },
                style = MaterialTheme.typography.labelMedium,
                color = if (chosen != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (open && r.searched) {
            if (r.cands.isEmpty()) Text("No se encontró nada parecido en YouTube Music.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            r.cands.forEachIndexed { i, c ->
                Row(Modifier.fillMaxWidth().clickable { r.chosen = i }.padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = r.chosen == i, onClick = { r.chosen = i })
                    Column(Modifier.weight(1f)) {
                        Text(c.remote.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                        Text(listOf(c.remote.artist, c.remote.album.orEmpty(), if (c.remote.durationSec > 0) fmtDuration(c.remote.durationSec) else "").filter { it.isNotBlank() }.joinToString(" · "),
                            maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text("${c.score}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (r.cands.isNotEmpty()) Row(Modifier.fillMaxWidth().clickable { r.chosen = null }.padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = r.chosen == null, onClick = { r.chosen = null })
                Text("No importar esta", style = MaterialTheme.typography.bodyMedium)
            }
        }
        HorizontalDivider(Modifier.padding(top = 6.dp))
    }
}
