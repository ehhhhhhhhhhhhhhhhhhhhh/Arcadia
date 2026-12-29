package com.bibliotecayt.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.documentfile.provider.DocumentFile
import coil.imageLoader
import com.bibliotecayt.App
import com.bibliotecayt.download.AppUpdater
import com.bibliotecayt.download.UpdateUi
import com.bibliotecayt.data.*
import com.bibliotecayt.widget.LyricsWidgets
import com.bibliotecayt.widget.PlayerWidgets
import com.bibliotecayt.data.Egg
import kotlinx.coroutines.Job
import com.bibliotecayt.player.MediaCache
import com.bibliotecayt.player.PlaybackService
import com.yausername.youtubedl_android.YoutubeDL
import com.bibliotecayt.download.YtDlpUpdater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

// ---------------- piezas reutilizables (livianas) ----------------
/** Trae a la vista y resalta unos segundos el ajuste al que se llegó desde el buscador de Ajustes. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Modifier.settingFocus(title: String): Modifier {
    val focused = UiState.settingsFocus == title
    val req = remember { BringIntoViewRequester() }
    LaunchedEffect(focused) {
        if (focused) {
            delay(300)
            runCatching { req.bringIntoView() }
            delay(2600)
            if (UiState.settingsFocus == title) UiState.settingsFocus = ""
        }
    }
    val bg = if (focused) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f) else Color.Transparent
    return this.bringIntoViewRequester(req).background(bg)
}

@Composable
fun SRow(title: String, summary: String? = null, icon: ImageVector? = null, onClick: (() -> Unit)? = null, trailing: (@Composable () -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().settingFocus(title).then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) { Icon(icon, null, tint = MaterialTheme.colorScheme.primary); Spacer(Modifier.width(16.dp)) }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (summary != null) Text(summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        trailing?.invoke()
    }
}

@Composable
fun SToggle(title: String, summary: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    SRow(title, summary, onClick = { onChange(!checked) }, trailing = { Switch(checked = checked, onCheckedChange = null) })
}

/** Toca la fila → lista de opciones (más liviano y claro que chips). */
@Composable
fun <T> SChoice(title: String, options: List<Pair<String, T>>, value: T, hint: String? = null, onSelect: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val current = options.firstOrNull { it.second == value }?.first ?: ""
    SRow(title, if (hint.isNullOrBlank()) current else "$hint\n$current", onClick = { open = true })
    if (open) AlertDialog(
        onDismissRequest = { open = false }, title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                options.forEach { (label, v) ->
                    Row(Modifier.fillMaxWidth().clickable { onSelect(v); open = false }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = v == value, onClick = null)
                        Spacer(Modifier.width(12.dp)); Text(label)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { open = false }) { Text("Cerrar") } }
    )
}

@Composable
fun SSlider(title: String, value: Int, range: IntRange, suffix: String, onDone: (Int) -> Unit) {
    var v by remember(value) { mutableFloatStateOf(value.toFloat()) }
    Column(Modifier.fillMaxWidth().settingFocus(title).padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text("$title: ${v.toInt()}$suffix", style = MaterialTheme.typography.bodyLarge)
        Slider(v, { v = it }, valueRange = range.first.toFloat()..range.last.toFloat(), onValueChangeFinished = { onDone(v.toInt()) })
    }
}

@Composable
fun Note(text: String) {
    Text(text, Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
fun Page(title: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver") }
            Text(title, style = MaterialTheme.typography.titleLarge)
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 24.dp), content = content)
    }
}

// ---------------- pantalla principal de ajustes ----------------
private val PAGE_ICONS: Map<String, ImageVector> = mapOf(
    "look" to Icons.Default.Palette, "nav" to Icons.Default.Tab,
    "gestures" to Icons.Default.Vibration, "names" to Icons.Default.Edit, "froom" to Icons.Default.AutoAwesome,
    "lib" to Icons.Default.LibraryMusic, "albums" to Icons.Default.Album, "artists" to Icons.Default.Radio,
    "songs" to Icons.Default.MusicNote, "lists" to Icons.Default.QueueMusic, "likes" to Icons.Default.Favorite,
    "meta" to Icons.Default.Edit, "lyrics" to Icons.Default.Lyrics, "player" to Icons.Default.PlayCircle,
    "queue" to Icons.Default.QueueMusic, "stream" to Icons.Default.Cloud, "reco" to Icons.Default.AutoAwesome,
    "power" to Icons.Default.BatteryChargingFull, "dl" to Icons.Default.Download, "bg" to Icons.Default.Notifications,
    "widgets" to Icons.Default.Widgets, "privacy" to Icons.Default.Lock, "maint" to Icons.Default.Build
)

/** Tareas largas (letras, datos faltantes): siguen aunque salgas de la pantalla. */
private object BgJobs {
    var lyrics by mutableStateOf("")
    var meta by mutableStateOf("")
    var lyricsJob: Job? = null
    var metaJob: Job? = null
    var albums by mutableStateOf("")
    var albumsJob: Job? = null
}

@Composable
fun SettingsScreen() {
    val page = UiState.settingsPage
    BackHandler(enabled = page.isNotEmpty() && !PlayerUi.open) { UiState.settingsPage = "" }
    if (page.isEmpty()) {
        SettingsHome()
    } else {
        Page(settingsPageTitle(page), { UiState.settingsPage = "" }) {
            when (page) {
                "look" -> LookPage()
                "nav" -> NavPage()
                "gestures" -> GesturesPage()
                "names" -> NamesPage()
                "lib" -> LibPage()
                "albums" -> AlbumsPage()
                "artists" -> ArtistsPage()
                "songs" -> SongsPage()
                "lists" -> ListsPage()
                "likes" -> LikesPage()
                "player" -> PlayerPage()
                "lyrics" -> LyricsPage()
                "meta" -> MetaPage()
                "widgets" -> WidgetsPage()
                "queue" -> QueuePage()
                "dl" -> DownloadPage()
                "stream" -> StreamPage()
                "reco" -> RecoPage()
                "power" -> PowerPage()
                "privacy" -> PrivacyPage()
                "froom" -> FroomPage()
                "bg" -> BackgroundPage()
                else -> MaintPage()
            }
            ResetPageButton(page)
        }
    }
}

/** Al final de cada categoría: vuelve todos sus ajustes a los valores de fábrica (con confirmación; no toca tus datos). */
@Composable
private fun ResetPageButton(page: String) {
    val keys = SettingsPageKeys.MAP[page] ?: return
    var ask by remember(page) { mutableStateOf(false) }
    OutlinedButton(onClick = { ask = true }, Modifier.fillMaxWidth().padding(16.dp)) { Text("Restablecer esta categoría") }
    if (ask) AlertDialog(
        onDismissRequest = { ask = false },
        title = { Text("¿Restablecer esta categoría?") },
        text = { Text("Los ajustes de esta pantalla vuelven a sus valores de fábrica. Tus canciones, listas, descargas y favoritos no se tocan.") },
        confirmButton = { TextButton(onClick = { Pref.resetKeys(keys); ask = false; toast("Categoría restablecida") }) { Text("Restablecer") } },
        dismissButton = { TextButton(onClick = { ask = false }) { Text("Cancelar") } }
    )
}

/** Abre la página de un ajuste encontrado y lo resalta. */
private fun openSetting(e: SettingEntry) {
    UiState.settingsFocus = e.title
    UiState.settingsPage = e.page
}

