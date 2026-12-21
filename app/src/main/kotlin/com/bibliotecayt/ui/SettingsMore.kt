package com.bibliotecayt.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.bibliotecayt.App
import com.bibliotecayt.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/*
 * Páginas de Ajustes agregadas en Arcadia: Funciones, Álbumes, Artistas y radios, Canciones, Ahorro de datos y batería
 * y Privacidad. Las piezas (SRow, SToggle, SChoice…) están en SettingsScreen.kt. Los títulos que se ven acá tienen que
 * coincidir con data/SettingsIndex.kt (lo comprueba SettingsIndexTest).
 */

/** Si una función grande está apagada, deja un acceso directo al interruptor (que vive en "Funciones de Arcadia"). */
@Composable
fun FeatureHint(on: Boolean, what: String, page: String) {
    if (!on) SRow("Todavía apagado: $what", "Se enciende en Funciones de Arcadia. Tocá para ir.", Icons.Default.Info,
        onClick = { UiState.settingsPage = page })
}

// ---------------------------------------------------------------- Funciones de Arcadia
@Composable
fun FeaturesPage() {
    val s = App.settings
    SectionTitle("Funciones nuevas")
    Note("Lo nuevo que agrega pantallas o conexiones se enciende acá, una por una. Las correcciones y optimizaciones (navegación sin saltos, cola, ahorro de datos) están siempre activas.")
    SToggle("Perfiles completos de artistas", "Foto, biografía y discografía al tocar un artista (usa internet)", s.artistProfiles) { s.artistProfiles = it }
    SToggle("Índice A–Z", "Barra para saltar por letra en listas largas ordenadas de A a Z", s.azIndex) { s.azIndex = it }
    SToggle("Completar álbumes solos", "Al guardar una canción con álbum, completa el resto del álbum (usa internet)", s.albumAutoComplete) { s.albumAutoComplete = it }
    SToggle("También al reproducir una canción", "Si la canción que suena tiene álbum, se completa también (necesita \"Completar álbumes solos\")", s.albumAutoPlay) { s.albumAutoPlay = it }
    SToggle("Radios inteligentes", "Radios desde una canción, un álbum o un artista; si se apaga, se ocultan los botones", s.radioEnabled) { s.radioEnabled = it }
    Note("Las funciones que usan internet también respetan tu modo de consumo y las reglas de Privacidad y conexiones.")
}

