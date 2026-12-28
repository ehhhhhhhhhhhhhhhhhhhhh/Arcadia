package com.bibliotecayt.ui

import androidx.activity.compose.BackHandler
import com.bibliotecayt.data.opensDownloadedList
import com.bibliotecayt.data.offlineStartKey
import com.bibliotecayt.data.Connectivity
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.expandVertically
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bibliotecayt.App
import com.bibliotecayt.Shared
import com.bibliotecayt.data.*
import com.bibliotecayt.download.DownloadManager
import com.bibliotecayt.player.PlayerController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

enum class NavTab(val key: String, val label: String, val icon: ImageVector) {
    HOME("home", "Recomendaciones", Icons.Default.Explore),
    SEARCH("search", "Buscar", Icons.Default.Search),
    LIBRARY("library", "Biblioteca", Icons.Default.LibraryMusic),
    ALBUMS("albums", "Álbumes", Icons.Default.Album),
    ARTISTS("artists", "Artistas", Icons.Default.Person),
    LISTS("lists", "Listas de reproducción", Icons.Default.QueueMusic),
    VIDEOS("videos", "Videos", Icons.Default.VideoLibrary),
    PLAYER("player", "Reproductor", Icons.Default.PlayCircle),
    DOWNLOADS("downloads", "Descargas", Icons.Default.Download),
    CONFIG("config", "Ajustes", Icons.Default.Settings)
}

/** Pestañas que en el menú tradicional viven adentro de "Biblioteca". */
private val classicHidden = setOf(NavTab.ALBUMS, NavTab.ARTISTS, NavTab.LISTS, NavTab.VIDEOS)

/** Las que no se pueden ocultar. */
fun alwaysVisible(t: NavTab) = t == NavTab.LIBRARY || t == NavTab.CONFIG || t == NavTab.PLAYER

fun orderedTabs(s: AppSettings): List<NavTab> {
    val all = NavTab.values().toList()
    val ordered = s.tabOrder.split(",").mapNotNull { k -> all.firstOrNull { it.key == k } }.distinct()
    return ordered + all.filter { it !in ordered }
}

fun visibleTabs(s: AppSettings): List<NavTab> {
    val hidden = s.hiddenTabs.split(",").toSet()
    val classic = s.navStyle == "classic"
    return orderedTabs(s).filter { (it !in classicHidden || !classic) && (alwaysVisible(it) || it.key !in hidden) && !(it == NavTab.PLAYER && s.playerMode == "overlay") }
}

/** Tocar la pestaña en la que ya estás: sale del detalle / vuelve atrás / sube al principio. */
private suspend fun reselect(t: NavTab) {
    withTimeoutOrNull(800) {
        when (t) {
            NavTab.HOME -> UiState.home.animateScrollToItem(0)
            NavTab.SEARCH -> when {
                UiState.searchMode == 1 && BrowserState.canBack -> BrowserState.back()
                UiState.searchMode == 1 -> UiState.searchMode = 0
                SearchState.results.isNotEmpty() || SearchState.albums.isNotEmpty() || SearchState.artists.isNotEmpty() -> {
                    SearchState.results = emptyList(); SearchState.albums = emptyList(); SearchState.artists = emptyList()
                }
            }
            NavTab.LIBRARY -> if (App.settings.navStyle == "classic") {
                when (UiState.libSection) {
                    0 -> if (UiState.playlistId != null) UiState.playlistId = null else UiState.playlists.animateScrollToItem(0)
                    1 -> if (UiState.albumKey != null) Nav.backFromAlbum() else UiState.albums.animateScrollToItem(0)
                    2 -> if (UiState.artistKey != null) UiState.artistKey = null else UiState.artists.animateScrollToItem(0)
                    3 -> UiState.songs.animateScrollToItem(0)
                    else -> UiState.videos.animateScrollToItem(0)
                }
            } else UiState.songs.animateScrollToItem(0)
            NavTab.ALBUMS -> if (UiState.albumKey != null) Nav.backFromAlbum() else UiState.albums.animateScrollToItem(0)
            NavTab.ARTISTS -> if (UiState.artistKey != null) UiState.artistKey = null else UiState.artists.animateScrollToItem(0)
            NavTab.LISTS -> if (UiState.playlistId != null) UiState.playlistId = null else UiState.playlists.animateScrollToItem(0)
            NavTab.VIDEOS -> UiState.videos.animateScrollToItem(0)
            NavTab.PLAYER, NavTab.DOWNLOADS -> Unit
            NavTab.CONFIG -> UiState.settingsPage = ""
        }
        Unit
    }
}

