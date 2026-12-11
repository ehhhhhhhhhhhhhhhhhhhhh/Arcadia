package com.bibliotecayt.data

/*
 * Colores de una portada para el fondo del reproductor (parte pura: sin Android, se prueba en la JVM).
 * Una sola pasada sobre una miniatura calcula todo lo que el fondo puede necesitar, así cambiar de estilo en Ajustes
 * no obliga a volver a leer la imagen:
 *   mix       mezcla de todos los colores (más peso a los vivos): el fondo clásico de Arcadia
 *   dominant  el tono que más predomina (el color que ocupa más superficie)
 *   top/bottom/left/right  el color de cada borde: cada lado "ilumina" hacia donde apunta
 */
class CoverTones(val mix: Int, val dominant: Int, val top: Int, val bottom: Int, val left: Int, val right: Int) {
    override fun equals(other: Any?) = other is CoverTones && mix == other.mix && dominant == other.dominant &&
        top == other.top && bottom == other.bottom && left == other.left && right == other.right
    override fun hashCode() = listOf(mix, dominant, top, bottom, left, right).hashCode()
    fun encode(): String = "$mix,$dominant,$top,$bottom,$left,$right"
    fun asList() = listOf(mix, dominant, top, bottom, left, right)

    companion object {
        fun decode(s: String?): CoverTones? {
            val p = s?.split(',')?.mapNotNull { it.trim().toIntOrNull() } ?: return null
            return if (p.size == 6) CoverTones(p[0], p[1], p[2], p[3], p[4], p[5]) else null
        }
    }
}

object PlayerBgSource {
    const val MIX = "mix"
    const val DOMINANT = "dominant"
    const val EDGES = "edges"
    val all = listOf(MIX, DOMINANT, EDGES)
    fun valid(s: String) = if (s in all) s else MIX
}

object CoverPalette {
    /** Gris oscuro del tema Arcadia: lo que se ve mientras todavía no hay colores calculados. */
    val NEUTRAL = CoverTones(0xFF303030.toInt(), 0xFF303030.toInt(), 0xFF303030.toInt(), 0xFF303030.toInt(), 0xFF303030.toInt(), 0xFF303030.toInt())

