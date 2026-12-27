package com.bibliotecayt.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.bibliotecayt.data.AlbumHit
import com.bibliotecayt.data.ArtistHit
import com.bibliotecayt.data.Nav
import com.bibliotecayt.data.norm
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.bibliotecayt.App
import com.bibliotecayt.Shared
import com.bibliotecayt.data.Online
import com.bibliotecayt.data.Remote
import com.bibliotecayt.data.SearchTerm
import com.bibliotecayt.data.UiState
import com.bibliotecayt.player.PlayerController
import com.bibliotecayt.player.StreamResolver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import com.bibliotecayt.data.NetBlocked
import com.bibliotecayt.data.NetFeature
import com.bibliotecayt.data.NetPolicy
import com.bibliotecayt.data.Net
import com.bibliotecayt.data.searchWarmCount
import com.bibliotecayt.data.tapSingle
import androidx.compose.ui.platform.LocalFocusManager

/** Estado de la búsqueda: sobrevive al cambio de pestaña. */
object SearchState {
    var query by mutableStateOf("")
    var results by mutableStateOf<List<Remote>>(emptyList())
    var albums by mutableStateOf<List<AlbumHit>>(emptyList())
    var artists by mutableStateOf<List<ArtistHit>>(emptyList())
    var loading by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)

    private var runId = 0

    fun run(q: String) {
        val t = q.trim()
        if (t.isEmpty()) return
        val me = ++runId
        query = t; loading = true; error = null
        albums = emptyList(); artists = emptyList()
        App.scope.launch(Dispatchers.IO) {
            try {
                val d = App.db.dao()
                val now = System.currentTimeMillis()
                d.insertTerm(SearchTerm(t, 0, now)); d.bumpTerm(t, now)
                var warmed = false
                val st = App.settings
                fun warmTop(r: List<Remote>) {
                    if (warmed || r.isEmpty()) return
                    warmed = true
                    // Deja listo el audio de los primeros resultados (por defecto solo el primero): al tocar, suena casi al instante.
                    // Solo si el modo de consumo permite precargar: cada resolución son ~15 KB de red (se cuenta en el medidor).
                    val n = searchWarmCount(st.searchWarm, st.prefetch, NetPolicy.allowed(NetFeature.PREFETCH), Net.isMetered(), st.prefetchWifiOnly)
                    r.take(n).forEach { x -> StreamResolver.warm(x.id) }
                }
                // las canciones se ven apenas llegan; álbumes y artistas se suman después
                val b = Online.searchAll(t) { part ->
                    if (me == runId) { results = part.songs; loading = false; warmTop(part.songs) }
                }
                if (me != runId) return@launch                      // ya hay una búsqueda más nueva: esta no pisa nada
                val r = b.songs
                results = r; albums = b.albums; artists = b.artists
                if (r.isEmpty() && b.albums.isEmpty() && b.artists.isEmpty()) error = "Sin resultados"
                warmTop(r)
            } catch (e: NetBlocked) {
                if (me == runId) error = e.message
            } catch (e: Throwable) {
                if (me == runId) error = "No se pudo buscar: " + (e.message ?: "error").take(120)
            } finally {
                if (me == runId) loading = false
            }
        }
    }
}

@Composable
fun SearchScreen() {
    if (!com.bibliotecayt.data.Connectivity.isOnline) {
        OfflinePanel("Sin conexión", "Buscar en YouTube Music necesita internet. Mientras tanto podés escuchar lo que descargaste.")
        return
    }
    val mode = UiState.searchMode   // 0 canciones oficiales, 1 navegador de YouTube
    Column(Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = mode) {
            Tab(selected = mode == 0, onClick = { UiState.searchMode = 0 }, text = { Text("Canciones") })
            Tab(selected = mode == 1, onClick = { UiState.searchMode = 1 }, text = { Text("YouTube") })
        }
        if (mode == 1) BrowserScreen(onDownload = { Shared.url = it }) else OnlineSearch()
    }
}