/** Nombre que se muestra de una pestaña: el que eligió el usuario o el original. */
fun NavTab.title(names: Map<String, String> = parseTabNames(App.settings.tabNames)): String = tabLabel(key, label, names)

/**
 * Barra inferior. Hay tres diseños (Ajustes > Navegación):
 *  - compact: todas las pestañas siempre a la vista, repartidas parejo, sin desplazar;
 *  - classic: el diseño de siempre, con un indicador discreto;
 *  - modern: barra flotante redondeada donde la pestaña activa se expande con su nombre.
 * Cualquiera de los tres usa la MISMA pestaña marcada ([current]); ninguno guarda estado propio.
 */
@Composable
private fun TabBar(tabs: List<NavTab>, current: NavTab, onSelect: (NavTab) -> Unit) {
    val names = remember(App.settings.tabNames) { parseTabNames(App.settings.tabNames) }
    when (NavDesign.valid(App.settings.navDesign)) {
        NavDesign.COMPACT -> CompactBar(tabs, current, names, onSelect)
        NavDesign.MODERN -> ModernBar(tabs, current, names, onSelect)
        else -> ClassicBar(tabs, current, names, onSelect)
    }
}

@Composable
private fun CompactBar(tabs: List<NavTab>, current: NavTab, names: Map<String, String>, onSelect: (NavTab) -> Unit) {
    val s = App.settings
    val primary = MaterialTheme.colorScheme.primary
    val dim = MaterialTheme.colorScheme.onSurfaceVariant
    Surface(tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.navigationBarsPadding()) {
            val fits = compactFits(maxWidth.value.toInt(), tabs.size)
            val iconSize = if (fits) 24.dp else 20.dp
            val labels = s.navLabels == "always" && tabs.size <= 6
            Row(Modifier.fillMaxWidth().height(if (labels) 56.dp else 48.dp)) {
                tabs.forEach { t ->
                    val sel = current == t
                    Column(
                        Modifier.weight(1f).fillMaxHeight().clickable(onClickLabel = v(t.title(names))) { onSelect(t) },
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
                    ) {
                        // indicador discreto: una rayita arriba del ícono activo
                        Box(Modifier.height(2.dp).width(if (sel) 20.dp else 0.dp).clip(RoundedCornerShape(1.dp)).background(primary))
                        Icon(t.icon, v(t.title(names)), Modifier.padding(top = 4.dp).size(iconSize), tint = if (sel) primary else dim)
                        if (labels) Text(v(t.title(names)), maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 10.sp, lineHeight = 12.sp,
                            color = if (sel) primary else dim)
                    }
                }
            }
        }
    }
}

