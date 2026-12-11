package com.bibliotecayt.ui

import android.content.Intent
import android.graphics.*
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.bibliotecayt.App
import com.bibliotecayt.data.*
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val DAY = 24L * 3600_000L

/** Junta los datos del resumen para un período (por calendario; los mismos datos que "Más reproducidas"). */
suspend fun wrappedFor(fp: FroomPeriod): WrappedData = withContext(Dispatchers.IO) {
    val dao = App.db.dao()
    val range = froomRange(fp, System.currentTimeMillis())
    val log = if (range == null) dao.logAll() else dao.logBetween(range.first, range.second)
    val aggs = if (range == null) aggregatePlayed(dao.playedOnce(), Store.library.value ?: emptyList()) else aggregateLog(log)
    buildWrapped(if (fp == FroomPeriod.ALL) Period.ALL else Period.MONTH, aggs, log, label = fp.label)
}

/**
 * Carteles para compartir (1080×1920, como una historia). Se dibujan con Canvas, sin depender de la pantalla.
 * Son: resumen, canción n.º 1, top canciones, top artistas, top álbumes, hora favorita y cierre.
 */
object WrappedRender {
    const val W = 1080
    const val H = 1920

    // degradados de la identidad Arcadia: violetas apagados y coral sobre el fondo noche
    private val palettes = listOf(
        0xFF6B5FB5.toInt() to 0xFF0F0E1A.toInt(),
        0xFFE5603A.toInt() to 0xFF3A1D5C.toInt(),
        0xFF8A86AB.toInt() to 0xFF1A1830.toInt(),
        0xFF4B4783.toInt() to 0xFF0F0E1A.toInt(),
        0xFFD9573A.toInt() to 0xFF2C1446.toInt(),
        0xFF5A55A0.toInt() to 0xFF3A1D5C.toInt(),
        0xFF2C2A47.toInt() to 0xFF0F0E1A.toInt()
    )

