package com.bibliotecayt.ui

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.bibliotecayt.App
import com.bibliotecayt.data.NetPolicy
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.CloudOff
import com.bibliotecayt.data.UiState
import com.bibliotecayt.data.SYS_DOWNLOADED
import com.bibliotecayt.data.Nav
import com.bibliotecayt.data.PHOTO_FOCUS_Y
import com.bibliotecayt.data.PhotoFit
import com.bibliotecayt.data.artistInitial
import com.bibliotecayt.data.photoFit
import com.bibliotecayt.data.scaledMs
import java.io.File

fun pathModel(p: String?): Any? = p?.let { File(it) }

@Composable
fun Cover(model: Any?, modifier: Modifier = Modifier, radius: Dp = App.settings.cornerRadius.dp) {
    AsyncImage(
        model = model, contentDescription = null, contentScale = ContentScale.Crop,
        modifier = modifier.clip(RoundedCornerShape(radius)).background(MaterialTheme.colorScheme.surfaceVariant)
    )
}

/**
 * Foto de una PERSONA (artista) en círculo o miniatura: siempre llena el marco (sin bandas ni bordes), anclada arriba
 * para no cortar la cabeza y sin deformar. Ver data/PhotoFrame.kt.
 */
@Composable
fun PersonPhoto(model: Any?, modifier: Modifier = Modifier, radius: Dp = 500.dp) {
    var aspect by remember(model) { mutableFloatStateOf(1f) }
    val fit = photoFit(aspect)
    AsyncImage(
        model = model, contentDescription = null,
        contentScale = ContentScale.Crop,
        alignment = androidx.compose.ui.BiasAlignment(0f, if (fit == PhotoFit.CROP_TOP) PHOTO_FOCUS_Y else 0f),
        onSuccess = { st -> val w = st.painter.intrinsicSize.width; val h = st.painter.intrinsicSize.height; if (w > 0f && h > 0f && !w.isInfinite() && !h.isInfinite()) aspect = w / h },
        modifier = modifier.clip(RoundedCornerShape(radius))
    )
}

