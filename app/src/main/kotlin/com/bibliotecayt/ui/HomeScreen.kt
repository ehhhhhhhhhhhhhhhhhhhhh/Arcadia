package com.bibliotecayt.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bibliotecayt.App
import com.bibliotecayt.data.Online
import com.bibliotecayt.data.Reco
import com.bibliotecayt.data.Remote
import com.bibliotecayt.data.UiState
import com.bibliotecayt.player.PlayerController

@Composable
fun HomeScreen() {
    val s = App.settings
    if (!com.bibliotecayt.data.Connectivity.isOnline) {
        OfflinePanel("Sin conexión", "Las recomendaciones necesitan internet. Tus descargas siguen sonando.")
        return
    }
    LaunchedEffect(s.recoEnabled) { if (s.recoEnabled) Reco.ensure(false) }

    LazyColumn(state = UiState.home, contentPadding = PaddingValues(bottom = 16.dp)) {
        item(key = "head") {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Recomendaciones", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                if (s.recoEnabled) IconButton(onClick = { Reco.ensure(true) }) { Icon(Icons.Default.Refresh, "Actualizar") }
            }
        }
        if (!s.recoEnabled) item(key = "off") {
            Text("Las recomendaciones están desactivadas (Ajustes → Recomendaciones).", Modifier.padding(24.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else if (Reco.sections.isEmpty()) item(key = "empty") {
            Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                if (Reco.loading) Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp); Spacer(Modifier.width(12.dp)); Text("Armando tus mixes…")
                } else Text("Escuchá música desde Buscar y acá van a aparecer tus mixes, radios de artistas y artistas nuevos.",
                    textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        items(Reco.sections, key = { it.title }) { sec ->
            Column {
                SectionTitle(sec.title)
                LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    itemsIndexed(sec.items, key = { _, r -> r.id }) { i, r ->
                        if (sec.kind == 1) ArtistCard(r) else RemoteCard(r) { PlayerController.playRemote(sec.items, i) }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RemoteCard(r: Remote, onClick: () -> Unit) {
    var sheet by remember { mutableStateOf(false) }
    Column(Modifier.width(140.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(10.dp)).tap(onClick, { sheet = true }).padding(4.dp)) {
        Box {
            Cover(r.thumb, Modifier.fillMaxWidth().aspectRatio(1f))
            Box(Modifier.align(Alignment.BottomEnd)) { HeartButton(r) }
        }
        Text(r.title, Modifier.padding(top = 4.dp), maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
        Text(r.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    SongMenu(r, sheet, { sheet = false })
}

/** Artista nuevo: toca para escuchar su radio. */
@Composable
private fun ArtistCard(r: Remote) {
    Column(Modifier.width(104.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(10.dp))
        .clickableNoRipple { Online.startRadio(r.id, r.title, r.artist) }.padding(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Cover(r.thumb, Modifier.size(92.dp), 999.dp)
        Text(r.artist, Modifier.padding(top = 6.dp), maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
            style = MaterialTheme.typography.labelLarge)
    }
}

private fun Modifier.clickableNoRipple(onClick: () -> Unit): Modifier = this.then(Modifier.tap(onClick))