@Composable
private fun SettingsHome() {
    val q = UiState.settingsQuery
    val focus = LocalFocusManager.current
    val hits = remember(q) { if (q.isBlank()) emptyList() else searchSettings(q, 15) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Text("Ajustes", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(16.dp))
        OutlinedTextField(
            value = q, onValueChange = { UiState.settingsQuery = it.take(60) }, singleLine = true,
            placeholder = { Text("Buscar un ajuste: portada, batería, wifi…") },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            trailingIcon = { if (q.isNotEmpty()) IconButton(onClick = { UiState.settingsQuery = "" }) { Icon(Icons.Default.Close, "Borrar búsqueda") } },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
        )
        if (q.isNotBlank()) {
            if (hits.isEmpty()) {
                Note("No encontré ningún ajuste parecido a \"${q.trim()}\". Probá con otra palabra (por ejemplo: tema, descargas, letras, batería) o mirá las categorías.")
                Spacer(Modifier.height(8.dp))
            } else {
                SectionTitle("${hits.size} ${if (hits.size == 1) "resultado" else "resultados"}")
                hits.forEach { h ->
                    val e = h.entry
                    Row(
                        Modifier.fillMaxWidth().clickable { focus.clearFocus(); openSetting(e) }.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(PAGE_ICONS[e.page] ?: Icons.Default.Settings, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(16.dp))
                        Column(Modifier.weight(1f)) {
                            Text(e.title, style = MaterialTheme.typography.bodyLarge)
                            Text(settingLocation(e), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                            if (e.summary.isNotBlank()) Text(e.summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        } else {
            SettingsGroups.order.forEach { g ->
                val pages = SETTINGS_PAGES.filter { it.group == g }
                if (pages.isNotEmpty()) {
                    SectionTitle(g)
                    pages.forEach { p -> SRow(p.title, p.summary, PAGE_ICONS[p.key] ?: Icons.Default.Settings, onClick = { UiState.settingsPage = p.key }) }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

// ---------------- páginas ----------------
@Composable
private fun LookPage() {
    val s = App.settings
    SectionTitle("Colores y texto")
    SChoice("Tema", listOf("Seguir al sistema" to "system", "Claro" to "light", "Oscuro" to "dark", "Negro AMOLED" to "amoled"), s.themeMode) { s.themeMode = it }
    SChoice("Color", listOf("Arcadia (violeta y coral)" to "arcadia", "Del sistema" to "dynamic", "Durazno" to "peach", "Rojo" to "red", "Naranja" to "orange", "Verde" to "green", "Turquesa" to "teal",
        "Azul" to "blue", "Violeta" to "purple", "Rosa" to "pink"), s.accent) { s.accent = it }
    SSlider("Tamaño de texto", s.fontScale, 80..130, "%") { s.fontScale = it }
    SChoice("Esquinas de las portadas", listOf("Rectas" to 0, "Suaves" to 8, "Redondeadas" to 16, "Muy redondeadas" to 28), s.cornerRadius) { s.cornerRadius = it }
    SChoice("Densidad de las listas", listOf("Compacta" to "compact", "Normal" to "normal", "Cómoda" to "comfy"), s.density) { s.density = it }
}

@Composable
private fun NavPage() {
    val s = App.settings
    fun move(from: Int, to: Int) {
        val l = orderedTabs(s).map { it.key }.toMutableList()
        l.add(to, l.removeAt(from))
        s.tabOrder = l.joinToString(",")
    }
    fun setVisible(key: String, on: Boolean) {
        val h = s.hiddenTabs.split(",").filter { it.isNotBlank() }.toMutableSet()
        if (on) h.remove(key) else h.add(key)
        s.hiddenTabs = h.joinToString(",")
    }
    var renaming by remember { mutableStateOf<NavTab?>(null) }
    val names = parseTabNames(s.tabNames)
    SectionTitle("Diseño de la barra inferior")
    SChoice("Diseño", listOf("Compacta: todas las pestañas a la vista" to NavDesign.COMPACT, "Actual (indicador discreto)" to NavDesign.CLASSIC,
        "Moderna: barra flotante" to NavDesign.MODERN), NavDesign.valid(s.navDesign)) { s.navDesign = it }
    SChoice("Velocidad de las animaciones", listOf("Sin animaciones" to 0, "Muy rápidas" to 50, "Rápidas" to 70, "Normales" to 100, "Lentas" to 140), s.animScale) { s.animScale = it }
    SToggle("Animación al marcar ❤️ y agregar a la cola", "Un rebote breve de confirmación", s.feedbackAnim) { s.feedbackAnim = it }
    SToggle("Animación de entrada", "El logo se enciende y se acerca un instante al abrir la app. La app carga igual de rápido debajo", s.splashAnim) { s.splashAnim = it }
    Note("Las animaciones también se acortan solas en los modos Ultra rendimiento y Ahorro de datos y batería.")
    SectionTitle("Estilo del menú")
    SChoice("Menú", listOf("Una pestaña por sección (Álbumes, Artistas, Listas…)" to "tabs", "Tradicional: una sola pestaña Biblioteca" to "classic"), s.navStyle) { s.navStyle = it }
    Note("En el menú tradicional Álbumes, Artistas, Listas de reproducción, Canciones y Videos van adentro de la pestaña Biblioteca.")
    SToggle("Deslizar para cambiar de pestaña", "Con el dedo hacia los costados, como en Spotify", s.swipeTabs) { s.swipeTabs = it }
    SectionTitle("Pestañas (ordenar y ocultar)")
    val order = orderedTabs(s).filter { !(s.navStyle == "classic" && it in listOf(NavTab.ALBUMS, NavTab.ARTISTS, NavTab.LISTS, NavTab.VIDEOS)) }
    val allOrder = orderedTabs(s)
    val hidden = s.hiddenTabs.split(",").toSet()
    order.forEachIndexed { i, t ->
        val locked = alwaysVisible(t)
        val gi = allOrder.indexOf(t)
        SRow(t.title(names), if (names.containsKey(t.key)) "Nombre original: ${t.label}" else null, t.icon, onClick = { renaming = t }, trailing = {
            IconButton(onClick = { val prev = order.getOrNull(i - 1); if (prev != null) move(gi, allOrder.indexOf(prev)) }, enabled = i > 0) { Icon(Icons.Default.KeyboardArrowUp, "Subir") }
            IconButton(onClick = { val next = order.getOrNull(i + 1); if (next != null) move(gi, allOrder.indexOf(next)) }, enabled = i < order.lastIndex) { Icon(Icons.Default.KeyboardArrowDown, "Bajar") }
            Switch(checked = locked || t.key !in hidden, onCheckedChange = { setVisible(t.key, it) }, enabled = !locked)
        })
    }
    Note("Biblioteca, Reproductor y Ajustes siempre están visibles. Tocá el nombre de una pestaña para cambiarlo.")
    renaming?.let { t ->
        var text by remember(t) { mutableStateOf(names[t.key] ?: t.label) }
        AlertDialog(
            onDismissRequest = { renaming = null }, title = { Text("Nombre de la pestaña") },
            text = {
                Column {
                    OutlinedTextField(value = text, onValueChange = { text = it.take(TAB_NAME_MAX) }, singleLine = true, label = { Text("Nombre") })
                    Text("Hasta $TAB_NAME_MAX letras. Dejalo vacío para volver a \"${t.label}\".", Modifier.padding(top = 6.dp),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = { TextButton(onClick = { s.tabNames = encodeTabNames(withTabName(names, t.key, t.label, text)); renaming = null }) { Text("Guardar") } },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text("Cancelar") } }
        )
    }
    SectionTitle("Comodidad")
    SToggle("Tocar la pestaña activa vuelve atrás o sube", "Sale del álbum/lista, vuelve en el navegador o va al principio de la lista", s.tabTapReset) { s.tabTapReset = it }
    SToggle("Al tocar una canción, ir al reproductor", "Si no, sigue en la pantalla donde estás con el mini reproductor abajo", s.openPlayerOnPlay) { s.openPlayerOnPlay = it }
    SChoice("Al abrir la app", listOf("Preguntarme" to "ask", "Una pestaña fija" to "tab", "La última que usé" to "last", "Inicio" to "home"), s.startMode) { s.startMode = it }
    SChoice("Pestaña fija para abrir la app", visibleTabs(s).map { it.title(names) to it.key }, s.startTab) { s.startTab = it }
    SChoice("Reproductor", listOf("Pestaña y pantalla superpuesta" to "both", "Solo pantalla superpuesta" to "overlay", "Solo pestaña" to "tab"), s.playerMode) { s.playerMode = it }
    Note("Superpuesta: al tocar el mini reproductor se abre el reproductor sobre la pantalla actual y al cerrarlo la música sigue sonando.")
    SChoice("Etiquetas de la barra inferior", listOf("Siempre" to "always", "Solo la activa" to "selected", "Ocultas" to "never"), s.navLabels) { s.navLabels = it }
    SChoice("Sección inicial (menú tradicional)", listOf("Listas" to 0, "Álbumes" to 1, "Artistas" to 2, "Canciones" to 3, "Videos" to 4), s.libStart) { s.libStart = it; UiState.libSection = it }
}

@Composable
private fun LibPage() {
    val s = App.settings
    var importing by remember { mutableStateOf(false) }
    SectionTitle("Canciones")
    SChoice("Ordenar por", SortKey.values().map { it.label to it.id }, s.sortKey) { s.sortKey = it }
    SChoice("Dirección", listOf("Ascendente (A → Z, menor a mayor)" to true, "Descendente (Z → A, mayor a menor)" to false), s.sortAsc) { s.sortAsc = it }
    SChoice("Números y símbolos", listOf("Al principio" to "first", "Al final" to "last", "Mezclados con las letras" to "mixed"), s.sortSymbols) { s.sortSymbols = it }
    Note("También podés cambiar el orden desde el botón ⇅ de la pestaña Biblioteca. Qué datos se ven en cada fila: Canciones: filas, datos y menú.")
    SChoice("Al mantener apretada una canción", listOf("Abrir el menú" to "menu", "Empezar a seleccionar" to "select"), s.longPress) { s.longPress = it }
    SectionTitle("Índice A–Z")
    SToggle("Índice A–Z", "Barra para saltar por letra en listas largas ordenadas de A a Z", s.azIndex) { s.azIndex = it }
    SToggle("Barra de desplazamiento rápido", "Manija a la derecha para recorrer listas largas cuando no están ordenadas de A a Z", s.fastScroll) { s.fastScroll = it }
    SChoice("Estilo del índice", listOf("Columna de letras" to "rail", "Rueda (se agranda cerca de la letra)" to "wheel", "Burbuja (sin columna)" to "bubble"), s.azStyle) { s.azStyle = it }
    SToggle("Mostrar el indicador lateral", "Las letras a un costado de la lista", s.azRail) { s.azRail = it }
    SToggle("Mostrar la letra grande al arrastrar", null, s.azLetters) { s.azLetters = it }
    Note("El índice aparece cuando la lista está ordenada de A a Z por texto (título, artista o álbum).")
    SectionTitle("Importar")
    SRow("Importar canciones desde una carpeta", "Usar los archivos donde están (sin copiar) o moverlos a la app", Icons.Default.Folder, onClick = { importing = true })
    if (LocalImport.progress.isNotEmpty()) Note(LocalImport.progress)
    if (importing) ImportFolderFlow { importing = false }
}

@Composable
private fun LikesPage() {
    val s = App.settings
    SectionTitle("Botón ♥")
    SChoice("Al tocar el ♥", listOf("Guardar en Favoritas" to "like", "Elegir playlist" to "pick", "Descargar" to "download", "Descargar con opciones" to "ask"), s.heartAction) { s.heartAction = it }
    SToggle("Descargar automáticamente lo que marco con ♥", "Además de guardarlo en Favoritas", s.autoDownloadLiked) { s.autoDownloadLiked = it }
    SToggle("Botón ♥ en la notificación", "Guardar en Favoritas sin abrir la app", s.notifLike) { s.notifLike = it }
    Note("Mantené apretado el ♥ para elegir en qué playlist guardar la canción.")
    SectionTitle("Descargadas")
    SToggle("Check azul en lo descargado", "En playlists y canciones", s.showDownloadBadge) { s.showDownloadBadge = it }
    SToggle("Tocar el check azul elimina el archivo", "Pide confirmación; la canción sigue en tu biblioteca", s.tapCheckDeletes) { s.tapCheckDeletes = it }
    Note("En cada playlist ves cuántas canciones están descargadas y podés bajar las que faltan.")
}

@Composable
private fun PlayerPage() {
    val s = App.settings
    SectionTitle("Pantalla del reproductor")
    SChoice("Fondo del reproductor", listOf(
        "Suave: el color cambia de a poco" to "smooth", "Instantáneo: cambia de golpe" to "instant",
        "Fijo: siempre el mismo degradado de Arcadia" to "static", "Sin color de portada (color del tema)" to "off"), s.playerBgMode) { s.playerBgMode = it }
    SChoice("Color de fondo", listOf(
        "Mezcla de todos los colores de la portada" to "mix", "El tono que más predomina" to "dominant",
        "Los bordes: cada lado ilumina hacia donde apunta" to "edges"), PlayerBgSource.valid(s.playerBgSource)) { s.playerBgSource = it }
    if (PlayerBgSource.valid(s.playerBgSource) == PlayerBgSource.EDGES && PlayerBg.usesCover(s.playerBgMode)) {
        SSlider("Intensidad del brillo de los bordes", s.playerBgIntensity, 30..100, " %") { s.playerBgIntensity = it }
    }
    SToggle("Fondo animado", "Los colores de la portada se mueven despacio mientras suena. Usa un poco más de batería y se apaga solo en los modos de ahorro", s.playerBgAnim) { s.playerBgAnim = it }
    Note("Los colores se calculan de antemano (al empezar la canción y para la siguiente) y se guardan, así el fondo no parpadea ni vuelve a leer la imagen.")
    SToggle("Botón de salida de audio", "Muestra por dónde suena (Bluetooth, USB, TV) y abre los paneles del sistema para cambiarlo", s.playerOutputBtn) { s.playerOutputBtn = it }
    SToggle("Botón de descarga junto al ♥", "Flecha: bajarla · rueda: bajando · check azul: ya descargada", s.playerDownloadBtn) { s.playerDownloadBtn = it }
    SToggle("Recordar dónde quedé al cerrar la app", "Cola, canción, minuto, repetir y aleatorio", s.resumePlayback) { s.resumePlayback = it }
    SChoice("Tamaño de la carátula", listOf("Pequeña" to "small", "Media" to "medium", "Grande" to "large"), s.playerArt) { s.playerArt = it }
    SChoice("Esquinas de la carátula", listOf("Rectas" to 0, "Suaves" to 12, "Redondeadas" to 24, "Muy redondeadas" to 40), s.playerRadius) { s.playerRadius = it }
    SToggle("Mantener la pantalla encendida", "Solo con el reproductor abierto", s.keepScreenOn) { s.keepScreenOn = it }
    SectionTitle("Entre canciones")
    SChoice("Transición entre canciones", listOf(
        "Normal" to "normal",
        "Sin pausas: pasa a la siguiente apenas termina el último sonido" to "gapless",
        "Fundido: baja el final y sube el comienzo (sin superponerlas)" to "fade"), TransitionMode.valid(s.transition)) { s.transition = it }
    if (TransitionMode.valid(s.transition) == TransitionMode.FADE) SChoice("Duración del fundido", listOf("2 s" to 2, "4 s" to 4, "6 s" to 6, "8 s" to 8), s.fadeSec) { s.fadeSec = it }
    SToggle("Normalizar el volumen", "Parejo entre canciones: baja las fuertes y sube un poco las bajas. Se ajusta en los primeros segundos de cada una", s.normalizeVolume) { s.normalizeVolume = it }
    Note("Solo se toca el final de la canción: la última nota se deja apagar (si queda colgada, se desvanece a los pocos segundos) y el silencio se salta. En el medio de la canción no se recorta nada. No es un crossfade con superposición.")
    SectionTitle("Botones")
    SToggle("Botones de adelantar y retroceder", null, s.seekButtons) { s.seekButtons = it }
    SChoice("Segundos de salto", listOf("5 s" to 5, "10 s" to 10, "15 s" to 15, "30 s" to 30), s.seekSeconds) { s.seekSeconds = it }
    SChoice("Botón anterior: volver al inicio si pasaron", listOf("Siempre pasa a la canción anterior" to 0, "3 segundos" to 3, "5 segundos (como Spotify)" to 5, "10 segundos" to 10), s.prevRestartSec) { s.prevRestartSec = it }
    Note("Si pasaron más segundos que esto, tocar anterior reinicia la canción; tocarlo dos veces seguidas va a la anterior.")
    SectionTitle("Mini reproductor")
    SToggle("Botón siguiente", null, s.miniNext) { s.miniNext = it }
    SToggle("Barra de progreso", "Apagada ahorra batería", s.miniProgress) { s.miniProgress = it }
    Note("La velocidad, el temporizador, la información y la cola están en la pantalla del reproductor. Qué datos van bajo el título: Canciones: filas, datos y menú.")
}

@Composable
private fun QueuePage() {
    val s = App.settings
    SectionTitle("Al pausar")
    SToggle("Bajar el volumen de a poco al pausar", "Un fundido corto en vez de cortar el sonido", s.pauseFade) { s.pauseFade = it }
    SectionTitle("Cola")
    SChoice("Cola infinita", listOf("Siempre" to "all", "Solo al escuchar en la nube" to "cloud", "Desactivada" to "off"), s.infiniteQueue) { s.infiniteQueue = it }
    SChoice("Límite de canciones en la cola", listOf("Sin límite" to 0, "50" to 50, "100" to 100, "200" to 200, "500" to 500), s.queueLimit) { s.queueLimit = it }
    Note("Cuando quedan pocas canciones se agregan temas parecidos. Con límite, se van quitando las ya escuchadas.")
    SToggle("Tocar una canción reproduce toda la lista", "Apagado: suena solo esa canción", s.tapPlaysList) { s.tapPlaysList = it }
    Note("El aleatorio mezcla las canciones que siguen y deja sonando la actual.")
    SectionTitle("Audio")
    SToggle("Pausar al desconectar auriculares", null, s.pauseOnUnplug) { s.pauseOnUnplug = it }
    SToggle("Pausar con llamadas y otras apps", "Respetar el foco de audio de Android", s.audioFocus) { s.audioFocus = it }
    SectionTitle("Si una canción falla")
    SToggle("Pasar a la siguiente si no se puede reproducir", "Apagado: se detiene y te deja elegir", s.autoSkipOnError) { s.autoSkipOnError = it }
    SChoice("Intentos antes de rendirse", listOf("2" to 2, "3" to 3, "4" to 4, "6" to 6), s.retryAttempts) { s.retryAttempts = it }
    Note("Primero se reintenta con el mismo enlace, después con uno nuevo y por último con yt-dlp. Siempre se avisa qué pasó; sin conexión no se gastan intentos.")
}

@Composable
private fun DownloadPage() {
    val s = App.settings
    val ctx = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching { ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
            s.downloadDir = uri.toString()
        }
    }
    val folderName = remember(s.downloadDir) {
        if (s.downloadDir.isBlank()) "Carpeta de la app (se borra al desinstalar)"
        else DocumentFile.fromTreeUri(ctx, Uri.parse(s.downloadDir))?.name ?: "Carpeta elegida"
    }
    SectionTitle("Al descargar")
    SToggle("Mostrar opciones al pegar o compartir un link", "Apagado: descarga directo con la calidad elegida abajo", s.askEachTime) { s.askEachTime = it }
    SChoice("Tipo predeterminado", listOf("Música" to "audio", "Video" to "video"), s.defaultMode) { s.defaultMode = it }
    SToggle("Saltear canciones que ya tengo", null, s.skipDuplicates) { s.skipDuplicates = it }
    SToggle("Descarga rápida", "Baja el audio original directo (usa lo que ya está en la caché) sin pasar por yt-dlp ni convertir: mucho más rápido. No incrusta etiquetas dentro del archivo (título, artista y portada quedan guardados en Arcadia). Con MP3 u Opus se usa el método completo", s.dlFast) { s.dlFast = it }
    SToggle("Revisar el archivo al terminar la descarga", "Comprueba que se pueda reproducir y que tenga la duración esperada", s.dlValidate) { s.dlValidate = it }
    SectionTitle("Calidad y espacio")
    SChoice("Música", listOf("Original · M4A (~4 MB por tema)" to "original", "Ahorro · MP3 96k (~3 MB)" to "saver", "Mínimo · MP3 64k (~2 MB)" to "min"), s.audioQuality) { s.audioQuality = it }
    SChoice("Video (MP4)", listOf("720p (recomendado)" to 720, "480p" to 480, "360p" to 360, "1080p" to 1080, "1440p" to 1440, "2160p" to 2160, "Máxima" to 0), s.videoHeight) { s.videoHeight = it }
    Note("YouTube entrega el audio a ~128 kbps: más kbps no mejoran la calidad, solo ocupan más.")
    SectionTitle("Dónde se guarda")
    SRow("Carpeta de descargas", folderName, Icons.Default.Folder, onClick = { picker.launch(null) })
    if (s.downloadDir.isNotBlank()) SRow("Volver a la carpeta de la app", null, onClick = { s.downloadDir = "" })
    Note("Se ordena en Musica/<Artista>/ y Videos/. Elegí una subcarpeta (por ejemplo Música), no la raíz del almacenamiento.")
    SectionTitle("Red")
    SChoice("Descargas simultáneas", listOf("1" to 1, "2" to 2, "3" to 3), s.parallel) { s.parallel = it }
    SChoice("Límite de velocidad", listOf("Sin límite" to "0", "500 KB/s" to "500K", "1 MB/s" to "1M", "2 MB/s" to "2M"), s.dlLimitRate) { s.dlLimitRate = it }
    SChoice("Reintentos si falla", listOf("2" to 2, "5" to 5, "10" to 10), s.dlRetries, "Reintentos de red dentro de cada intento. Además, una descarga fallida se vuelve a intentar hasta 3 veces (no si el video es privado, borrado o bloqueado).") { s.dlRetries = it }
    SToggle("Esperas progresivas entre reintentos", "Espera un poco más cada vez en vez de insistir de golpe", s.dlBackoff) { s.dlBackoff = it }
    SToggle("Solo con WiFi", null, s.wifiOnly) { s.wifiOnly = it }
}

@Composable
private fun StreamPage() {
    val s = App.settings
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var used by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) { used = withContext(Dispatchers.IO) { MediaCache.usedBytes() } }
    SectionTitle("Escuchar en la nube")
    SChoice("Calidad con WiFi", listOf("Mejor" to "best", "Baja (ahorra datos)" to "low"), s.streamQuality) { s.streamQuality = it }
    SChoice("Calidad con datos móviles", listOf("Mejor" to "best", "Baja (ahorra datos)" to "low"), s.streamQualityMobile) { s.streamQualityMobile = it }
    SChoice("Motor de búsqueda y audio", listOf("Only YouTube-DLP (recomendado)" to "ytdlp", "InnerTube primero" to "innertube", "Carrera simultánea" to "race"), s.engine,
        "Only YouTube-DLP: yt-dlp busca y obtiene el audio, sin InnerTube. InnerTube primero: el método rápido de siempre y yt-dlp si falla. Carrera simultánea: prueba los dos a la vez y usa el primero que sirve; gasta más datos, CPU y batería.") { s.engine = it }
    if (s.engine == "race") Note("La carrera simultánea consume más datos, procesador y batería: se lanzan los dos motores y se corta el que pierde.")
    SToggle("Precargar la siguiente canción", "Saltar es instantáneo; usa un poco de datos", s.prefetch) { s.prefetch = it }
    SToggle("Precargar solo con WiFi", null, s.prefetchWifiOnly) { s.prefetchWifiOnly = it }
    SChoice("Tipo de precarga", listOf("Inteligente (25 s y el resto mientras suena)" to "smart", "Canción completa" to "full"), s.prefetchMode,
        "Inteligente: deja listos unos segundos y sigue bajando el resto mientras suena, sin cortes. Completa: intenta guardar toda la canción siguiente (usa más datos y espacio, y se frena con poca batería o poco espacio).") { s.prefetchMode = it }
    SChoice("Segundos que se precargan", listOf("10 s" to 10, "25 s (recomendado)" to 25, "40 s" to 40, "60 s" to 60), s.prefetchSeconds) { s.prefetchSeconds = it }
    SectionTitle("Reproducir desde la búsqueda")
    SChoice("Dejar listo el audio de los resultados", listOf("Ninguno (ahorra más datos)" to 0, "El primero (recomendado)" to 1, "Los 3 primeros" to 3), s.searchWarm,
        "Cada resultado preparado cuesta una consulta chica (~15 KB) y hace que suene casi al instante. Respeta el modo de consumo y 'Precargar solo con WiFi'.") { s.searchWarm = it }
    SChoice("Al tocar un resultado", listOf("Como en el resto de la app" to "inherit", "Esa y las siguientes" to "list", "Solo esa canción" to "single"), s.searchTapMode) { s.searchTapMode = it }
    SChoice("Botón rápido en cada resultado", listOf("A continuación" to "next", "A la cola" to "queue", "Ninguno" to "none"), s.searchRowAction) { s.searchRowAction = it }
    SToggle("Esconder el teclado al reproducir", "Así ves la lista y el mini reproductor completos", s.searchCloseKb) { s.searchCloseKb = it }
    SectionTitle("Caché de audio")
    SChoice("Tamaño máximo", listOf("64 MB" to 64, "128 MB" to 128, "256 MB (recomendado)" to 256, "512 MB" to 512, "1 GB" to 1024, "2 GB" to 2048), s.cacheMb, hint = "El nuevo tamaño se aplica la próxima vez que abras Arcadia") { s.cacheMb = it }
    SRow("En uso", fmtSize(used) + " de " + s.cacheMb + " MB")
    Note("Lo que ya escuchaste vuelve a sonar sin internet y sin esperar. Cuando se llena se borra lo más viejo. El nuevo tamaño se aplica al reiniciar la app.")
    SRow("Borrar caché de audio", null, Icons.Default.Delete, onClick = {
        scope.launch { withContext(Dispatchers.IO) { MediaCache.clear() }; used = 0L; toast("Caché de audio borrada") }
    })
    SRow("Borrar caché de imágenes", "Las portadas se vuelven a bajar cuando haga falta", Icons.Default.Delete, onClick = {
        ctx.imageLoader.diskCache?.clear(); ctx.imageLoader.memoryCache?.clear(); toast("Caché de imágenes borrada")
    })
}

@Composable
private fun RecoPage() {
    val s = App.settings
    val scope = rememberCoroutineScope()
    var off by remember { mutableStateOf(s.recoOff) }
    SToggle("Recomendaciones", "Mixes, radios de artistas y artistas nuevos según todo lo que escuchás y tus ♥", s.recoEnabled) { s.recoEnabled = it }
    SectionTitle("Qué se recomienda")
    SChoice("Estilo de las recomendaciones", listOf("Parecidas a lo que ya tengo" to "similar", "Equilibrado (como siempre)" to "balanced", "Para conocer música nueva" to "discover"), s.recoMode,
        "Parecidas: artistas y temas cercanos a tus más escuchados. Nueva: prioriza artistas que todavía no escuchaste.") { s.recoMode = it; Reco.settingsChanged() }
    SChoice("De qué se parte", listOf("Todo lo que escuché y mis ♥" to "all", "Solo mis ♥ favoritas" to "likes", "Solo lo que escuché" to "history", "Solo lo escuchado en el último mes" to "recent"), s.recoSource) {
        s.recoSource = it; Reco.settingsChanged()
    }
    SChoice("Filtro de novedad", listOf("Sin filtro" to "any", "Sin canciones que ya escuché o tengo" to "unseen", "Solo artistas que no conozco" to "newArtists"), s.recoNovelty,
        "Con un filtro estricto pueden aparecer menos listas (las que no llegan a 4 canciones se ocultan).") { s.recoNovelty = it; Reco.settingsChanged() }
    SChoice("Radios por artista", listOf("2" to 2, "3" to 3, "4" to 4, "5" to 5), s.recoCount) { s.recoCount = it; Reco.settingsChanged() }
    SChoice("Canciones por lista", listOf("8" to 8, "14" to 14, "20" to 20, "30" to 30), s.recoPerList) { s.recoPerList = it; Reco.settingsChanged() }
    SToggle("Incluir canciones que ya tengo", null, s.recoIncludeSaved) { s.recoIncludeSaved = it; Reco.settingsChanged() }
    SectionTitle("Secciones de Inicio")
    RECO_SECTIONS.forEach { (id, label) ->
        SToggle(label, null, recoSectionOn(off, id)) { on -> off = toggleRecoSection(off, id, on); s.recoOff = off; Reco.settingsChanged() }
    }
    SectionTitle("Actualización")
    SChoice("Actualizar solas cada", listOf("6 horas" to 6, "12 horas (recomendado)" to 12, "24 horas" to 24, "3 días" to 72, "Nunca: solo a mano (ahorra más datos)" to 0), s.recoRefreshHours,
        "Cada actualización consulta internet (radios de tus artistas). Se respeta el modo de consumo.") { s.recoRefreshHours = it }
    SRow("Actualizar ahora", "Arma las listas de nuevo con estos ajustes (usa internet)", Icons.Default.Refresh, onClick = { Reco.ensure(true); toast("Actualizando recomendaciones…") })
    SRow("Borrar historial de escucha", "Reinicia las recomendaciones", Icons.Default.Delete, onClick = {
        scope.launch { App.db.dao().clearPlayed(); App.db.dao().clearTerms() }
        Reco.clear(); toast("Historial borrado")
    })
    Note("Se calculan en tu celular con tu historial acumulado (no solo lo reciente) y se guardan: Inicio abre al instante. Los cambios de arriba se aplican la próxima vez que abras Inicio, o ya mismo con \"Actualizar ahora\".")
    val dis by Store.dislikes.collectAsState()
    SectionTitle("No me gusta / no recomendar (${dis.size})")
    if (dis.isEmpty()) Note("Desde el menú ⋮ de cualquier canción podés marcar \"No me gusta\" o \"No recomendar a este artista\".")
    dis.forEach { d ->
        SRow(d.label.ifBlank { d.ref }, if (d.kind == "artist") "Artista" else "Canción", if (d.kind == "artist") Icons.Default.Person else Icons.Default.MusicNote,
            trailing = { TextButton(onClick = { scope.launch { App.db.dao().removeDislike(d.ref) } }) { Text("Quitar") } })
    }
}

private fun openSettings(ctx: Context, action: String, channel: Boolean = false) {
    val i = Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    if (action == Settings.ACTION_APP_NOTIFICATION_SETTINGS || channel) i.putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)
    if (channel) i.putExtra(Settings.EXTRA_CHANNEL_ID, PlaybackService.CHANNEL)
    runCatching { ctx.startActivity(i) }
}

@Composable
private fun BackgroundPage() {
    val s = App.settings
    val ctx = LocalContext.current
    val enabled = NotificationManagerCompat.from(ctx).areNotificationsEnabled()
    SectionTitle("Notificación del reproductor")
    SRow("Permiso de notificaciones", if (enabled) "Activado" else "Desactivado: sin esto no se ve el control de reproducción",
        Icons.Default.Notifications, onClick = { openSettings(ctx, Settings.ACTION_APP_NOTIFICATION_SETTINGS) })
    SRow("Ajustes del canal \"Reproducción\"", "Mostrar en pantalla de bloqueo, prioridad y sonido", onClick = {
        openSettings(ctx, Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS, channel = true)
    })
    SToggle("Botón ♥ en la notificación", null, s.notifLike) { s.notifLike = it }
    SectionTitle("Segundo plano")
    // Algunos fabricantes cierran apps en segundo plano aunque Android diga «sin restricciones» (en el diagnóstico aparece como
    // «Android la cerró por poca memoria» o «SwipeUpClean»). Lo único que ayuda es lo que se configura en SU sistema.
    val brand = android.os.Build.MANUFACTURER.lowercase()
    when {
        brand in listOf("xiaomi", "redmi", "poco") -> Note("Xiaomi / Redmi / POCO (HyperOS o MIUI), tres pasos: 1) Ajustes → Aplicaciones → Permisos → Inicio automático → activar Arcadia. 2) Ajustes → Aplicaciones → Arcadia → Ahorro de batería → Sin restricciones. 3) En Recientes, mantené apretada la tarjeta de Arcadia y tocá el candado: así «Limpiar» y deslizar no la cierran.")
        brand in listOf("huawei", "honor") -> Note("Huawei / Honor: Ajustes → Batería → Inicio de aplicaciones → Arcadia → Administrar manualmente → activar las tres opciones. Bloqueá la tarjeta en Recientes.")
        brand in listOf("oppo", "realme", "oneplus", "vivo", "iqoo") -> Note("${android.os.Build.MANUFACTURER}: permití el inicio automático y quitá las restricciones de batería de Arcadia en Ajustes → Batería, y bloqueá la tarjeta en Recientes.")
        brand == "samsung" -> Note("Samsung: Ajustes → Batería → Límites de uso en segundo plano → quitá Arcadia de «Apps en suspensión» y «Apps en suspensión profunda».")
    }
    SToggle("Detener la música al deslizar la app", "Apagado: sigue sonando como Spotify", s.stopOnSwipe) { s.stopOnSwipe = it }
    SRow("Optimización de batería", "Elegí \"Sin restricciones\" para que Android no cierre la reproducción", Icons.Default.BatteryChargingFull,
        onClick = { openSettings(ctx, Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS) })
}

@Composable
private fun MaintPage() {
    val s = App.settings
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var used by remember { mutableLongStateOf(0L) }
    var ver by remember { mutableStateOf("…") }
    var msg by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var dups by remember { mutableStateOf(false) }
    var cleaning by remember { mutableStateOf(false) }
    var spotifyImport by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        used = withContext(Dispatchers.IO) { App.db.dao().totalSize() }
        ver = withContext(Dispatchers.IO) {
            runCatching { App.engine.await(); YoutubeDL.getInstance().version(ctx) ?: "?" }.getOrDefault("no disponible")
        }
    }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            runCatching { Backup.export(uri) }.onSuccess { toast("Copia guardada") }.onFailure { toast("Error: " + (it.message ?: "").take(80)) }
        }
    }
    val restoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            msg = runCatching { Backup.restore(uri) }.getOrElse { "No se pudo restaurar: " + (it.message ?: "").take(80) }
        }
    }

    if (msg.isNotEmpty()) Note(msg)
    UpdateSettingsSection()
    SectionTitle("Copia de seguridad")
    SRow("Exportar", "Ajustes, playlists (con sus canciones de la nube) e historial; no incluye los audios", Icons.Default.Upload,
        onClick = { exportLauncher.launch(backupFileName(System.currentTimeMillis())) })
    SRow("Restaurar", "Desde un archivo exportado", Icons.Default.Download, onClick = { restoreLauncher.launch(arrayOf("application/json", "*/*")) })
    SectionTitle("Importar")
    SRow("Importar listas de Spotify", "Desde un archivo CSV/JSON exportado o un enlace público; revisás lo dudoso antes de crear la lista", Icons.Default.Download, onClick = { spotifyImport = true })
    if (spotifyImport) SpotifyImportScreen { spotifyImport = false }
    SectionTitle("Espacio")
    SRow("Música y videos descargados", fmtSize(used))
    SRow("Borrar archivos temporales", "Restos de descargas interrumpidas", Icons.Default.Delete, onClick = {
        scope.launch { withContext(Dispatchers.IO) { File(App.mediaRoot(), ".tmp").deleteRecursively() }; toast("Listo") }
    })
    SRow("Limpiar espacio", "Restos de descargas, caché de audio, portadas y archivos sueltos sin uso (vos elegís qué)", Icons.Default.CleaningServices, onClick = { cleaning = true })
    if (cleaning) StorageDialog { cleaning = false }
    SRow("Revisar canciones repetidas", "Busca copias de la misma canción y te deja elegir cuáles quitar", Icons.Default.ContentCopy, onClick = { dups = true })
    if (dups) DuplicatesDialog { dups = false }
    var restoreDb by remember { mutableStateOf(false) }
    SRow("Volver a los datos previos a la última actualización", "Solo si algo se rompió al actualizar. Se pierden los cambios hechos desde entonces", Icons.Default.Restore, onClick = {
        if (DbSafety.latest(ctx) == null) toast("No hay una copia previa") else restoreDb = true
    })
    if (restoreDb) AlertDialog(
        onDismissRequest = { restoreDb = false },
        title = { Text("¿Volver a los datos previos?") },
        text = { Text("Se recupera tu biblioteca, listas y favoritos tal como estaban antes de actualizar. Lo que cambiaste después se pierde. Las canciones descargadas no se tocan. La app se cierra y la abrís de nuevo.") },
        confirmButton = { TextButton(onClick = { restoreDb = false; if (DbSafety.restoreLatest(ctx)) { toast("Listo, abrí Arcadia de nuevo"); android.os.Process.killProcess(android.os.Process.myPid()) } else toast("No se pudo restaurar") }) { Text("Volver") } },
        dismissButton = { TextButton(onClick = { restoreDb = false }) { Text("Cancelar") } }
    )
    SectionTitle("Reproducción guardada")
    SRow("Olvidar cola y posición guardadas", "La próxima vez la app arranca sin nada sonando", Icons.Default.Delete, onClick = { com.bibliotecayt.player.PlayState.clear(); toast("Listo") })
    SectionTitle("Diagnóstico de reproducción")
    val battOk = remember { runCatching { (ctx.getSystemService(android.content.Context.POWER_SERVICE) as android.os.PowerManager).isIgnoringBatteryOptimizations(ctx.packageName) }.getOrDefault(false) }
    SRow("Batería sin restricciones", if (battOk) "Activado: Android no limita a Arcadia en segundo plano" else "Recomendado: si la música se corta sola con la pantalla apagada, permití que Arcadia no tenga restricciones", Icons.Default.Info, onClick = {
        runCatching { ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { toast("Abrí Ajustes de Android → Apps → Arcadia → Batería") }
    })
    var showDiag by remember { mutableStateOf(false) }
    SRow("Ver diagnóstico", "Por qué Android cerró la app la última vez, errores internos y qué tan rápido se resuelve cada canción", Icons.Default.Info, onClick = { showDiag = true })
    var measuring by remember { mutableStateOf(false) }
    var measureStep by remember { mutableStateOf("") }
    var measureResult by remember { mutableStateOf<String?>(null) }
    SToggle("Optimizar yt-dlp solo", "Una vez, en segundo plano y cuando no estés escuchando nada, mide y elige el método más rápido para obtener el audio (se repite cada tanto)", s.ytAuto) { s.ytAuto = it }
    SRow("Medir y optimizar yt-dlp", if (measuring) measureStep else "Mide en este teléfono dónde se va el tiempo al obtener una canción y deja elegido el método más rápido que funcione. Tarda unos minutos y no descarga audio", Icons.Default.Info, onClick = {
        if (!measuring) {
            measuring = true; measureStep = "Preparando…"
            scope.launch {
                measureResult = runCatching { com.bibliotecayt.player.YtdlpDiag.run { measureStep = it } }.getOrElse { "No se pudo medir: " + (it.message ?: "").take(120) }
                measuring = false
            }
        }
    })
    measureResult?.let { res ->
        val clip2 = androidx.compose.ui.platform.LocalClipboardManager.current
        AlertDialog(
            onDismissRequest = { measureResult = null },
            title = { Text("Medición y optimización de yt-dlp") },
            text = { Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState())) { Text(res, fontSize = 12.sp) } },
            confirmButton = { TextButton(onClick = { measureResult = null }) { Text("Cerrar") } },
            dismissButton = { TextButton(onClick = { clip2.setText(androidx.compose.ui.text.AnnotatedString(res)); toast("Copiado") }) { Text("Copiar") } }
        )
    }
    if (showDiag) {
        val report = remember { CrashLog.report(ctx) }
        val clip = androidx.compose.ui.platform.LocalClipboardManager.current
        AlertDialog(
            onDismissRequest = { showDiag = false },
            title = { Text("Diagnóstico") },
            text = { Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState())) { Text(report, fontSize = 11.sp, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace) } },
            confirmButton = {
                TextButton(onClick = {
                    runCatching {
                        val i = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, report)
                        ctx.startActivity(android.content.Intent.createChooser(i, "Compartir diagnóstico").addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                }) { Text("Compartir") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { clip.setText(androidx.compose.ui.text.AnnotatedString(report)); toast("Copiado") }) { Text("Copiar") }
                    TextButton(onClick = { CrashLog.clear(ctx); showDiag = false; toast("Errores borrados") }) { Text("Borrar errores") }
                    TextButton(onClick = { showDiag = false }) { Text("Cerrar") }
                }
            }
        )
    }
    SectionTitle("Motor de descarga (yt-dlp)")
    SRow("Versión", ver)
    SRow("Estado", YtDlpUpdater.statusLine())
    SToggle("Actualizar automáticamente", "Como máximo una vez por día, y solo con Wi-Fi", s.autoUpdate) { s.autoUpdate = it }
    SRow(if (busy) "Actualizando…" else "Actualizar ahora", "Probá esto si falla una descarga. Se verifica la huella SHA-256 oficial antes de instalar.", Icons.Default.Refresh, onClick = {
        if (!busy) {
            busy = true
            scope.launch {
                val r = withContext(Dispatchers.IO) {
                    runCatching {
                        App.engine.await()
                        val res = YtDlpUpdater.update()
                        if (res !is YtDlpUpdater.Result.Failed) s.lastUpdateMs = System.currentTimeMillis().toString()
                        res.message
                    }.getOrElse { "No se pudo actualizar: ${it.message}" }
                }
                msg = r; busy = false
                ver = withContext(Dispatchers.IO) { runCatching { YoutubeDL.getInstance().version(ctx) ?: "?" }.getOrDefault("no disponible") }
            }
        }
    })
    Note("La firma GPG del proyecto no se verifica (la app no incluye esa herramienta); la huella SHA-256 protege de archivos corruptos o alterados en el camino.")
    EggRow()
    SectionTitle("Ayuda")
    SRow("Ver introducción", "Repasá cómo funciona Arcadia en unos pasos", Icons.Default.Info, onClick = { OnboardingUi.start() })
}

/** Sección de Ajustes → Mantenimiento. */
@Composable
private fun UpdateSettingsSection() {
    val s = App.settings
    val scope = rememberCoroutineScope()
    val me = remember { AppUpdater.installed() }
    var msg by remember { mutableStateOf("") }
    SectionTitle("Actualizaciones de Arcadia")
    SRow("Versión instalada", me.versionName + " (" + me.versionCode + ")")
    val line = msg.ifBlank { UpdateUi.status }
    if (line.isNotBlank()) SRow("Estado", line)
    SToggle("Buscar avisos de versiones nuevas", "Consulta liviana en GitHub, como mucho dos veces por día; sin conexión no hace nada", s.appUpdateAuto) { s.appUpdateAuto = it }
    SRow(if (UpdateUi.checking) "Buscando…" else "Buscar ahora", "Consulta si hay una versión nueva y te la ofrece", Icons.Default.Refresh, onClick = {
        if (!UpdateUi.checking) scope.launch { msg = AppUpdater.check(force = true) }
    })
    val d = UpdateUi.decision
    if (d is UpdateDecision.Offer || d is UpdateDecision.Forced) {
        SRow("Ver la actualización disponible", "Cambios, tamaño y botón para instalar", Icons.Default.Download, onClick = { UpdateUi.dialogOpen = true; (d as? UpdateDecision.Offer)?.let { UpdateUi.decision = it.copy(silent = false) } })
    }
    Note("Las actualizaciones se descargan solo del repositorio oficial, se verifican (SHA-256, paquete, versión y firma) y Android pide tu confirmación para instalar. Se instala encima: no se pierde ningún dato.")
}

/** Escondido: tocar el huevo 10 veces seguidas enciende o apaga la sorpresa. */
@Composable
private fun EggRow() {
    val s = App.settings
    val ctx = LocalContext.current
    var taps by remember { mutableIntStateOf(0) }
    var last by remember { mutableLongStateOf(0L) }
    Box(Modifier.fillMaxWidth().padding(top = 28.dp), contentAlignment = Alignment.Center) {
        Text("🥚", Modifier.clickable(indication = null, interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }) {
            val now = System.currentTimeMillis()
            taps = if (now - last > 2500) 1 else taps + 1
            last = now
            if (taps >= 10) {
                taps = 0
                s.egg = !s.egg
                if (s.egg) { Egg.schedule(ctx); toast("🥚 Sorpresa activada") } else { Egg.cancel(ctx); toast("🥚 Sorpresa desactivada") }
            }
        }.padding(16.dp), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (s.egg) 0.9f else 0.25f))
    }
}

