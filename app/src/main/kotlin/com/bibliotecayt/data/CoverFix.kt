package com.bibliotecayt.data

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/*
 * Lógica pura de portadas (sin Android, se prueba en la JVM):
 *  - detectar bordes de color liso (barras negras, marcos blancos) y proponer el recorte,
 *  - recorte cuadrado manual (zoom + desplazamiento),
 *  - ajustes (brillo, contraste, saturación) como matriz de color 4x5,
 *  - "mejorar" automático, suave, a partir del histograma de luminosidad.
 * Los píxeles son ARGB de 32 bits (como Bitmap.getPixels).
 */

/** Rectángulo de recorte en píxeles: [left, right) × [top, bottom). */
data class CropRect(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
    val isEmpty: Boolean get() = width <= 0 || height <= 0
    fun isFull(w: Int, h: Int): Boolean = left == 0 && top == 0 && right == w && bottom == h
}

private fun cr(c: Int) = (c shr 16) and 0xFF
private fun cg(c: Int) = (c shr 8) and 0xFF
private fun cb(c: Int) = c and 0xFF
private fun argb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b

/** Diferencia máxima entre canales de dos colores (0..255). */
private fun colorDist(a: Int, c: Int): Int = max(abs(cr(a) - cr(c)), max(abs(cg(a) - cg(c)), abs(cb(a) - cb(c))))

/** Mediana de un canal en una lista de valores (modifica el arreglo recibido). */
private fun median(v: IntArray, n: Int): Int {
    java.util.Arrays.sort(v, 0, n)
    return v[n / 2]
}

/**
 * Busca bordes de color casi liso en los cuatro lados y devuelve el rectángulo del contenido.
 * Es conservador a propósito: si el resultado quedaría demasiado chico, o si no se encuentra nada claro,
 * devuelve la imagen entera (el editor siempre deja revisar y deshacer).
 *  - [tol]: cuánto puede variar un color para seguir siendo "el mismo" (0..255).
 *  - [maxFraction]: tope de cada borde respecto del lado (evita comerse una portada de fondo liso).
 *  - [minUniform]: fracción mínima de la línea que debe ser del color del borde.
 */
fun detectBorders(px: IntArray, w: Int, h: Int, tol: Int = 14, maxFraction: Float = 0.30f, minUniform: Float = 0.96f): CropRect {
    val full = CropRect(0, 0, w, h)
    if (w < 16 || h < 16 || px.size < w * h) return full
    var l = 0; var t = 0; var rt = w; var b = h
    val maxX = (w * maxFraction).toInt()
    val maxY = (h * maxFraction).toInt()
    val buf = IntArray(max(w, h))

    // ¿la línea (fila o columna) es del color [ref]?
    fun rowIs(y: Int, ref: Int): Boolean {
        var ok = 0; val n = rt - l
        for (x in l until rt) if (colorDist(px[y * w + x], ref) <= tol) ok++
        return ok >= n * minUniform
    }
    fun colIs(x: Int, ref: Int): Boolean {
        var ok = 0; val n = b - t
        for (y in t until b) if (colorDist(px[y * w + x], ref) <= tol) ok++
        return ok >= n * minUniform
    }
    fun rowRef(y: Int): Int {
        val n = rt - l
        val rs = IntArray(n); val gs = IntArray(n); val bs = IntArray(n)
        for (i in 0 until n) { val c = px[y * w + l + i]; rs[i] = cr(c); gs[i] = cg(c); bs[i] = cb(c) }
        return argb(median(rs, n), median(gs, n), median(bs, n))
    }
    fun colRef(x: Int): Int {
        val n = b - t
        val rs = IntArray(n); val gs = IntArray(n); val bs = IntArray(n)
        for (i in 0 until n) { val c = px[(t + i) * w + x]; rs[i] = cr(c); gs[i] = cg(c); bs[i] = cb(c) }
        return argb(median(rs, n), median(gs, n), median(bs, n))
    }

    // varias pasadas: al sacar las barras de arriba y abajo, los marcos de los costados quedan "limpios"
    for (pass in 0 until 3) {
        var moved = false
        var ref = rowRef(t); var n = 0
        while (t + n < b - 1 && n < maxY && rowIs(t + n, ref)) n++
        if (n > 0) { t += n; moved = true }
        ref = rowRef(b - 1); n = 0
        while (b - 1 - n > t && n < maxY && rowIs(b - 1 - n, ref)) n++
        if (n > 0) { b -= n; moved = true }
        ref = colRef(l); n = 0
        while (l + n < rt - 1 && n < maxX && colIs(l + n, ref)) n++
        if (n > 0) { l += n; moved = true }
        ref = colRef(rt - 1); n = 0
        while (rt - 1 - n > l && n < maxX && colIs(rt - 1 - n, ref)) n++
        if (n > 0) { rt -= n; moved = true }
        if (!moved) break
    }
    val res = CropRect(l, t, rt, b)
    // no recortar por una raya mínima ni dejar casi nada
    val gainX = (w - res.width); val gainY = (h - res.height)
    if (gainX + gainY < 2) return full
    if (res.isEmpty || res.width.toLong() * res.height < (w.toLong() * h) * 0.40) return full
    return res
}