// ---------------------------------------------------------------- Álbumes
@Composable
fun AlbumsPage() {
    val s = App.settings
    SectionTitle("Cuadrícula")
    SChoice("Álbumes por fila", listOf("2" to 2, "3" to 3, "4" to 4, "5" to 5), s.albumColumns) { s.albumColumns = it }
    SChoice("Forma de la portada", listOf("Cuadrada" to "square", "Rectangular 4:3" to "r43"), s.coverRatio) { s.coverRatio = it }
    SToggle("Mostrar nombre del álbum", null, s.showCoverTitle) { s.showCoverTitle = it }
    SToggle("Mostrar artista y cantidad", null, s.showCoverArtist) { s.showCoverArtist = it }
    SToggle("Mostrar cantidad de canciones", "Cuántas tenés de cada álbum", s.showAlbumCount) { s.showAlbumCount = it }
    SectionTitle("Guardar álbumes")
    SChoice("Guardar álbumes automáticamente", listOf(
        "Al darle ♥ a una canción" to AlbumSaveMode.SONG_LIKE, "Al darle ♥ al álbum" to AlbumSaveMode.ALBUM_LIKE,
        "Al reproducir una canción" to AlbumSaveMode.ON_PLAY, "Nunca solo" to AlbumSaveMode.OFF), s.albumSaveMode) { s.albumSaveMode = it }
    Note("Un álbum guardado no es lo mismo que uno favorito: se queda en tu lista de álbumes. Si le sacás el ♥ a una canción, el álbum solo se quita si no queda ninguna otra canción con ♥, no es favorito y no lo guardaste a mano.")
    SectionTitle("Orden y contenido")
    SChoice("Orden de los álbumes", listOf("Por nombre" to 0, "Por artista" to 1, "Más recientes" to 2), s.albumSort) { s.albumSort = it }
    SChoice("Qué álbumes mostrar", listOf(
        "Los de mi biblioteca" to AlbumFilter.LIBRARY, "Los de mi biblioteca, favoritos primero" to AlbumFilter.FAV_FIRST,
        "Solo los que tienen ♥" to AlbumFilter.HEARTED, "Los que escuché aunque sea una vez" to AlbumFilter.HEARD), s.albumListFilter) { s.albumListFilter = it }
    SToggle("Agrupar sueltas como \"Sencillos\"", "Canciones sin álbum, agrupadas por artista", s.singlesAsAlbums) { s.singlesAsAlbums = it }
    if (s.albumManualOrder.isNotEmpty()) {
        SRow("Quitar el orden manual de álbumes", "Vuelve al orden elegido arriba", Icons.Default.Delete, onClick = { s.albumManualOrder = ""; toast("Listo") })
    } else {
        Note("Para ordenar los álbumes a mano: pestaña Álbumes → botón de orden → \"Ordenar a mano…\".")
    }
    SectionTitle("Álbumes completos")
    FeatureHint(s.albumAutoComplete, "completar álbumes solos", "features")
    SChoice("Qué canciones mostrar en el álbum", listOf(
        "Solo las que tengo guardadas" to "saved", "El álbum completo (con las que me faltan)" to "all", "Solo las que tienen ♥" to "favs"), s.albumSongsMode) { s.albumSongsMode = it }
    SToggle("Botón Completar álbum", "Muestra el botón dentro del álbum", s.albumCompleteBtn) { s.albumCompleteBtn = it }
    Note("Completar un álbum solo guarda sus datos (no baja audio) y respeta tu modo de consumo. Se hace de a uno, con pausa, y si un álbum no aparece no se vuelve a buscar hasta pasada una semana. Para completar todos juntos: Ajustes → Datos de las canciones.")
}

// ---------------------------------------------------------------- Artistas y radios
@Composable
fun ArtistsPage() {
    val s = App.settings
    SectionTitle("Artistas")
    FeatureHint(s.artistProfiles, "los perfiles de artistas", "features")
    SChoice("Qué artistas mostrar", listOf("Todos juntos (biblioteca y seguidos)" to "all", "Solo los que sigo" to "followed", "Los que sigo primero y aparte los demás" to "both"), s.artistMode) { s.artistMode = it }
    if (!s.artistProfiles) Note("Con los perfiles apagados la lista muestra siempre todos los artistas de tu biblioteca.")
    SChoice("Orden de los artistas", listOf("Por nombre" to 0, "Por cantidad de canciones" to 1), s.artistSort) { s.artistSort = it }
    SectionTitle("Radios")
    FeatureHint(s.radioEnabled, "las radios inteligentes", "features")
    SChoice("Tipo de radio predeterminado", RadioMode.all.map { (Radios.modeLabel(it) + " — " + Radios.modeHint(it)) to it }, RadioMode.valid(s.radioMode)) { s.radioMode = it }
    SToggle("Radios con filtros de coherencia", "Evita karaokes, versiones repetidas y que un solo artista llene la lista", s.radioSmart) { s.radioSmart = it }
    Note("Al iniciar una radio también podés elegir otro tipo: mantené apretado el botón de radio o usá \"Elegir tipo de radio\" en el menú ⋮.")
}

// ---------------------------------------------------------------- Canciones: filas, datos y menú
private val FIELD_LABELS = mapOf(
    "album" to "Álbum", "year" to "Año", "genre" to "Género", "trackNo" to "Número de pista", "duration" to "Duración",
    "label" to "Sello", "quality" to "Calidad del audio", "size" to "Tamaño del archivo", "path" to "Ubicación del archivo"
)