// ---------------- páginas nuevas ----------------
@Composable
private fun ListsPage() {
    val s = App.settings
    val hidden = s.hiddenSysLists.split(",").filter { it.isNotBlank() }.toMutableSet()
    SectionTitle("Qué listas mostrar")
    SYS_LISTS.forEach { l ->
        SToggle(l.name, if (l.id == FAV_ID) "Es una lista real: lo que marcás con ♥" else "Se arma sola con lo que escuchás", l.id.toString() !in hidden) { on ->
            if (on) hidden.remove(l.id.toString()) else hidden.add(l.id.toString())
            s.hiddenSysLists = hidden.joinToString(",")
        }
    }
    Note("Las listas del sistema no se pueden borrar ni renombrar. Cuentan lo que escuchás con esta app.")
    SectionTitle("Agregadas recientemente")
    SChoice("Cantidad de canciones", listOf("50" to 50, "100" to 100, "200" to 200, "500" to 500, "Sin límite" to 0), s.recentLimit) { s.recentLimit = it }
    SectionTitle("Más reproducidas")
    SChoice("Período al abrir", listOf("Esta semana" to "week", "Este mes" to "month", "Siempre" to "all"), s.mostPlayedPeriod) { s.mostPlayedPeriod = it }
    Note("Dentro de la lista, el botón blanco de compartir arma carteles con tu resumen del período elegido.")
}