/** Cuadrado centrado dentro de [r] (el lado es el menor de los dos). Si ya es casi cuadrado (±2 %), lo deja igual. */
fun squareWithin(r: CropRect): CropRect {
    if (r.isEmpty) return r
    val side = min(r.width, r.height)
    if (abs(r.width - r.height) <= side * 0.02) return r
    val x = r.left + (r.width - side) / 2
    val y = r.top + (r.height - side) / 2
    return CropRect(x, y, x + side, y + side)
}

/**
 * Recorte cuadrado manual sobre una imagen de [w]×[h]: [zoom] ≥ 1 acerca; [cx], [cy] (0..1) mueven el centro.
 * Siempre queda dentro de la imagen.
 */
fun squareCrop(w: Int, h: Int, zoom: Float, cx: Float, cy: Float): CropRect {
    if (w <= 0 || h <= 0) return CropRect(0, 0, 0, 0)
    val z = zoom.coerceIn(1f, 8f)
    val side = max(1, (min(w, h) / z).roundToInt())
    val x = (cx.coerceIn(0f, 1f) * w - side / 2f).roundToInt().coerceIn(0, w - side)
    val y = (cy.coerceIn(0f, 1f) * h - side / 2f).roundToInt().coerceIn(0, h - side)
    return CropRect(x, y, x + side, y + side)
}

/** Como [squareCrop], pero sobre la zona [r] de la imagen (por ejemplo, el contenido sin bordes). */
fun squareCropIn(r: CropRect, zoom: Float, cx: Float, cy: Float): CropRect {
    if (r.isEmpty) return r
    val i = squareCrop(r.width, r.height, zoom, cx, cy)
    return CropRect(r.left + i.left, r.top + i.top, r.left + i.right, r.top + i.bottom)
}

/** Pasa un rectángulo calculado sobre una copia chica ([fw]×[fh]) a la imagen grande ([tw]×[th]). */
fun scaleRect(r: CropRect, fw: Int, fh: Int, tw: Int, th: Int): CropRect {
    if (fw <= 0 || fh <= 0 || tw <= 0 || th <= 0) return r
    if (fw == tw && fh == th) return r
    val sx = tw.toDouble() / fw; val sy = th.toDouble() / fh
    val l = (r.left * sx).roundToInt().coerceIn(0, tw - 1)
    val t = (r.top * sy).roundToInt().coerceIn(0, th - 1)
    val rr = (r.right * sx).roundToInt().coerceIn(l + 1, tw)
    val bb = (r.bottom * sy).roundToInt().coerceIn(t + 1, th)
    return CropRect(l, t, rr, bb)
}

/** Lado de la portada final: nunca se agranda una imagen (solo se achica hasta [max]). */
fun coverOutputSide(cropSide: Int, max: Int = 800): Int = if (cropSide <= 0) 0 else min(cropSide, max)

// ---------------- ajustes de color ----------------

/** Brillo, contraste y saturación, cada uno de -1 a 1 (0 = sin cambio). */
data class CoverAdjust(val brightness: Float = 0f, val contrast: Float = 0f, val saturation: Float = 0f) {
    val isIdentity: Boolean get() = brightness == 0f && contrast == 0f && saturation == 0f
    fun clamped() = CoverAdjust(brightness.coerceIn(-1f, 1f), contrast.coerceIn(-1f, 1f), saturation.coerceIn(-1f, 1f))
}

private const val LUM_R = 0.213f
private const val LUM_G = 0.715f
private const val LUM_B = 0.072f

/** Brillo máximo en escala de 0..255 (brightness = 1 suma esto). */
const val BRIGHTNESS_SPAN = 100f

/**
 * Matriz 4×5 (fila por fila, escala 0..255 como android.graphics.ColorMatrix):
 * primero saturación, luego contraste alrededor del gris medio y por último brillo.
 */