    private fun paint(size: Float, color: Int = Color.WHITE, bold: Boolean = false, align: Paint.Align = Paint.Align.LEFT) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size; this.color = color; textAlign = align
        typeface = if (bold) Typeface.create(Typeface.DEFAULT, Typeface.BOLD) else Typeface.DEFAULT
    }

    private fun fit(text: String, p: Paint, maxW: Float): String {
        if (p.measureText(text) <= maxW) return text
        var s = text
        while (s.isNotEmpty() && p.measureText("$s…") > maxW) s = s.dropLast(1)
        return "$s…"
    }

    private fun background(c: Canvas, idx: Int) {
        val (a, b) = palettes[idx % palettes.size]
        val p = Paint().apply { shader = LinearGradient(0f, 0f, W * 0.4f, H.toFloat(), a, b, Shader.TileMode.CLAMP) }
        c.drawRect(0f, 0f, W.toFloat(), H.toFloat(), p)
        val soft = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(28, 255, 255, 255) }
        c.drawCircle(W * 0.95f, H * 0.12f, 420f, soft)
        c.drawCircle(W * 0.05f, H * 0.88f, 360f, soft)
    }

    private fun header(c: Canvas, d: WrappedData, title: String) {
        c.drawText("TU RESUMEN · ${d.label.uppercase()}", W / 2f, 150f, paint(38f, Color.argb(220, 255, 255, 255), true, Paint.Align.CENTER))
        c.drawText(title, W / 2f, 280f, paint(78f, Color.WHITE, true, Paint.Align.CENTER))
    }

    private fun footer(c: Canvas) {
        c.drawText("Arcadia", W / 2f, H - 90f, paint(40f, Color.argb(200, 255, 255, 255), true, Paint.Align.CENTER))
    }

    private fun drawCover(c: Canvas, bmp: Bitmap?, x: Float, y: Float, size: Float, circle: Boolean = false, radius: Float = 36f) {
        val rect = RectF(x, y, x + size, y + size)
        val path = Path().apply { if (circle) addCircle(x + size / 2, y + size / 2, size / 2, Path.Direction.CW) else addRoundRect(rect, radius, radius, Path.Direction.CW) }
        c.save()
        c.clipPath(path)
        if (bmp != null) {
            val side = minOf(bmp.width, bmp.height)
            val src = Rect((bmp.width - side) / 2, (bmp.height - side) / 2, (bmp.width + side) / 2, (bmp.height + side) / 2)
            c.drawBitmap(bmp, src, rect, Paint(Paint.FILTER_BITMAP_FLAG))
        } else c.drawRect(rect, Paint().apply { color = Color.argb(60, 255, 255, 255) })
        c.restore()
    }

    private fun newCard(idx: Int): Pair<Bitmap, Canvas> {
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        background(c, idx)
        return bmp to c
    }

    private fun numberText(n: Int) = "%,d".format(java.util.Locale("es", "AR"), n)

    private fun intro(d: WrappedData): Bitmap {
        val (bmp, c) = newCard(0)
        header(c, d, "Escuchaste")
        val hours = d.totalSeconds / 3600.0
        val big: String; val unit: String
        if (hours >= 1.0) { big = if (hours >= 10) "%d".format(hours.toInt()) else "%.1f".format(java.util.Locale.US, hours); unit = if (hours.toInt() == 1 && hours < 2) "hora de música" else "horas de música" }
        else { big = (d.totalSeconds / 60).toString(); unit = "minutos de música" }
        c.drawText(big, W / 2f, 900f, paint(380f, Color.WHITE, true, Paint.Align.CENTER))
        c.drawText(unit, W / 2f, 1010f, paint(64f, Color.WHITE, false, Paint.Align.CENTER))
        val small = paint(46f, Color.argb(235, 255, 255, 255), false, Paint.Align.CENTER)
        c.drawText("${numberText(d.totalPlays)} reproducciones", W / 2f, 1290f, small)
        c.drawText("${numberText(d.distinctSongs)} canciones distintas", W / 2f, 1370f, small)
        c.drawText("${numberText(d.distinctArtists)} artistas", W / 2f, 1450f, small)
        footer(c)
        return bmp
    }

    private fun topSong(d: WrappedData, cover: Bitmap?): Bitmap? {
        val s = d.topSong ?: return null
        val (bmp, c) = newCard(1)
        header(c, d, "Tu canción n.º 1")
        val size = 760f
        drawCover(c, cover, (W - size) / 2, 420f, size)
        val t = paint(66f, Color.WHITE, true, Paint.Align.CENTER)
        c.drawText(fit(s.title, t, W - 140f), W / 2f, 1330f, t)
        val a = paint(48f, Color.argb(230, 255, 255, 255), false, Paint.Align.CENTER)
        c.drawText(fit(s.artist, a, W - 140f), W / 2f, 1405f, a)
        c.drawText("${numberText(s.plays)} reproducciones", W / 2f, 1520f, paint(54f, Color.WHITE, true, Paint.Align.CENTER))
        footer(c)
        return bmp
    }

    private fun list(d: WrappedData, idx: Int, title: String, items: List<TopItem>, covers: List<Bitmap?>, circle: Boolean, unit: String): Bitmap? {
        if (items.isEmpty()) return null
        val (bmp, c) = newCard(idx)
        header(c, d, title)
        val n = minOf(5, items.size)
        val name = paint(52f, Color.WHITE, true)
        val sub = paint(38f, Color.argb(220, 255, 255, 255))
        val num = paint(70f, Color.argb(240, 255, 255, 255), true, Paint.Align.CENTER)
        val cnt = paint(40f, Color.WHITE, true, Paint.Align.RIGHT)
        for (i in 0 until n) {
            val y = 400f + i * 245f
            c.drawText("${i + 1}", 80f, y + 125f, num)
            drawCover(c, covers.getOrNull(i), 150f, y, 190f, circle, 28f)
            val tx = 370f
            val maxW = W - tx - 60f - 130f
            c.drawText(fit(items[i].name, name, maxW), tx, y + 85f, name)
            val line2 = items[i].sub
            if (!line2.isNullOrBlank()) c.drawText(fit(line2, sub, maxW), tx, y + 140f, sub)
            c.drawText("${numberText(items[i].plays)}", W - 60f, y + 85f, cnt)
            c.drawText(unit, W - 60f, y + 135f, paint(30f, Color.argb(200, 255, 255, 255), false, Paint.Align.RIGHT))
        }
        footer(c)
        return bmp
    }

    private fun timeCard(d: WrappedData): Bitmap? {
        if (d.peakHour < 0) return null
        val (bmp, c) = newCard(5)
        header(c, d, "Tu momento")
        val h = d.peakHour
        c.drawText("%02d:00".format(h), W / 2f, 880f, paint(300f, Color.WHITE, true, Paint.Align.CENTER))
        val momento = when (h) { in 5..11 -> "Sos de mañana"; in 12..18 -> "Sos de tarde"; in 19..23 -> "Sos de noche"; else -> "Sos de madrugada" }
        c.drawText(momento, W / 2f, 1010f, paint(64f, Color.WHITE, false, Paint.Align.CENTER))
        c.drawText("Es la hora en que más música escuchaste", W / 2f, 1090f, paint(40f, Color.argb(220, 255, 255, 255), false, Paint.Align.CENTER))
        c.drawText("${d.activeDays} ${if (d.activeDays == 1) "día" else "días"} con música", W / 2f, 1400f, paint(60f, Color.WHITE, true, Paint.Align.CENTER))
        footer(c)
        return bmp
    }

    private fun outro(d: WrappedData): Bitmap {
        val (bmp, c) = newCard(6)
        c.drawText("¡Gracias por escuchar!", W / 2f, 880f, paint(86f, Color.WHITE, true, Paint.Align.CENTER))
        c.drawText(d.label, W / 2f, 990f, paint(54f, Color.argb(230, 255, 255, 255), false, Paint.Align.CENTER))
        footer(c)
        return bmp
    }

    suspend fun render(d: WrappedData): List<Bitmap> = withContext(Dispatchers.Default) {
        val songCover = Covers.load(d.topSong?.thumb)
        val songCovers = d.topSongs.take(5).map { Covers.load(it.thumb) }
        val artistCovers = d.topArtists.take(5).map { Covers.load(it.thumb) }
        val albumCovers = d.topAlbums.take(5).map { Covers.load(it.thumb) }
        listOfNotNull(
            intro(d),
            topSong(d, songCover),
            list(d, 2, "Tus canciones", d.topSongs, songCovers, false, "reprod."),
            list(d, 3, "Tus artistas", d.topArtists, artistCovers, true, "reprod."),
            list(d, 4, "Tus álbumes", d.topAlbums, albumCovers, false, "reprod."),
            timeCard(d),
            outro(d)
        )
    }
}