    // ---------- color: conversiones RGB <-> HSV (h 0..360, s y v 0..1)
    private fun r(c: Int) = (c shr 16) and 0xFF
    private fun g(c: Int) = (c shr 8) and 0xFF
    private fun b(c: Int) = c and 0xFF
    private fun rgb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r.coerceIn(0, 255) shl 16) or (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255)

    fun toHsv(c: Int): FloatArray {
        val rf = r(c) / 255f; val gf = g(c) / 255f; val bf = b(c) / 255f
        val max = maxOf(rf, gf, bf); val min = minOf(rf, gf, bf); val d = max - min
        val h = when {
            d == 0f -> 0f
            max == rf -> 60f * (((gf - bf) / d) % 6f)
            max == gf -> 60f * ((bf - rf) / d + 2f)
            else -> 60f * ((rf - gf) / d + 4f)
        }.let { if (it < 0f) it + 360f else it }
        return floatArrayOf(h, if (max == 0f) 0f else d / max, max)
    }

    fun fromHsv(h: Float, s: Float, v: Float): Int {
        val c = v * s
        val x = c * (1f - Math.abs((h / 60f) % 2f - 1f))
        val m = v - c
        val (rp, gp, bp) = when {
            h < 60f -> Triple(c, x, 0f); h < 120f -> Triple(x, c, 0f); h < 180f -> Triple(0f, c, x)
            h < 240f -> Triple(0f, x, c); h < 300f -> Triple(x, 0f, c); else -> Triple(c, 0f, x)
        }
        return rgb(Math.round((rp + m) * 255f), Math.round((gp + m) * 255f), Math.round((bp + m) * 255f))
    }

    /** Ajusta un color para fondo con texto blanco encima: ni muy claro ni muy apagado. */
    fun tune(c: Int, minV: Float = 0.25f, maxV: Float = 0.55f, maxS: Float = 0.85f): Int {
        val hsv = toHsv(c)
        return fromHsv(hsv[0], hsv[1].coerceAtMost(maxS), hsv[2].coerceIn(minV, maxV))
    }

    private fun weight(px: Int): Double {
        val hsv = toHsv(px)
        return 0.15 + hsv[1] * hsv[2] * 1.5
    }

    private fun weightedAverage(px: IntArray, w: Int, h: Int, x0: Int, x1: Int, y0: Int, y1: Int): Int {
        var rs = 0.0; var gs = 0.0; var bs = 0.0; var ws = 0.0
        for (y in y0 until y1) for (x in x0 until x1) {
            val p = px[y * w + x]
            val k = weight(p)
            rs += r(p) * k; gs += g(p) * k; bs += b(p) * k; ws += k
        }
        if (ws <= 0.0) return NEUTRAL.mix
        return rgb((rs / ws).toInt(), (gs / ws).toInt(), (bs / ws).toInt())
    }

    /** Mezcla de todos los colores de la imagen (los vivos pesan más que los grises), ya ajustada para fondo. */
    fun mix(px: IntArray, w: Int, h: Int): Int = tune(weightedAverage(px, w, h, 0, w, 0, h))

    /** El color que ocupa más superficie: se agrupan los píxeles por tono y se elige el grupo más grande. */
    fun dominant(px: IntArray, w: Int, h: Int): Int {
        val buckets = 12
        val count = DoubleArray(buckets + 1)
        val rs = DoubleArray(buckets + 1); val gs = DoubleArray(buckets + 1); val bs = DoubleArray(buckets + 1)
        var chromatic = 0.0
        val total = (w * h).toDouble()
        for (i in 0 until w * h) {
            val p = px[i]
            val hsv = toHsv(p)
            val grey = hsv[1] < 0.18f || hsv[2] < 0.15f
            val k = if (grey) buckets else ((hsv[0] / 30f).toInt() % buckets)
            val wgt = if (grey) 1.0 else 0.5 + hsv[1]          // entre dos tonos de igual tamaño gana el más saturado
            count[k] += wgt; rs[k] += r(p) * wgt; gs[k] += g(p) * wgt; bs[k] += b(p) * wgt
            if (!grey) chromatic += 1.0
        }
        // si casi no hay color (imagen gris o en blanco y negro) se usa el grupo gris
        var best = if (chromatic / total >= 0.12) (0 until buckets).maxByOrNull { count[it] }!! else buckets
        if (count[best] <= 0.0) best = (0..buckets).maxByOrNull { count[it] }!!
        if (count[best] <= 0.0) return NEUTRAL.dominant
        return tune(rgb((rs[best] / count[best]).toInt(), (gs[best] / count[best]).toInt(), (bs[best] / count[best]).toInt()))
    }

    /** Color de cada borde (una franja del [band] de ancho/alto de la imagen). Un poco más vivo que el fondo común: se usa como luz. */
    fun edges(px: IntArray, w: Int, h: Int, band: Float = 0.2f): List<Int> {
        val bw = maxOf(1, (w * band).toInt()); val bh = maxOf(1, (h * band).toInt())
        fun t(c: Int) = tune(c, minV = 0.30f, maxV = 0.75f, maxS = 0.95f)
        return listOf(
            t(weightedAverage(px, w, h, 0, w, 0, bh)),              // arriba
            t(weightedAverage(px, w, h, 0, w, h - bh, h)),          // abajo
            t(weightedAverage(px, w, h, 0, bw, 0, h)),              // izquierda
            t(weightedAverage(px, w, h, w - bw, w, 0, h))           // derecha
        )
    }

    /** Todo junto, sobre una miniatura de [w]×[h] píxeles ARGB. */
    fun analyze(px: IntArray, w: Int, h: Int): CoverTones {
        if (w <= 0 || h <= 0 || px.size < w * h) return NEUTRAL
        val e = edges(px, w, h)
        return CoverTones(mix(px, w, h), dominant(px, w, h), e[0], e[1], e[2], e[3])
    }

    // ---------- mezcla entre dos colores (para la transición suave)
    fun lerp(a: Int, b: Int, t: Float): Int {
        val k = t.coerceIn(0f, 1f)
        if (k <= 0f) return a
        if (k >= 1f) return b
        return rgb(Math.round(r(a) + (r(b) - r(a)) * k), Math.round(g(a) + (g(b) - g(a)) * k), Math.round(b(a) + (b(b) - b(a)) * k))
    }

    fun lerp(a: CoverTones, b: CoverTones, t: Float): CoverTones {
        if (t <= 0f) return a
        if (t >= 1f) return b
        return CoverTones(lerp(a.mix, b.mix, t), lerp(a.dominant, b.dominant, t), lerp(a.top, b.top, t),
            lerp(a.bottom, b.bottom, t), lerp(a.left, b.left, t), lerp(a.right, b.right, t))
    }

    /** Oscurece un color mezclándolo con negro (para el pie del degradado). */
    fun darken(c: Int, amount: Float): Int = lerp(c, 0xFF000000.toInt(), amount)
}