@Composable
private fun LyricsPage() {
    val s = App.settings
    val scope = rememberCoroutineScope()
    val lib by Store.library.collectAsState()
    var have by remember { mutableIntStateOf(0) }
    LaunchedEffect(BgJobs.lyrics) { have = withContext(Dispatchers.IO) { App.db.dao().lyricsIds().size } }
    val running = BgJobs.lyricsJob?.isActive == true
    SectionTitle("Pantalla del reproductor")
    SToggle("Mostrar la tarjeta de letra", "Abajo del reproductor; la letra solo se busca cuando tocás \"Buscar letra\"", s.playerShowLyrics) { s.playerShowLyrics = it }
    SToggle("Resaltar la línea que suena", "Solo si la letra es sincronizada y no la editaste", s.lyricsSynced) { s.lyricsSynced = it }
    SSlider("Tamaño de la letra", s.lyricsSize, 12..30, " sp") { s.lyricsSize = it }
    SToggle("Buscar la letra sola", "Al empezar cada canción busca la letra en LRCLIB, sin tocar \"Buscar letra\". Usa internet según el modo de consumo", s.lyricsAuto) { s.lyricsAuto = it }
    SectionTitle("Buscar todas")
    SRow("Letras guardadas", "$have")
    SRow(if (running) "Buscando… (tocá para cancelar)" else "Buscar la letra de todas mis canciones",
        if (BgJobs.lyrics.isNotBlank()) BgJobs.lyrics else "Usa LRCLIB; tarda unos segundos por canción y sigue en segundo plano. No pisa las que ya tenés ni las que editaste.",
        Icons.Default.Lyrics, onClick = {
            if (running) { BgJobs.lyricsJob?.cancel(); BgJobs.lyrics = "Cancelado" }
            else {
                val songs = lib ?: emptyList()
                BgJobs.lyricsJob = App.scope.launch {
                    val found = runCatching { Lyrics.fetchAll(songs) { d, t, f -> BgJobs.lyrics = "$d de $t revisadas · $f encontradas" } }.getOrDefault(0)
                    BgJobs.lyrics = "Listo: $found letras nuevas"
                }
            }
        })
    SRow("Borrar todas las letras", "Incluye las que escribiste vos", Icons.Default.Delete, onClick = {
        scope.launch { App.db.dao().lyricsAll().forEach { App.db.dao().deleteLyrics(it.videoId) }; have = 0; toast("Letras borradas") }
    })
}