/** Compatibilidad: abre el resumen con el período de "Más reproducidas". */
@Composable
fun WrappedDialog(period: Period, onDismiss: () -> Unit) {
    FroomDialog(when (period) { Period.WEEK -> FroomPeriod.WEEK; Period.MONTH -> FroomPeriod.MONTH; Period.ALL -> FroomPeriod.ALL }, onDismiss)
}

/** Ajuste del sistema "escala de animación"; 0 = animaciones apagadas. */
private fun animatorScale(ctx: android.content.Context): Float =
    runCatching { android.provider.Settings.Global.getFloat(ctx.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) }.getOrDefault(1f)

/**
 * Arcadia Froom: tus resúmenes como historias. Tocá a la derecha para seguir y a la izquierda para volver; mantené apretado para
 * pausar. Pasan solas si no pediste reducir el movimiento. Se pueden guardar como imagen, compartir o armar un video vertical (MP4).
 */
@Composable
fun FroomDialog(initial: FroomPeriod, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var fp by remember { mutableStateOf(initial) }
    var cards by remember { mutableStateOf<List<Bitmap>?>(null) }
    var empty by remember { mutableStateOf(false) }
    var page by remember { mutableIntStateOf(0) }
    var paused by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var exporting by remember { mutableStateOf<Float?>(null) }
    var exportJob by remember { mutableStateOf<Job?>(null) }
    val reduce = remember { reduceMotion(App.settings.froomReduce, animatorScale(ctx), NetPolicy.reduceVisuals()) }
    val advanceMs = storyAdvanceMs(App.settings.froomAutoplay, reduce)

    LaunchedEffect(fp) {
        cards = null; empty = false; page = 0; progress = 0f
        val d = wrappedFor(fp)
        if (d.totalPlays == 0) empty = true else cards = WrappedRender.render(d)
    }
    // pasar solas: cada historia llena su barra y sigue; se detiene al mantener apretado, al exportar o en la última
    LaunchedEffect(page, paused, cards, exporting == null, advanceMs) {
        val list = cards ?: return@LaunchedEffect
        if (advanceMs <= 0L || paused || exporting != null) return@LaunchedEffect
        while (progress < 1f) { delay(50); progress = (progress + 50f / advanceMs).coerceAtMost(1f) }
        if (page < list.lastIndex) { page += 1; progress = 0f }
    }
    fun go(to: Int, size: Int) { page = to.coerceIn(0, size - 1); progress = 0f }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().systemBarsPadding().padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(v("Arcadia Froom") + " · ${fp.label}", Modifier.weight(1f).padding(start = 8.dp), style = MaterialTheme.typography.titleMedium)
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "Cerrar") }
                }
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FroomPeriod.values().forEach { p -> FilterChip(selected = fp == p, onClick = { if (exporting == null) fp = p }, label = { Text(p.label) }) }
                }
                val list = cards
                when {
                    empty -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text("Todavía no hay reproducciones en este período.\nEscuchá música con la app y volvé.\n(Si apagaste el historial detallado, no se registran.)",
                            textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    list == null -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    else -> {
                        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            list.indices.forEach { i ->
                                LinearProgressIndicator(
                                    progress = { if (i < page) 1f else if (i == page) (if (advanceMs > 0L) progress else 1f) else 0f },
                                    modifier = Modifier.weight(1f).height(3.dp).clip(RoundedCornerShape(2.dp))
                                )
                            }
                        }
                        val spec: FiniteAnimationSpec<Float> = if (reduce) snap() else tween(300)
                        Box(
                            Modifier.weight(1f).fillMaxWidth().pointerInput(list.size) {
                                detectTapGestures(
                                    onPress = { paused = true; tryAwaitRelease(); paused = false },
                                    onTap = { o -> if (o.x < size.width / 3f) go(page - 1, list.size) else go(page + 1, list.size) }
                                )
                            },
                            contentAlignment = Alignment.Center
                        ) {
                            Crossfade(targetState = page, animationSpec = spec, label = "froom") { i ->
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Image(list[i.coerceIn(0, list.lastIndex)].asImageBitmap(), null,
                                        Modifier.fillMaxHeight().aspectRatio(9f / 16f).clip(RoundedCornerShape(20.dp)), contentScale = ContentScale.Fit)
                                }
                            }
                        }
                        Text("${page + 1} / ${list.size}" + if (paused) " · en pausa" else "", Modifier.padding(6.dp), style = MaterialTheme.typography.labelMedium)
                        val busy = exporting
                        if (busy != null) {
                            LinearProgressIndicator(progress = { busy }, Modifier.fillMaxWidth())
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Creando el video… ${(busy * 100).toInt()} %", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                TextButton(onClick = { exportJob?.cancel(); exportJob = null; exporting = null }) { Text("Cancelar") }
                            }
                        } else {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = {
                                    scope.launch {
                                        val ok = withContext(Dispatchers.IO) { Covers.saveBitmap(ctx, list[page], "resumen_${fp.id}_${page + 1}_${System.currentTimeMillis()}") != null }
                                        toast(if (ok) "Guardada en la galería" else "No se pudo guardar")
                                    }
                                }, Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 8.dp)) {
                                    Icon(Icons.Default.Download, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("Esta")
                                }
                                OutlinedButton(onClick = {
                                    scope.launch {
                                        val stamp = System.currentTimeMillis()
                                        val n = withContext(Dispatchers.IO) { list.withIndex().count { (i, b) -> Covers.saveBitmap(ctx, b, "resumen_${fp.id}_${i + 1}_$stamp") != null } }
                                        toast("Guardadas $n de ${list.size} en la galería")
                                    }
                                }, Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 8.dp)) {
                                    Icon(Icons.Default.Download, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("Todas")
                                }
                                Button(onClick = {
                                    scope.launch {
                                        val uri = withContext(Dispatchers.IO) { Covers.saveBitmap(ctx, list[page], "resumen_${fp.id}_${System.currentTimeMillis()}") }
                                        if (uri == null) toast("No se pudo compartir") else
                                            ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("image/jpeg").putExtra(Intent.EXTRA_STREAM, uri)
                                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                    }
                                }, Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 8.dp)) {
                                    Icon(Icons.Default.Share, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("Compartir")
                                }
                            }
                            OutlinedButton(onClick = {
                                exporting = 0f
                                exportJob = scope.launch {
                                    val tmp = File(ctx.cacheDir, "froom_${System.currentTimeMillis()}.mp4")
                                    val ok = FroomVideo.encode(list, App.settings.froomRes, reduce, tmp) { exporting = if (exporting == null) null else it }
                                    val uri = if (ok) withContext(Dispatchers.IO) { FroomVideo.saveToGallery(ctx, tmp, "resumen_${fp.id}_${System.currentTimeMillis()}") } else null
                                    exporting = null; exportJob = null
                                    if (uri == null) toast("No se pudo crear el video en este celular. Probá con calidad 720 en Ajustes → Arcadia Froom.") else {
                                        toast("Video guardado en Películas/Arcadia")
                                        ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("video/mp4").putExtra(Intent.EXTRA_STREAM, uri)
                                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                    }
                                }
                            }, Modifier.fillMaxWidth()) { Text("Crear video vertical (MP4)") }
                        }
                    }
                }
            }
        }
    }
}