@Composable
private fun OnlineSearch() {
    val dao = App.db.dao()
    val terms by remember { dao.recentTerms() }.collectAsState(initial = emptyList<SearchTerm>())
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    var text by remember { mutableStateOf(SearchState.query) }
    val results = SearchState.results
    val hasAny = results.isNotEmpty() || SearchState.albums.isNotEmpty() || SearchState.artists.isNotEmpty()

    Column(Modifier.fillMaxSize()) {
        SearchField(text, { text = it }, "Canción, artista o álbum…", onSearch = { SearchState.run(text) })
        when {
            SearchState.loading -> Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            !hasAny -> {
                SearchState.error?.let { Text(it, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error) }
                if (terms.isNotEmpty()) {
                    Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Búsquedas recientes", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                        TextButton(onClick = { scope.launch { dao.clearTerms() } }) { Text("Borrar") }
                    }
                    LazyColumn {
                        items(terms, key = { it.term }) { t ->
                            Row(Modifier.fillMaxWidth().clickable { text = t.term; SearchState.run(t.term) }.padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.History, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                Spacer(Modifier.width(16.dp)); Text(t.term)
                            }
                        }
                    }
                } else Text("Buscá canciones oficiales (con álbum) y escuchalas al instante.\nTocá el corazón para guardarlas en tu biblioteca mientras seguís escuchando.",
                    Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            else -> LazyColumn(contentPadding = PaddingValues(bottom = 8.dp)) {
                if (SearchState.artists.isNotEmpty()) {
                    item(key = "h_artists") { SectionTitle("Artistas") }
                    item(key = "artists") { SearchArtistsRow(SearchState.artists) }
                }
                if (SearchState.albums.isNotEmpty()) {
                    item(key = "h_albums") { SectionTitle("Álbumes") }
                    item(key = "albums") { SearchAlbumsRow(SearchState.albums) }
                }
                if (results.isNotEmpty()) {
                    item(key = "h_songs") { SectionTitle("Canciones") }
                    item(key = "play") {
                        Row(Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
                            Button(onClick = { if (App.settings.searchCloseKb) focus.clearFocus(); PlayerController.playRemote(results, 0, single = false) }) {
                                Icon(Icons.Default.PlayArrow, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Reproducir todo")
                            }
                        }
                    }
                    items(results, key = { it.id }) { r ->
                        RemoteRow(r, quickAction = App.settings.searchRowAction) {
                            // el teclado tapaba el mini reproductor y la lista: se esconde al tocar un resultado
                            if (App.settings.searchCloseKb) focus.clearFocus()
                            val single = tapSingle(App.settings.searchTapMode, App.settings.tapPlaysList)
                            PlayerController.playRemote(results, results.indexOf(r), single = single)
                        }
                    }
                }
            }
        }
    }
}

/** Artistas que coinciden con lo buscado: foto redonda y nombre. Tocar abre el perfil. */
@Composable
private fun SearchArtistsRow(list: List<ArtistHit>) {
    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(list, key = { it.browseId }) { a ->
            Column(
                Modifier.width(92.dp).clip(RoundedCornerShape(12.dp)).clickable { Nav.openRemoteArtist(a.name, a.browseId) }.padding(6.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Cover(a.thumb.ifBlank { null }, Modifier.size(76.dp), 38.dp)
                Text(a.name, Modifier.padding(top = 4.dp), maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

/** Álbumes que coinciden: tarjeta compacta. Tocar abre el álbum completo (con todas sus canciones en orden). */
@Composable
private fun SearchAlbumsRow(list: List<AlbumHit>) {
    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(list, key = { it.browseId }) { a ->
            Column(Modifier.width(124.dp).clip(RoundedCornerShape(12.dp)).clickable { Nav.openRemoteAlbum(a.browseId) }.padding(6.dp)) {
                Cover(a.thumb.ifBlank { null }, Modifier.size(112.dp), 10.dp)
                Text(a.name, Modifier.padding(top = 4.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                Text(a.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
