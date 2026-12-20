package com.bibliotecayt.data

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import com.bibliotecayt.App
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** Todo lo pesado se calcula una vez en segundo plano; las pantallas solo leen el resultado. */
object Store {
    private val dao get() = App.db.dao()

    val music: StateFlow<List<Track>?> by lazy { dao.music().stateIn(App.scope, SharingStarted.Eagerly, null) }
    val playlists: StateFlow<List<Playlist>?> by lazy { dao.playlists().stateIn(App.scope, SharingStarted.Eagerly, null) }
    val listSongs: StateFlow<List<PlaylistSong>?> by lazy { dao.allSongs().stateIn(App.scope, SharingStarted.Eagerly, null) }

    /** Todas tus canciones, descargadas o solo guardadas en alguna lista, sin repetidos. null = todavía cargando. */
    val library: StateFlow<List<LibSong>?> by lazy {
        combine(music, listSongs) { m, l -> if (m == null || l == null) null else buildLibrary(m, l, KeptStore.all()) }
            .flowOn(Dispatchers.Default).stateIn(App.scope, SharingStarted.Eagerly, null)
    }

    val albums: StateFlow<List<Album>?> by lazy {
        combine(library, snapshotFlow { App.settings.singlesAsAlbums }) { lib, singles -> lib?.let { buildAlbums(it, singles) } }
            .flowOn(Dispatchers.Default).stateIn(App.scope, SharingStarted.Eagerly, null)
    }

    val artists: StateFlow<List<ArtistItem>?> by lazy {
        library.map { it?.let { l -> buildArtists(l) } }.flowOn(Dispatchers.Default).stateIn(App.scope, SharingStarted.Eagerly, null)
    }

    /** playlistId -> canciones en el orden de la lista (descargadas o no) */
    val playlistSongs: StateFlow<Map<Long, List<PlaylistSong>>> by lazy {
        listSongs.map { l -> (l ?: emptyList()).groupBy { it.playlistId } }.flowOn(Dispatchers.Default).stateIn(App.scope, SharingStarted.Eagerly, emptyMap())
    }

    /** videoId -> archivo descargado (para reproducir local en vez de gastar datos) */
    val trackByVid: StateFlow<Map<String, Track>> by lazy {
        music.map { m -> (m ?: emptyList()).associateBy { trackKey(it) } }
            .flowOn(Dispatchers.Default).stateIn(App.scope, SharingStarted.Eagerly, emptyMap())
    }

    /** Canciones marcadas como "importadas de otro lado" (la marca chiquita en las filas). Las de carpeta además empiezan con "loc_". */
    val importedIds: StateFlow<Set<String>> by lazy {
        dao.marksFlow().map { l -> l.map { it.videoId }.toSet() }.flowOn(Dispatchers.Default).stateIn(App.scope, SharingStarted.Eagerly, emptySet())
    }

    val likedIds: StateFlow<Set<String>> by lazy {
        playlistSongs.map { m -> m[FAV_ID]?.map { it.videoId }?.toSet() ?: emptySet() }
            .stateIn(App.scope, SharingStarted.Eagerly, emptySet())
    }

    /** videoId -> resumen de reproducciones (cantidad y última vez) */
    val played: StateFlow<Map<String, Played>> by lazy {
        dao.playedAll().map { l -> l.associateBy { it.videoId } }.flowOn(Dispatchers.Default).stateIn(App.scope, SharingStarted.Eagerly, emptyMap())
    }

    val dislikes: StateFlow<List<Dislike>> by lazy { dao.dislikesFlow().stateIn(App.scope, SharingStarted.Eagerly, emptyList()) }
    val dislikedSongs: StateFlow<Set<String>> by lazy {
        dislikes.map { l -> l.filter { it.kind == "song" }.map { it.ref }.toSet() }.stateIn(App.scope, SharingStarted.Eagerly, emptySet())
    }
    val dislikedArtists: StateFlow<Set<String>> by lazy {
        dislikes.map { l -> l.filter { it.kind == "artist" }.map { it.ref }.toSet() }.stateIn(App.scope, SharingStarted.Eagerly, emptySet())
    }

    fun warmUp() { music; playlists; listSongs; library; albums; playlistSongs; trackByVid; likedIds; played; dislikes }
}

/** Posición de scroll y navegación interna que sobreviven al cambio de pestaña. */
object UiState {
    val songs = LazyListState()
    val albums = LazyGridState()
    val artists = LazyListState()
    val playlists = LazyListState()
    val videos = LazyListState()
    val home = LazyListState()
    var albumKey by mutableStateOf<String?>(null)
    var artistKey by mutableStateOf<String?>(null)
    var playlistId by mutableStateOf<Long?>(null)
    var libSection by mutableIntStateOf(App.settings.libStart)
    var searchMode by mutableIntStateOf(0)
    var settingsPage by mutableStateOf("")
    /** Texto del buscador de Ajustes (se conserva al entrar a una página y volver). */
    var settingsQuery by mutableStateOf("")
    /** Título del ajuste que hay que resaltar al abrir una página desde el buscador. */
    var settingsFocus by mutableStateOf("")
    /** Si un álbum se abrió desde la pantalla de un artista, al volver se regresa a ese artista. */
    var returnArtist by mutableStateOf<String?>(null)
}

/** Pedidos de navegación entre pestañas (por ejemplo: tocar el artista en el reproductor abre su pantalla). */
object Nav {
    /** Clave de la pestaña a la que hay que ir (la consume AppRoot). */
    var request by mutableStateOf<String?>(null)

    private fun classic() = App.settings.navStyle == "classic"

    fun goTo(tabKey: String) { request = tabKey }

    fun openAlbum(key: String) {
        UiState.returnArtist = null
        UiState.artistKey = null; UiState.playlistId = null
        UiState.albumKey = key
        if (classic()) { UiState.libSection = 1; goTo("library") } else goTo("albums")
    }

    /** Abre un álbum desde un artista: el botón Volver regresa al artista (ver [backFromAlbum]). */
    fun openAlbumFromArtist(browseId: String, artistKey: String) {
        openRemoteAlbum(browseId)
        UiState.returnArtist = artistKey
    }

    /** Cierra la pantalla de un álbum; si venía de un artista, vuelve a él. */
    fun backFromAlbum() {
        UiState.albumKey = null
        val r = UiState.returnArtist
        UiState.returnArtist = null
        if (r != null) openArtist(r)
    }

    /** Un álbum de YouTube Music que todavía no está en tu biblioteca (se ve completo para escuchar o descargar). */
    fun openRemoteAlbum(browseId: String) = openAlbum("yt:$browseId")

    /** Un artista de YouTube Music (con o sin canciones tuyas). La clave lleva el id y el nombre: "ya:<id>:<nombre>". */
    fun openRemoteArtist(name: String, browseId: String) = openArtist("ya:$browseId:$name")

    fun openArtist(key: String) {
        UiState.albumKey = null; UiState.playlistId = null
        UiState.artistKey = key
        if (classic()) { UiState.libSection = 2; goTo("library") } else goTo("artists")
    }

    fun openList(id: Long) {
        UiState.albumKey = null; UiState.artistKey = null
        UiState.playlistId = id
        if (classic()) { UiState.libSection = 0; goTo("library") } else goTo("lists")
    }
}
