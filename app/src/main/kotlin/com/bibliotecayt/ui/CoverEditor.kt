package com.bibliotecayt.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.bibliotecayt.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * Editor de portadas: sacar bordes, recortar (zoom y posición), ajustar brillo/contraste/saturación,
 * "Mejorar" automático, vista previa antes/después, guardar en una canción o en todo el álbum
 * y volver a la portada anterior. Todo pasa en el celular; no usa internet.
 */
@Composable
fun CoverEditorDialog(t0: Track, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val all by Store.music.collectAsState()
    val t = all?.firstOrNull { it.id == t0.id } ?: t0

    var bmp by remember { mutableStateOf<Bitmap?>(null) }
    var loaded by remember { mutableStateOf(false) }
    var borders by remember { mutableStateOf<CropRect?>(null) }       // contenido sin bordes (null = no se encontraron)
    var enhance by remember { mutableStateOf(CoverAdjust()) }
    var trim by remember { mutableStateOf(false) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var cx by remember { mutableFloatStateOf(0.5f) }
    var cy by remember { mutableFloatStateOf(0.5f) }
    var adj by remember { mutableStateOf(CoverAdjust()) }
    var showOriginal by remember { mutableStateOf(false) }
    var wholeAlbum by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }

    LaunchedEffect(t0.id) {
        val b = Covers.load(t0.thumbPath)
        if (b != null) {
            val found = withContext(Dispatchers.Default) {
                val (px, w, h) = Covers.pixelsOf(b, 400)
                val r = scaleRect(detectBorders(px, w, h), w, h, b.width, b.height)
                Pair(if (r.isFull(b.width, b.height)) null else r, autoEnhance(px, w, h))
            }
            borders = found.first; enhance = found.second; trim = found.first != null
        }
        bmp = b
        loaded = true
    }

    val albumTracks = remember(all, t0.id) {
        val list = all.orEmpty().filter { sameAlbum(it.artist, it.album, t0.artist, t0.album) }
        if (list.size > 1) list else emptyList()
    }
    val targets = if (wholeAlbum && albumTracks.isNotEmpty()) albumTracks else listOf(t)
    val canRestore = targets.any { it.thumbOrig != null }

    val img = remember(bmp) { bmp?.asImageBitmap() }
    fun cropNow(): CropRect {
        val b = bmp ?: return CropRect(0, 0, 0, 0)
        val content = if (trim) borders ?: CropRect(0, 0, b.width, b.height) else CropRect(0, 0, b.width, b.height)
        return squareCropIn(content, zoom, cx, cy)
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Editar portada") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val b = bmp
                if (!loaded) {
                    Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                } else if (b == null || img == null) {
                    Text("Esta canción no tiene portada para editar. Elegí una imagen con “Cambiar portada” en Editar datos.")
                } else {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Canvas(
                            Modifier.fillMaxWidth(0.75f).aspectRatio(1f)
                                .clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant)
                        ) {
                            if (showOriginal) {
                                val k = minOf(size.width / b.width, size.height / b.height)
                                val dw = (b.width * k).roundToInt().coerceAtLeast(1)
                                val dh = (b.height * k).roundToInt().coerceAtLeast(1)
                                drawImage(img, dstOffset = IntOffset(((size.width - dw) / 2).roundToInt(), ((size.height - dh) / 2).roundToInt()), dstSize = IntSize(dw, dh))
                            } else {
                                val c = cropNow()
                                val side = size.minDimension.roundToInt().coerceAtLeast(1)
                                drawImage(
                                    img, srcOffset = IntOffset(c.left, c.top), srcSize = IntSize(c.width.coerceAtLeast(1), c.height.coerceAtLeast(1)),
                                    dstSize = IntSize(side, side),
                                    colorFilter = if (adj.isIdentity) null else ColorFilter.colorMatrix(ColorMatrix(coverColorMatrix(adj)))
                                )
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                        FilterChip(selected = showOriginal, onClick = { showOriginal = !showOriginal }, label = { Text(if (showOriginal) "Viendo el original" else "Ver el original") })
                    }
                    val minSide = minOf(b.width, b.height)
                    if (minSide < 300) Text("La imagen es chica (${b.width}×${b.height} px): se va a ver borrosa en pantallas grandes.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)

                    SectionTitle("Recorte")
                    val found = borders
                    if (found != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Switch(checked = trim, onCheckedChange = { trim = it })
                            Text("Sacar los bordes lisos", Modifier.padding(start = 10.dp), style = MaterialTheme.typography.bodyMedium)
                        }
                        Text("Se encontraron bordes de color liso; en la vista previa ya están sacados.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        Text("No se encontraron bordes lisos.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    EditSlider("Acercar", zoom, 1f..4f, "×" + "%.1f".format(zoom)) { zoom = it }
                    EditSlider("Mover a los costados", cx, 0f..1f, "${(cx * 100).roundToInt()} %") { cx = it }
                    EditSlider("Mover arriba / abajo", cy, 0f..1f, "${(cy * 100).roundToInt()} %") { cy = it }

                    SectionTitle("Ajustes")
                    EditSlider("Brillo", adj.brightness, -1f..1f, pct(adj.brightness)) { adj = adj.copy(brightness = it) }
                    EditSlider("Contraste", adj.contrast, -1f..1f, pct(adj.contrast)) { adj = adj.copy(contrast = it) }
                    EditSlider("Saturación", adj.saturation, -1f..1f, pct(adj.saturation)) { adj = adj.copy(saturation = it) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { adj = enhance }, enabled = !enhance.isIdentity) { Text("Mejorar") }
                        OutlinedButton(onClick = { adj = CoverAdjust(); zoom = 1f; cx = 0.5f; cy = 0.5f; trim = borders != null }) { Text("Restablecer") }
                    }
                    if (enhance.isIdentity) Text("Esta imagen ya está equilibrada: “Mejorar” no le cambiaría nada.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

                    if (albumTracks.isNotEmpty()) {
                        SectionTitle("Aplicar a")
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(selected = !wholeAlbum, onClick = { wholeAlbum = false }, label = { Text("Esta canción") })
                            FilterChip(selected = wholeAlbum, onClick = { wholeAlbum = true }, label = { Text("Todo el álbum (${albumTracks.size})") })
                        }
                    }
                    if (canRestore) {
                        TextButton(enabled = !busy, onClick = {
                            busy = true
                            scope.launch {
                                val n = Covers.restoreOriginal(targets)
                                toast(if (n > 0) "Portada anterior recuperada" else "No había una portada anterior")
                                busy = false
                                if (n > 0) onDismiss()
                            }
                        }) { Text("Volver a la portada anterior") }
                    }
                }
            }
        },
        confirmButton = {
            val src = bmp
            if (src != null) TextButton(enabled = !busy, onClick = {
                busy = true
                val crop = cropNow(); val a = adj; val list = targets
                scope.launch {
                    val out = withContext(Dispatchers.Default) { Covers.render(src, crop, a) }
                    val n = Covers.saveEdited(list, out)
                    toast(if (n > 1) "Portada guardada en $n canciones" else if (n == 1) "Portada guardada" else "No se pudo guardar la portada")
                    busy = false
                    if (n > 0) onDismiss()
                }
            }) { Text(if (busy) "Guardando…" else "Guardar") }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text("Cancelar") } }
    )
}

private fun pct(v: Float): String = (if (v > 0f) "+" else "") + (v * 100).roundToInt() + " %"

@Composable
private fun EditSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, valueText: String, onChange: (Float) -> Unit) {
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.labelLarge)
            Text(valueText, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Slider(value = value, onValueChange = onChange, valueRange = range)
    }
}