@Composable
private fun PickRow(label: String, on: Boolean, canUp: Boolean, canDown: Boolean, onUp: () -> Unit, onDown: () -> Unit, onToggle: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = on, onCheckedChange = null, modifier = Modifier.padding(horizontal = 8.dp))
        Text(label, Modifier.weight(1f), color = if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
        if (on) {
            IconButton(onClick = onUp, enabled = canUp) { Icon(Icons.Default.KeyboardArrowUp, "Subir") }
            IconButton(onClick = onDown, enabled = canDown) { Icon(Icons.Default.KeyboardArrowDown, "Bajar") }
        }
    }
}

/** Elegir qué datos se muestran y en qué orden (los elegidos arriba, con subir y bajar). */
@Composable
private fun FieldsDialog(title: String, allowed: List<String>, csv: String, onChange: (String) -> Unit, onClose: () -> Unit) {
    val sel = parseFields(csv, allowed)
    val rest = allowed.filter { it !in sel }
    AlertDialog(
        onDismissRequest = onClose, title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                sel.forEachIndexed { i, id ->
                    PickRow(FIELD_LABELS[id] ?: id, true, i > 0, i < sel.lastIndex,
                        onUp = { onChange(encodeFields(moveField(sel, id, -1))) }, onDown = { onChange(encodeFields(moveField(sel, id, 1))) },
                        onToggle = { onChange(encodeFields(toggleField(sel, id, allowed))) })
                }
                rest.forEach { id -> PickRow(FIELD_LABELS[id] ?: id, false, false, false, {}, {}, onToggle = { onChange(encodeFields(toggleField(sel, id, allowed))) }) }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Listo") } }
    )
}