@Composable
private fun MetaPage() {
    val running = BgJobs.metaJob?.isActive == true
    SectionTitle("Completar datos que faltan")
    SToggle("Completar año y datos extra solos", "Al descargar, completa año y género sin que lo pidas (usa internet)", App.settings.metaAuto) { App.settings.metaAuto = it }
    Note("Primero se lee la descripción del video de YouTube (en los temas oficiales trae álbum, año y sello). Solo si todavía falta algo se busca por título y artista en un catálogo en línea. Nunca se pisa lo que ya cargaste.")
    SRow(if (running) "Completando… (tocá para cancelar)" else "Completar álbum, año y más de las descargadas",
        if (BgJobs.meta.isNotBlank()) BgJobs.meta else "Corre en segundo plano, a unos 1,5 s por canción",
        Icons.Default.AutoFixHigh, onClick = {
            if (running) { BgJobs.metaJob?.cancel(); BgJobs.meta = "Cancelado" }
            else BgJobs.metaJob = App.scope.launch {
                val r = runCatching { Enrich.fillMissing { d, t -> BgJobs.meta = "$d de $t revisadas" } }
                BgJobs.meta = r.fold({ "Listo: $it canciones completadas" }, {
                    if (it is kotlinx.coroutines.CancellationException) "Cancelado"
                    else if (it is NetBlocked) (it.message ?: "El modo de consumo no permite buscar ahora")
                    else "No se pudo completar: " + (it.message ?: "error").take(80)
                })
            }
        })
    val runningAlbums = BgJobs.albumsJob?.isActive == true
    SRow(if (runningAlbums) "Completando álbumes… (tocá para cancelar)" else "Completar todos mis álbumes",
        if (BgJobs.albums.isNotBlank()) BgJobs.albums else "Busca la lista de canciones de cada álbum que todavía no está completo (no baja audio)",
        Icons.Default.LibraryMusic, onClick = {
            if (runningAlbums) { BgJobs.albumsJob?.cancel(); BgJobs.albums = "Cancelado" }
            else BgJobs.albumsJob = App.scope.launch {
                val r = runCatching { AlbumAuto.completeAll { d, t -> BgJobs.albums = "$d de $t álbumes revisados" } }
                BgJobs.albums = r.fold({
                    val why = it.stoppedBy?.let { w -> " · se frenó: $w" } ?: ""
                    "Listo: ${it.completed} completados, ${it.notFound} sin encontrar$why"
                }, { e -> if (e is kotlinx.coroutines.CancellationException) "Cancelado" else "No se pudo completar: " + (e.message ?: "error").take(80) })
            }
        })
    Note("También podés hacerlo canción por canción: menú ⋮ → Editar datos y portada → Buscar datos que faltan. Las canciones nuevas se completan solas al descargarlas.")
}