fun coverColorMatrix(p: CoverAdjust): FloatArray {
    val a = p.clamped()
    val s = 1f + a.saturation                        // 0..2
    val k = 1f + a.contrast                          // 0..2
    val off = 128f * (1f - k) + a.brightness * BRIGHTNESS_SPAN
    val sr = floatArrayOf(
        (1 - s) * LUM_R + s, (1 - s) * LUM_G, (1 - s) * LUM_B,
        (1 - s) * LUM_R, (1 - s) * LUM_G + s, (1 - s) * LUM_B,
        (1 - s) * LUM_R, (1 - s) * LUM_G, (1 - s) * LUM_B + s
    )
    val m = FloatArray(20)
    for (row in 0 until 3) for (col in 0 until 3) m[row * 5 + col] = k * sr[row * 3 + col]
    m[4] = off; m[9] = off; m[14] = off
    m[18] = 1f                                       // alfa intacto
    return m
}

/** Aplica la matriz [m] (de [coverColorMatrix]) a un píxel ARGB. */
fun applyCoverMatrix(m: FloatArray, c: Int): Int {
    val r = cr(c).toFloat(); val g = cg(c).toFloat(); val b = cb(c).toFloat()
    fun ch(i: Int) = (m[i] * r + m[i + 1] * g + m[i + 2] * b + m[i + 4]).roundToInt().coerceIn(0, 255)
    return (c and 0xFF000000.toInt()) or (ch(0) shl 16) or (ch(5) shl 8) or ch(10)
}

/**
 * "Mejorar": ajuste suave y automático.
 *  - estira el contraste si el rango de luminosidad (percentil 1 al 99) es corto,
 *  - corrige el brillo para que el promedio quede cerca de un valor cómodo,
 *  - sube un poco la saturación si la imagen está muy apagada (los blanco y negro no se tocan).
 * Mira a lo sumo ~40.000 píxeles. Una imagen ya equilibrada casi no cambia.
 */
fun autoEnhance(px: IntArray, w: Int, h: Int): CoverAdjust {
    val total = w.toLong() * h
    if (w <= 0 || h <= 0 || px.size < total) return CoverAdjust()
    val step = max(1, Math.sqrt(total / 40_000.0).toInt())
    val hist = IntArray(256)
    var n = 0; var sum = 0.0; var satSum = 0.0
    var y = 0
    while (y < h) {
        var x = 0
        while (x < w) {
            val c = px[y * w + x]
            val r = cr(c); val g = cg(c); val b = cb(c)
            val lum = (LUM_R * r + LUM_G * g + LUM_B * b).roundToInt().coerceIn(0, 255)
            hist[lum]++; n++; sum += lum
            val mx = max(r, max(g, b)); val mn = min(r, min(g, b))
            satSum += if (mx == 0) 0.0 else (mx - mn).toDouble() / mx
            x += step
        }
        y += step
    }
    if (n == 0) return CoverAdjust()
    fun percentile(q: Double): Int {
        val goal = (n * q).toInt(); var acc = 0
        for (i in 0..255) { acc += hist[i]; if (acc > goal) return i }
        return 255
    }
    val lo = percentile(0.01); val hi = percentile(0.99)
    val range = max(1, hi - lo)
    val mean = sum / n
    // contraste: solo si el rango es corto; nunca más de +0,6
    val k = if (range < 200) min(1.6, 215.0 / range) else 1.0
    val contrast = (k - 1.0).coerceIn(0.0, 0.6)
    val kk = 1.0 + contrast
    // el promedio después del contraste, y cuánto falta para ~118
    val newMean = 128 + kk * (mean - 128)
    val bOff = (118.0 - newMean).coerceIn(-40.0, 40.0)
    val bright = if (abs(bOff) < 4.0) 0.0 else bOff / BRIGHTNESS_SPAN
    val meanSat = satSum / n
    val sat = if (meanSat < 0.03) 0.0 else ((0.35 - meanSat) * 0.6).coerceIn(0.0, 0.25)
    return CoverAdjust(bright.toFloat(), contrast.toFloat(), sat.toFloat()).clamped()
}

// ---------------- álbum ----------------

/** ¿Dos canciones son del mismo álbum? (artista principal + álbum, sin mayúsculas ni acentos; el álbum no puede estar vacío). */
fun sameAlbum(artistA: String, albumA: String?, artistB: String, albumB: String?): Boolean {
    val a = albumA?.trim().orEmpty(); val b = albumB?.trim().orEmpty()
    if (a.isEmpty() || b.isEmpty()) return false
    return albumKeyOf(primaryArtist(artistA), a) == albumKeyOf(primaryArtist(artistB), b)
}