/** Ocultar y ordenar las acciones del menú ⋮ de una canción. */
@Composable
private fun MenuDialog(onClose: () -> Unit) {
    val s = App.settings
    val all = SONG_MENU_ITEMS.map { it.first }
    val labels = SONG_MENU_ITEMS.toMap()
    val order = arrangeMenu(all, "", s.menuOrder)           // todas, en el orden elegido (las ocultas también)
    val hidden = s.menuHidden.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
    fun saveOrder(l: List<String>) { s.menuOrder = l.joinToString(",") }
    AlertDialog(
        onDismissRequest = onClose, title = { Text("Menú ⋮ de las canciones") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Tildá lo que querés ver y acomodalo con las flechas. Las acciones propias de una pantalla (como \"Quitar de esta lista\") solo aparecen donde corresponden.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                order.forEachIndexed { i, id ->
                    val on = id !in hidden
                    PickRow(labels[id] ?: id, on, i > 0, i < order.lastIndex,
                        onUp = { saveOrder(moveItem(order, i, i - 1)) }, onDown = { saveOrder(moveItem(order, i, i + 1)) },
                        onToggle = { s.menuHidden = (if (on) hidden + id else hidden - id).joinToString(",") })
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Listo") } }
    )
}

@Composable
fun SongsPage() {
    val s = App.settings
    var dlg by remember { mutableIntStateOf(0) }
    SectionTitle("Filas de la lista")
    SToggle("Miniatura en las filas", null, s.rowThumbs) { s.rowThumbs = it }
    SToggle("Nombre del álbum en las filas", null, s.rowAlbum) { s.rowAlbum = it }
    SToggle("Duración en las filas", null, s.rowDuration) { s.rowDuration = it }
    SToggle("Año en las filas", null, s.rowYear) { s.rowYear = it }
    SToggle("Género en las filas", null, s.rowGenre) { s.rowGenre = it }
    SToggle("Número de pista en las filas", null, s.rowTrackNo) { s.rowTrackNo = it }
    SToggle("Calidad en las filas", "Formato y bitrate", s.rowQuality) { s.rowQuality = it }
    SToggle("Efecto de canción sonando", "Barras animadas sobre la miniatura, ruedita al cargar y fila resaltada", s.nowPlayingFx) { s.nowPlayingFx = it }
    SectionTitle("Información de la canción")
    SRow("Datos que se ven en Información", parseFields(s.detailFields, DETAIL_FIELD_IDS).joinToString(" · ") { FIELD_LABELS[it] ?: it }.ifEmpty { "Ninguno" },
        Icons.Default.Info, onClick = { dlg = 1 })
    SRow("Datos bajo el título del reproductor", parseFields(s.playerInfo, PLAYER_INFO_IDS).joinToString(" · ") { FIELD_LABELS[it] ?: it }.ifEmpty { "Ninguno" },
        Icons.Default.PlayCircle, onClick = { dlg = 2 })
    SToggle("Marcar canciones importadas", "Un símbolo en las que vienen de otra app o de una carpeta", s.importMarker) { s.importMarker = it }
    Note("Los datos que no existen para una canción no se muestran, y lo que ya está guardado no se vuelve a pedir a internet.")
    SectionTitle("Portadas")
    SToggle("Sacar bordes al elegir una portada", "Barras negras o marcos lisos de las imágenes de la galería", s.coverAutoBorders) { s.coverAutoBorders = it }
    Note("Para recortar, ajustar o mejorar una portada: Editar datos → Editar portada. Siempre se puede volver a la portada anterior.")
    SectionTitle("Menú ⋮ de las canciones")
    SRow("Personalizar el menú ⋮", "Ocultar y ordenar las acciones", Icons.Default.Tune, onClick = { dlg = 3 })
    if (s.menuHidden.isNotEmpty() || s.menuOrder.isNotEmpty()) {
        SRow("Volver al menú original", null, Icons.Default.Refresh, onClick = { s.menuHidden = ""; s.menuOrder = ""; toast("Menú restablecido") })
    }
    when (dlg) {
        1 -> FieldsDialog("Datos que se ven en Información", DETAIL_FIELD_IDS, s.detailFields, { s.detailFields = it }, { dlg = 0 })
        2 -> FieldsDialog("Datos bajo el título del reproductor", PLAYER_INFO_IDS, s.playerInfo, { s.playerInfo = it }, { dlg = 0 })
        3 -> MenuDialog { dlg = 0 }
    }
}

// ---------------------------------------------------------------- Ahorro de datos y batería
private fun mb(b: Long): String = if (b <= 0) "0" else fmtSize(b)

@Composable
fun PowerPage() {
    val s = App.settings
    var days by remember { mutableIntStateOf(7) }
    var tick by remember { mutableIntStateOf(0) }
    var usage by remember { mutableStateOf<Map<String, Pair<Long, Long>>>(emptyMap()) }
    var month by remember { mutableLongStateOf(0L) }
    LaunchedEffect(days, tick) {
        withContext(Dispatchers.IO) {
            usage = DataMeter.summary(days)
            month = mobileTotal(DataMeter.summary(30))
        }
    }
    SectionTitle("Modo de consumo")
    SChoice("Modo de consumo", PowerMode.values().map { (it.label + " — " + it.summary) to it.id }, PowerMode.byId(s.powerMode).id) { s.powerMode = it }
    Note("El modo ajusta la calidad de audio e imágenes, las precargas, las animaciones y qué conexiones se permiten. Abajo podés cambiar cada función por separado.")
    SectionTitle("Reglas por función")
    NetFeature.values().forEach { f ->
        val auto = "Según el modo (ahora: " + modeRule(s.powerMode, f).label + ")"
        SChoice(f.label, listOf(auto to NetRule.AUTO, NetRule.ANY.label to NetRule.ANY, NetRule.WIFI.label to NetRule.WIFI, NetRule.NEVER.label to NetRule.NEVER),
            NetPolicy.userRule(f), hint = f.detail) { NetPolicy.setRule(f, it) }
    }
    Note("\"Solo con Wi-Fi\" significa sin datos móviles ni Wi-Fi con límite de datos. Lo que ya está en tu celular nunca usa internet.")
    SectionTitle("Datos móviles")
    SToggle("Mostrar los datos móviles gastados hoy en el reproductor", "Un contador discreto con lo que mide la app", s.dataBadge) { s.dataBadge = it }
    SChoice("Avisar al pasar este tope mensual de datos móviles", listOf("Sin aviso" to 0, "500 MB" to 500, "1 GB" to 1024, "2 GB" to 2048, "5 GB" to 5120, "10 GB" to 10240), s.dataWarnMb,
        hint = "\"Mensual\" son los últimos 30 días") { s.dataWarnMb = it }
    if (s.dataWarnMb > 0) {
        val over = overDataLimit(s.dataWarnMb, month)
        SRow("Datos móviles en los últimos 30 días", fmtSize(month) + " de " + s.dataWarnMb + " MB" + if (over) " · superaste el tope" else "", Icons.Default.DataUsage)
    }
    SectionTitle("Consumo real")
    SChoice("Período del consumo", listOf("Hoy" to 1, "Últimos 7 días" to 7, "Últimos 30 días" to 30), days) { days = it }
    val rows = usage.filterKeys { it != "_total" }.entries.sortedByDescending { it.value.first + it.value.second }
    if (rows.isEmpty()) Note("Todavía no hay mediciones en este período. Se anotan solas a medida que usás internet.")
    rows.forEach { (id, v) ->
        SRow(NetFeature.byId(id)?.label ?: id, "Datos móviles: ${mb(v.first)} · Wi-Fi: ${mb(v.second)}")
    }
    usage["_total"]?.let { SRow("Total medido por Android para Arcadia", "Datos móviles: ${mb(it.first)} · Wi-Fi: ${mb(it.second)}") }
    Note("Cada función suma lo que pasa por la capa de red de la app; las descargas se anotan con el tamaño del archivo. El total de Android incluye además lo que usa el motor de descarga por su cuenta, así que puede ser mayor. Son mediciones aproximadas, no una factura.")
    SRow("Borrar el registro de consumo", "Se guardan 62 días, solo números", Icons.Default.Delete, onClick = { DataMeter.reset(); tick++; toast("Registro borrado") })
}

// ---------------------------------------------------------------- Privacidad y conexiones
@Composable
fun PrivacyPage() {
    val s = App.settings
    var confirm by remember { mutableStateOf(false) }
    SectionTitle("Todo junto")
    Note("Tu biblioteca funciona sin conexiones: lo que ya está en el celular se reproduce, se ordena y se busca sin internet. Abajo está cada conexión que la app puede hacer, con qué servicio habla, qué le envía y para qué. Cada una se puede apagar.")
    SRow("Apagar todas las conexiones externas", "Usá la biblioteca sin internet", Icons.Default.CloudOff, onClick = {
        NetFeature.values().forEach { NetPolicy.setRule(it, NetRule.NEVER) }; toast("Conexiones apagadas")
    })
    SRow("Volver a las reglas del modo de consumo", "Deja cada conexión como la define el modo", Icons.Default.Refresh, onClick = { s.netRules = ""; toast("Listo") })
    SectionTitle("Conexiones a internet")
    NetFeature.values().forEach { f ->
        val d = disclosureFor(f)
        SToggle(f.label, "Con: ${d.servers}\nSe envía: ${d.sends}\nPara: ${d.purpose}", NetPolicy.enabled(f)) { NetPolicy.setEnabled(f, it) }
    }
    Note("Arcadia no usa cuentas ni tiene servidores propios: todo va directo desde tu celular a esos servicios, que ven la dirección IP de tu conexión.")
    SectionTitle("Lo que se guarda en tu celular")
    LOCAL_STORAGE_NOTES.forEach { Note("• $it") }
    SToggle("Guardar el historial detallado de reproducciones", "Con fecha; lo usan las estadísticas y Arcadia Froom. Apagado: solo se cuentan las reproducciones, sin fecha.", s.logHistory) { s.logHistory = it }
    SRow("Borrar el historial detallado", "Estadísticas y resúmenes con fecha", Icons.Default.Delete, onClick = { confirm = true })
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false }, title = { Text("¿Borrar el historial detallado?") },
        text = { Text("Se borra el registro con fecha de lo que escuchaste (estadísticas y resúmenes). Tus canciones, listas y favoritas no se tocan.") },
        confirmButton = { TextButton(onClick = { confirm = false; App.scope.launch { withContext(Dispatchers.IO) { App.db.dao().clearLog() }; toast("Historial borrado") } }) { Text("Borrar") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancelar") } }
    )
}


// ---------------------------------------------------------------- Gestos y vibración
@Composable
fun GesturesPage() {
    val s = App.settings
    var on by remember { mutableStateOf(s.swipeEnabled) }
    var hon by remember { mutableStateOf(s.hapticOn) }
    var off by remember { mutableStateOf(s.hapticOff) }
    val acts = SwipeAct.ALL.map { (id, label) -> label to id }
    SectionTitle("Deslizar una canción")
    SToggle("Deslizar canciones", "Al deslizar una fila pasa lo que elijas abajo. Apagado: no pasa nada", on) { on = it; s.swipeEnabled = it }
    SChoice("Deslizar hacia la derecha", acts, s.swipeRight) { s.swipeRight = it }
    SChoice("Deslizar hacia la izquierda", acts, s.swipeLeft) { s.swipeLeft = it }
    Note("Cada lado puede hacer algo distinto o nada. Si una acción no sirve en esa fila (por ejemplo \"Quitar de esta lista\" fuera de una lista), ese lado no se desliza. " +
        "Si además tenés activado \"Deslizar para cambiar de pestaña\", en las filas ganan estos gestos: elegí \"Nada\" en un lado para que ese sentido siga cambiando de pestaña.")
    SectionTitle("Vibración (respuesta háptica)")
    SToggle("Vibrar al tocar", "Interruptor general de todas las vibraciones de abajo", hon) { hon = it; s.hapticOn = it }
    SChoice("Intensidad de la vibración", listOf("Suave" to "light", "Media" to "medium", "Fuerte" to "strong"), s.hapticStrength) { s.hapticStrength = it }
    HapticAreas.ALL.forEach { (id, label, desc) ->
        SToggle(label, desc, hon && id !in parseAreas(off)) { v -> off = toggleArea(off, id, v); s.hapticOff = off }
    }
    SRow("Probar la vibración", "Vibra una vez con la intensidad elegida", Icons.Default.Vibration, onClick = { Haptics.test() })
    Note("Las vibraciones son pulsos muy cortos y solo ocurren cuando tocás: no gastan batería de forma apreciable. Si el celular tiene la vibración del sistema apagada, puede que no se sientan.")
}

// ---------------------------------------------------------------- Nombres
@Composable
fun NamesPage() {
    var edit by remember { mutableStateOf<VocabTerm?>(null) }
    val custom = Vocab.custom()
    SectionTitle("Nombres de la app")
    Note("Cambiá cómo se llaman las cosas: por ejemplo \"lista\" por \"playlist\" o \"Favoritas\" por \"Me gusta\". " +
        "Cambia solo lo que se ve en la app: tus canciones, listas y álbumes no se tocan. Se aplica a pestañas, menús, avisos, títulos y diálogos; " +
        "algún texto suelto puede conservar el nombre original.")
    VocabDefs.ALL.forEach { t ->
        val c = custom[t.id]
        val now = if (c == null) "Original: ${t.default}" else "Ahora: ${c.first}" + (if (c.second.isNotBlank()) " · plural: ${c.second}" else "")
        SRow(t.label, now, Icons.Default.Edit, onClick = { edit = t })
    }
    SRow("Volver a los nombres originales", "Quita todos los cambios de arriba", Icons.Default.Restore, onClick = { Vocab.resetAll(); toast("Nombres originales") })
    edit?.let { t ->
        val c = custom[t.id]
        var sing by remember(t.id) { mutableStateOf(c?.first ?: "") }
        var plur by remember(t.id) { mutableStateOf(c?.second ?: "") }
        AlertDialog(
            onDismissRequest = { edit = null },
            title = { Text(t.label) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Original: ${t.default}" + if (t.defaultPlural != t.default) " (plural: ${t.defaultPlural})" else "", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(sing, { sing = it.take(30) }, singleLine = true, label = { Text("Nombre nuevo") })
                    OutlinedTextField(plur, { plur = it.take(30) }, singleLine = true, label = { Text("Plural (si lo dejás vacío se arma solo)") })
                }
            },
            confirmButton = { TextButton(onClick = { Vocab.set(t.id, sing, plur); edit = null }) { Text("Guardar") } },
            dismissButton = {
                Row {
                    if (c != null) TextButton(onClick = { Vocab.set(t.id, "", ""); edit = null }) { Text("Original") }
                    TextButton(onClick = { edit = null }) { Text("Cancelar") }
                }
            }
        )
    }
}


/** Arcadia Froom: tus resúmenes como historias, el video, los avisos y tus datos (todo queda en tu celular). */
@Composable
fun FroomPage() {
    val s = App.settings
    val scope = rememberCoroutineScope()
    var show by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    var auto by remember { mutableStateOf(s.froomAutoplay) }
    var reduce by remember { mutableStateOf(s.froomReduce) }
    var notify by remember { mutableStateOf(s.froomNotify) }
    var logOn by remember { mutableStateOf(s.logHistory) }
    val notifPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val csv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) scope.launch {
            val n = withContext(Dispatchers.IO) {
                runCatching {
                    val rows = App.db.dao().logAll().map { HistoryRow(it.playedAt, it.title, it.artist, it.album, it.durationSec, it.videoId) }
                    App.instance.contentResolver.openOutputStream(uri)!!.use { it.write(historyCsv(rows).toByteArray(Charsets.UTF_8)) }
                    rows.size
                }.getOrDefault(-1)
            }
            toast(if (n >= 0) "Historial exportado ($n reproducciones)" else "No se pudo exportar el historial")
        }
    }
    SectionTitle("Ver mi resumen")
    SRow("Abrir Arcadia Froom", "Semana, mes, año o siempre, como historias que podés guardar, compartir o pasar a video", Icons.Default.AutoAwesome, onClick = { show = true })
    if (show) FroomDialog(FroomPeriod.MONTH) { show = false }
    SectionTitle("Cómo se ve")
    SToggle("Pasar las historias solas", "Cada una dura unos segundos; mantené apretado para pausar. Apagado: pasás tocando", auto) { auto = it; s.froomAutoplay = it }
    SToggle("Reducir el movimiento", "Sin pasar solas y sin fundidos, ni en pantalla ni en el video. También se reduce si apagaste las animaciones del sistema o usás el ahorro máximo", reduce) { reduce = it; s.froomReduce = it }
    SChoice("Calidad del video", listOf("720 × 1280 (más liviano)" to 720, "1080 × 1920 (más nítido)" to 1080), s.froomRes,
        "Video vertical sin sonido. Si tu celular no lo puede crear en 1080, probá con 720.") { s.froomRes = it }
    SectionTitle("Avisos")
    SToggle("Avisarme cuando hay un resumen nuevo", "El del mes y el del año. Solo aparece mientras la app está abierta o suena música: no hay tareas en segundo plano, para cuidar la batería", notify) {
        notify = it; s.froomNotify = it
        if (it && Build.VERSION.SDK_INT >= 33) notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    SectionTitle("Mis datos")
    Note("Froom usa solo el historial detallado que se guarda en tu celular. No hay cuentas ni se envía nada a internet.")
    SToggle("Registrar mis reproducciones", "Con fecha, para estadísticas y Froom. Apagado: no hay datos para armar resúmenes nuevos", logOn) { logOn = it; s.logHistory = it }
    SRow("Exportar mi historial", "Un archivo CSV con fecha, canción y artista", Icons.Default.Upload, onClick = { csv.launch("historial_arcadia.csv") })
    SRow("Borrar el historial de Froom", "Se borra el registro con fecha; tus canciones y listas no se tocan", Icons.Default.Delete, onClick = { confirm = true })
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false }, title = { Text("¿Borrar el historial?") },
        text = { Text("Los resúmenes de Froom y las estadísticas con fecha quedan en cero. Esto no se puede deshacer; si querés conservarlo, exportalo antes.") },
        confirmButton = { TextButton(onClick = { confirm = false; scope.launch { withContext(Dispatchers.IO) { App.db.dao().clearLog() }; toast("Historial borrado") } }) { Text("Borrar") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancelar") } }
    )
}