/** Foto real del artista; mientras no la hay (o si no existe) muestra su inicial, nunca la portada de un álbum. */
@Composable
fun ArtistAvatar(url: String?, name: String, modifier: Modifier = Modifier) {
    if (!url.isNullOrBlank()) {
        PersonPhoto(url, modifier.background(MaterialTheme.colorScheme.surfaceVariant, androidx.compose.foundation.shape.CircleShape))
    } else {
        Box(
            modifier.clip(androidx.compose.foundation.shape.CircleShape).background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center
        ) { Text(artistInitial(name), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable
fun rowThumb(): Dp = when (App.settings.density) { "compact" -> 40.dp; "comfy" -> 56.dp; else -> 48.dp }

@Composable
fun rowVPad(): Dp = when (App.settings.density) { "compact" -> 3.dp; "comfy" -> 10.dp; else -> 6.dp }

/** Duración de una animación según la velocidad elegida en Ajustes (0 = sin animación) y el modo de consumo. */
fun animMs(baseMs: Int): Int = scaledMs(baseMs, App.settings.animScale, NetPolicy.reduceVisuals())

/** Toque normal + mantener apretado. */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.tap(onClick: () -> Unit, onLong: (() -> Unit)? = null): Modifier =
    combinedClickable(onClick = onClick, onLongClick = onLong)

fun shareText(ctx: Context, text: String) {
    ctx.startActivity(
        Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    )
}

@Composable
fun SearchField(value: String, onChange: (String) -> Unit, hint: String, onSearch: (() -> Unit)? = null) {
    OutlinedTextField(
        value = value, onValueChange = onChange, singleLine = true, placeholder = { Text(hint) },
        leadingIcon = { Icon(Icons.Default.Search, null) },
        trailingIcon = { if (value.isNotEmpty()) IconButton(onClick = { onChange("") }) { Icon(Icons.Default.Clear, "Borrar") } },
        keyboardOptions = KeyboardOptions(imeAction = if (onSearch != null) ImeAction.Search else ImeAction.Done),
        keyboardActions = KeyboardActions(onSearch = { onSearch?.invoke() }),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)
    )
}

@Composable
fun EmptyHint(text: String) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Text(text, textAlign = androidx.compose.ui.text.style.TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ---------- menú de acciones (mantener apretado o ⋮) ----------
data class Act(val label: String, val icon: ImageVector, val danger: Boolean = false, val run: () -> Unit)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActionSheet(title: String, subtitle: String?, cover: Any?, acts: List<Act>, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (cover != null) { Cover(cover, Modifier.size(48.dp), 8.dp); Spacer(Modifier.width(12.dp)) }
                Column(Modifier.weight(1f)) {
                    Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                    if (subtitle != null) Text(subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            HorizontalDivider()
            acts.forEach { a ->
                val tint = if (a.danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                Row(
                    Modifier.fillMaxWidth().clickable { onDismiss(); a.run() }.padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(a.icon, null, tint = tint)
                    Spacer(Modifier.width(16.dp))
                    Text(v(a.label), color = if (a.danger) MaterialTheme.colorScheme.error else Color.Unspecified)
                }
            }
        }
    }
}

@Composable
fun ConfirmDialog(title: String, text: String, confirm: String, onDismiss: () -> Unit, onOk: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text(title) }, text = { Text(text) },
        confirmButton = { TextButton(onClick = { onDismiss(); onOk() }) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

@Composable
fun TextInputDialog(title: String, initial: String, confirm: String, onDismiss: () -> Unit, onOk: (String) -> Unit) {
    var v by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text(title) },
        text = { OutlinedTextField(v, { v = it }, singleLine = true, label = { Text("Nombre") }) },
        confirmButton = { TextButton(onClick = { if (v.isNotBlank()) onOk(v.trim()) }) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

@Composable
fun SectionTitle(text: String) {
    Text(v(text), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 6.dp))
}

// ---------- piezas compartidas v5 ----------
/** Ids de video con descarga en curso (lo junta AppRoot una sola vez; las filas solo lo leen). */
val LocalActiveIds = androidx.compose.runtime.compositionLocalOf<Set<String>> { emptySet() }

/** Ids de canciones que vinieron de otro lado (Spotify, una carpeta...). Se calcula una vez en AppRoot. */
val LocalImported = androidx.compose.runtime.compositionLocalOf<Set<String>> { emptySet() }

/** Selección múltiple de canciones (mantener apretado o el botón de seleccionar). */
class Selection {
    var active by mutableStateOf(false); private set
    val ids = androidx.compose.runtime.mutableStateListOf<String>()
    fun start(id: String) { Haptics.fire("select", "click"); active = true; if (id !in ids) ids.add(id) }
    fun toggle(id: String) { Haptics.fire("select"); if (id in ids) ids.remove(id) else ids.add(id); if (ids.isEmpty()) active = false }
    fun clear() { ids.clear(); active = false }
    fun selectAll(all: List<String>) { ids.clear(); ids.addAll(all); active = all.isNotEmpty() }
    fun begin() { active = true }
}

fun fmtDate(ms: Long): String =
    if (ms <= 0L) "—" else java.text.SimpleDateFormat("d MMM yyyy, HH:mm", java.util.Locale("es", "AR")).format(java.util.Date(ms))


/** Abre la lista «Descargadas» (pestaña Listas). */
fun openDownloaded() {
    UiState.playlistId = SYS_DOWNLOADED
    Nav.request = "lists"
}

/** Pantalla para lo que necesita internet cuando no hay conexión: explica y lleva a lo que sí funciona. */
@Composable
fun OfflinePanel(title: String, text: String) {
    Column(Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Icon(Icons.Default.CloudOff, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(16.dp))
        Text(title, style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(6.dp))
        Text(text, textAlign = androidx.compose.ui.text.style.TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(20.dp))
        FilledTonalButton(onClick = { openDownloaded() }) {
            Icon(Icons.Default.DownloadDone, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Ver mis descargadas")
        }
        TextButton(onClick = { com.bibliotecayt.data.Connectivity.refresh() }) { Text("Reintentar") }
    }
}