@Composable
private fun WidgetsPage() {
    val s = App.settings
    val ctx = LocalContext.current
    SectionTitle("Estilo")
    SChoice("Color del fondo", WIDGET_BGS.map { it.label to it.id }, s.widgetBg, "Las letras y los botones cambian solos para leerse bien") { s.widgetBg = it; PlayerWidgets.refreshAll(ctx) }
    SChoice("Esquinas", listOf("Redondeadas" to "round", "Rectas" to "square"), s.widgetCorners) { s.widgetCorners = it; PlayerWidgets.refreshAll(ctx) }
    SChoice("Tamaño del texto", listOf("Chico" to "small", "Normal" to "normal", "Grande" to "large"), s.widgetText) { s.widgetText = it; PlayerWidgets.refreshAll(ctx) }
    SectionTitle("Transparencia")
    SSlider("Opacidad del fondo", s.widgetAlpha, 0..100, "%") { s.widgetAlpha = it; PlayerWidgets.refreshAll(ctx) }
    Note("0 % = totalmente transparente, 100 % = fondo sólido. Se aplica a todos los widgets; la portada y las letras no se vuelven transparentes.")
    SectionTitle("Qué mostrar")
    SToggle("Mostrar el artista", "Debajo del título", s.widgetArtist) { s.widgetArtist = it; PlayerWidgets.refreshAll(ctx) }
    SToggle("Mostrar el botón aleatorio", "Solo en el widget grande", s.widgetShuffle) { s.widgetShuffle = it; PlayerWidgets.refreshAll(ctx) }
    SToggle("Mostrar el botón ♥", "Solo en el widget grande", s.widgetLike) { s.widgetLike = it; PlayerWidgets.refreshAll(ctx) }
    SectionTitle("Agregar a la pantalla de inicio")
    SRow("Widget chico", "Portada, título y botones anterior / play / siguiente", Icons.Default.Widgets, onClick = { PlayerWidgets.pin(ctx, PlayerWidgets.Kind.SMALL) })
    SRow("Widget grande", "Portada grande, ♥, anterior / play / siguiente y aleatorio", Icons.Default.Widgets, onClick = { PlayerWidgets.pin(ctx, PlayerWidgets.Kind.BIG) })
    SRow("Widget mini", "Portada, play y siguiente en poco espacio", Icons.Default.Widgets, onClick = { PlayerWidgets.pin(ctx, PlayerWidgets.Kind.MINI) })
    SRow("Widget portada", "Portada grande con el título y play", Icons.Default.Widgets, onClick = { PlayerWidgets.pin(ctx, PlayerWidgets.Kind.COVER) })
    SRow("Widget letra", "Portada grande y la letra sincronizada; también en la pantalla de bloqueo si tu Android lo permite", Icons.Default.Widgets, onClick = { LyricsWidgets.pin(ctx) })
    SToggle("Letra en el widget «Letra»", "Mientras suena, muestra la línea de la letra sincronizada. Apagado: el widget solo muestra la portada", s.lockLyrics) { s.lockLyrics = it }
    Note("Android solo permite widgets en la pantalla de bloqueo en algunos dispositivos (tablets con Android 14 o más y los teléfonos de las versiones nuevas). Donde no se pueda, el widget funciona igual en la pantalla de inicio.")
    Note("Si tu launcher no deja agregarlos desde acá: mantené apretada la pantalla de inicio → Widgets → Arcadia.")
}