@Composable
private fun ClassicBar(tabs: List<NavTab>, current: NavTab, names: Map<String, String>, onSelect: (NavTab) -> Unit) {
    val s = App.settings
    val soft = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)       // indicador discreto
    if (tabs.size <= 5) {
        NavigationBar {
            tabs.forEach { t ->
                val lbl: (@Composable () -> Unit)? = if (s.navLabels == "never") null else ({ Text(v(t.title(names)), maxLines = 1, overflow = TextOverflow.Ellipsis) })
                NavigationBarItem(
                    selected = current == t, onClick = { onSelect(t) },
                    icon = { Icon(t.icon, v(t.title(names))) }, label = lbl, alwaysShowLabel = s.navLabels == "always",
                    colors = NavigationBarItemDefaults.colors(
                        indicatorColor = soft, selectedIconColor = MaterialTheme.colorScheme.primary, selectedTextColor = MaterialTheme.colorScheme.primary)
                )
            }
        }
        return
    }
    val scroll = remember { ScrollState(0) }            // no se guarda: la barra no reaparece desplazada
    BringSelectedIntoView(scroll, tabs.indexOf(current), 70)
    Surface(tonalElevation = 3.dp, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.navigationBarsPadding().horizontalScroll(scroll).padding(horizontal = 4.dp, vertical = 6.dp)) {
            tabs.forEach { t ->
                val sel = current == t
                val showLabel = s.navLabels == "always" || (s.navLabels == "selected" && sel)
                Column(
                    Modifier.width(if (showLabel) 84.dp else 60.dp).clip(RoundedCornerShape(16.dp)).clickable { onSelect(t) }.padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        Modifier.clip(RoundedCornerShape(16.dp)).background(if (sel) soft else Color.Transparent)
                            .padding(horizontal = 18.dp, vertical = 4.dp)
                    ) { Icon(t.icon, v(t.title(names)), tint = if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant) }
                    if (showLabel) Text(v(t.title(names)), maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.labelSmall, color = if (sel) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/** Lleva la barra hasta la pestaña activa (sin recordar el desplazamiento anterior). [itemDp] = ancho aproximado de cada pestaña. */
@Composable
private fun BringSelectedIntoView(scroll: ScrollState, index: Int, itemDp: Int) {
    val px = with(androidx.compose.ui.platform.LocalDensity.current) { itemDp.dp.toPx() }
    LaunchedEffect(index) { if (index >= 0) scroll.animateScrollTo(((index - 1) * px).toInt().coerceAtLeast(0)) }
}

@Composable
private fun ModernBar(tabs: List<NavTab>, current: NavTab, names: Map<String, String>, onSelect: (NavTab) -> Unit) {
    val primary = MaterialTheme.colorScheme.primary
    val ms = animMs(220)
    val barScroll = remember { ScrollState(0) }         // no se guarda: la barra no reaparece desplazada
    BringSelectedIntoView(barScroll, tabs.indexOf(current), 52)
    Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
        Surface(
            shape = RoundedCornerShape(28.dp), tonalElevation = 6.dp, shadowElevation = 6.dp,
            color = MaterialTheme.colorScheme.surfaceColorAtElevation(6.dp)
        ) {
            Row(Modifier.horizontalScroll(barScroll).padding(horizontal = 6.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                tabs.forEach { t ->
                    val sel = current == t
                    Row(
                        Modifier.clip(RoundedCornerShape(22.dp))
                            .background(if (sel) primary.copy(alpha = 0.16f) else Color.Transparent)
                            .clickable { onSelect(t) }
                            .animateContentSize(tween(ms))
                            .padding(horizontal = if (sel) 14.dp else 11.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(t.icon, v(t.title(names)), Modifier.size(22.dp), tint = if (sel) primary else MaterialTheme.colorScheme.onSurfaceVariant)
                        if (sel) Text(v(t.title(names)), Modifier.padding(start = 8.dp), maxLines = 1, softWrap = false,
                            style = MaterialTheme.typography.labelLarge, color = primary)
                    }
                }
            }
        }
    }
}

/** Reproductor como pantalla superpuesta: se abre sobre lo que estés viendo y al cerrarlo la música sigue. */
object PlayerUi { var open by mutableStateOf(false) }

/** Abre el reproductor según el ajuste (pestaña o superpuesto). */
fun openPlayer() { if (App.settings.playerMode == "tab") Nav.goTo("player") else PlayerUi.open = true }

@Composable
private fun BoxScope.PlayerOverlay() {
    if (App.settings.playerMode == "tab") { if (PlayerUi.open) PlayerUi.open = false; return }
    BackHandler(enabled = PlayerUi.open) { PlayerUi.open = false }
    val heightPx = with(LocalDensity.current) { LocalConfiguration.current.screenHeightDp.dp.toPx() }
    val dragY = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    // al volver a abrirlo siempre empieza en su sitio
    LaunchedEffect(PlayerUi.open) { if (PlayerUi.open) dragY.snapTo(0f) }
    // arrastrar hacia abajo cierra el reproductor; si se suelta antes del umbral, vuelve con un resorte
    val dragMod = Modifier.pointerInput(heightPx) {
        detectVerticalDragGestures(
            onDragEnd = {
                scope.launch {
                    if (dragY.value > heightPx * 0.18f) PlayerUi.open = false
                    else dragY.animateTo(0f, spring(dampingRatio = 0.8f, stiffness = 400f))
                }
            },
            onDragCancel = { scope.launch { dragY.animateTo(0f, spring(dampingRatio = 0.8f, stiffness = 400f)) } },
            onVerticalDrag = { change, delta ->
                change.consume()
                scope.launch { dragY.snapTo((dragY.value + delta).coerceAtLeast(0f)) }
            }
        )
    }
    AnimatedVisibility(
        PlayerUi.open, Modifier.fillMaxSize(),
        enter = slideInVertically(tween(animMs(340), easing = FastOutSlowInEasing)) { it } + fadeIn(tween(animMs(200))),
        exit = slideOutVertically(tween(animMs(260), easing = FastOutLinearInEasing)) { it } + fadeOut(tween(animMs(200)))
    ) {
        Box(
            Modifier.fillMaxSize()
                .graphicsLayer {
                    translationY = dragY.value
                    alpha = 1f - (dragY.value / heightPx).coerceIn(0f, 1f) * 0.6f
                }
                .background(MaterialTheme.colorScheme.background)
                // que los toques no lleguen a la pantalla de abajo
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
        ) {
            PlayerTab(onClose = { PlayerUi.open = false }, dragModifier = dragMod)
        }
    }
}

@Composable
fun AppRoot() {
    val s = App.settings
    val tabs = visibleTabs(s)
    val keys = tabs.map { it.key }
    val keysNow by rememberUpdatedState(keys)

    // UNA sola fuente de verdad: la CLAVE de la pestaña pedida. Todo lo demás (índice, página, indicador) se deriva de ella.
    var wanted by rememberSaveable { mutableStateOf(startKeyFor(s.startMode, s.startTab, s.lastTab)) }
    val currentKey = resolveTabKey(keys, wanted, s.startTab)
    val index = tabIndexOf(keys, currentKey)
    val current = tabs[index]

    var video by remember { mutableStateOf<Track?>(null) }
    val sheetUrl = Shared.url
    val scope = rememberCoroutineScope()
    val active by DownloadManager.activeIds.collectAsState()

    val pager = rememberPagerState(initialPage = index) { tabs.size }

    // El reproductor se conecta después de mostrar la UI (arranque más rápido)
    val appCtx = LocalContext.current.applicationContext
    LaunchedEffect(Unit) {
        // La caché de audio (abre una base de datos y recorre la carpeta) se prepara en segundo plano: el servicio la usa en el hilo
        // principal apenas arranca, y si todavía no estaba lista el primer toque a una canción se demoraba.
        launch(Dispatchers.IO) { runCatching { com.bibliotecayt.player.MediaCache.cache } }
        delay(500); PlayerController.connect(appCtx)
    }
    LaunchedEffect(Unit) { delay(6000); com.bibliotecayt.data.FroomNotify.check() }       // aviso de resumen listo (una vez por día, sin tareas de fondo)

    // Ir a una pestaña. Lee SIEMPRE la lista actual (keysNow), nunca una copia vieja.
    fun go(t: NavTab, animate: Boolean) {
        val list = keysNow
        val i = list.indexOf(t.key)
        if (i < 0) return
        if (t.key != wanted) Haptics.fire("nav")
        wanted = t.key
        scope.launch {
            val ms = animMs(320)
            if (!animate || ms <= 0) { pager.scrollToPage(i); return@launch }
            // lejos: se salta a la vecina del destino y se anima un solo paso (no se componen todas las del medio)
            val (pre, to) = pagerSteps(pager.currentPage, i)
            if (pre != null) pager.scrollToPage(pre)
            pager.animateScrollToPage(to, animationSpec = tween(ms, easing = FastOutSlowInEasing))
        }
    }

    // Si cambian las pestañas (ocultar, mostrar, reordenar, renombrar en Ajustes) se reubica el pager POR CLAVE y recién
    // después se escucha lo que el usuario desliza. Esta lambda se vuelve a crear con cada lista, así no usa una vieja.
    LaunchedEffect(keys) {
        val i = tabIndexOf(keys, resolveTabKey(keys, wanted, s.startTab))
        if (pager.currentPage != i) pager.scrollToPage(i)
        snapshotFlow { pager.settledPage }.collect { p -> keys.getOrNull(p)?.let { if (it != wanted) { Haptics.fire("nav"); Nav.clearTrail(); wanted = it } } }
    }

    // pedidos de navegación de otras pantallas (tocar el artista, ir al álbum, mini reproductor…)
    val req = Nav.request
    LaunchedEffect(req) {
        if (req != null) {
            // cualquier navegación (ir al artista, al álbum…) cierra el reproductor superpuesto
            if (req != "player" && PlayerUi.open && !Nav.keepPlayer) PlayerUi.open = false
            Nav.keepPlayer = false
            tabs.firstOrNull { it.key == req }?.let { go(it, false) }
            Nav.request = null
        }
    }

    // Si se abre la app SIN conexión y la pantalla de inicio necesita internet, se arranca en las descargadas.
    LaunchedEffect(Unit) {
        val k = offlineStartKey(wanted, keysNow, Connectivity.isOnline)
        if (k != wanted) {
            if (opensDownloadedList(k)) UiState.playlistId = SYS_DOWNLOADED
            tabs.firstOrNull { it.key == k }?.let { go(it, false) }
        }
    }

    val backKey = if (s.startMode == "home") "home" else s.startTab
    BackHandler(enabled = !PlayerUi.open && current.key != backKey && keys.contains(backKey)) {
        tabs.firstOrNull { it.key == backKey }?.let { go(it, false) }
    }
    LaunchedEffect(current.key) { s.lastTab = current.key; Nav.currentTab = current.key }
    var askStart by remember { mutableStateOf(s.startMode == "ask") }

    val swipeOk = s.swipeTabs && !(current == NavTab.SEARCH && UiState.searchMode == 1)

    // el indicador acompaña el deslizamiento: mientras el dedo arrastra marca la pestaña a la que va a caer
    val shown = if (pager.isScrollInProgress) tabs.getOrNull(pager.targetPage) ?: current else current

    val imported by Store.importedIds.collectAsState()
    CompositionLocalProvider(LocalActiveIds provides active, LocalImported provides imported) {
        Box(Modifier.fillMaxSize()) {
            Scaffold(bottomBar = {
                Column {
                    if (PlayerController.hasItem && current != NavTab.PLAYER) MiniPlayer { openPlayer() }
                    TabBar(tabs, shown) { t ->
                        if (current == t) { if (s.tabTapReset) { Nav.clearTrail(); scope.launch { reselect(t) } } } else { Nav.clearTrail(); go(t, true) }
                    }
                }
            }) { pad ->
                Column(Modifier.padding(pad).fillMaxSize()) {
                  OfflineBanner(showButton = !(current == NavTab.LISTS && UiState.playlistId == SYS_DOWNLOADED)) { openDownloaded() }
                  Box(Modifier.weight(1f).fillMaxWidth()) {
                    HorizontalPager(pager, Modifier.fillMaxSize(), userScrollEnabled = swipeOk, key = { tabs.getOrNull(it)?.key ?: it }) { page ->
                        when (tabs.getOrNull(page)) {
                            NavTab.HOME -> HomeScreen()
                            NavTab.SEARCH -> SearchScreen()
                            NavTab.LIBRARY -> if (s.navStyle == "classic") LibraryScreen { video = it } else SongsTab()
                            NavTab.ALBUMS -> AlbumsTab()
                            NavTab.ARTISTS -> ArtistsTab()
                            NavTab.LISTS -> ListsTab()
                            NavTab.VIDEOS -> VideosTab { video = it }
                            NavTab.PLAYER -> PlayerTab()
                            NavTab.DOWNLOADS -> DownloadsScreen { Shared.url = it }
                            NavTab.CONFIG -> SettingsScreen()
                            null -> Unit
                        }
                    }
                  }
                }
            }

            video?.let { VideoPlayerScreen(it) { video = null } }
            PlayerOverlay()
            DeleteFileHost()
            UndoHost()
            FeedbackHost()
            UpdateHost()
            OnboardingHost()
            if (askStart) AlertDialog(
                onDismissRequest = { s.startMode = "tab"; askStart = false },
                title = { Text("¿Con qué pantalla querés abrir la app?") },
                text = { Text("Lo podés cambiar después en Ajustes → Navegación.") },
                confirmButton = {
                    Column(horizontalAlignment = Alignment.End) {
                        TextButton(onClick = { s.startMode = "home"; askStart = false }) { Text("Inicio") }
                        TextButton(onClick = { s.startMode = "last"; askStart = false }) { Text("La última que use") }
                        TextButton(onClick = { s.startMode = "tab"; askStart = false }) { Text("Siempre la misma (${s.startTab})") }
                    }
                }
            )
            LaunchedEffect(Unit) { Library.cleanTrash() }
            // Permiso de notificaciones: recién cuando algo empieza a sonar (y no mientras se muestra el asistente)
            LaunchedEffect(PlayerController.isPlaying, OnboardingUi.open) {
                if (PlayerController.isPlaying && !OnboardingUi.open) com.bibliotecayt.MainActivity.instance?.askNotificationsOnce()
            }
            // Actualizaciones: comprobar lo pendiente (sin red) y consultar GitHub en segundo plano, sin frenar el arranque
            LaunchedEffect(Unit) {
                com.bibliotecayt.download.AppUpdater.onLaunch()
                if (s.appUpdateAuto) { kotlinx.coroutines.delay(6_000); com.bibliotecayt.download.AppUpdater.check(force = false) }
            }
            val likesReady by Store.playlistSongs.collectAsState()
            LaunchedEffect(likesReady.isNotEmpty()) { if (likesReady.isNotEmpty()) SavedAlbums.migrateOnce() }
            if (sheetUrl != null) key(sheetUrl) { DownloadSheet(sheetUrl) { Shared.url = null } }
            com.bibliotecayt.data.FroomNav.pending?.let { id -> key(id) { FroomDialog(com.bibliotecayt.data.FroomPeriod.of(id)) { com.bibliotecayt.data.FroomNav.pending = null } } }
        }
    }
}
