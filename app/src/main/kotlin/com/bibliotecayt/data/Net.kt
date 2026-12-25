package com.bibliotecayt.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.TrafficStats
import android.os.Handler
import android.os.Looper
import android.os.Process
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import com.bibliotecayt.App
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.GZIPInputStream

/** Una conexión que las reglas de consumo no dejaron hacer. El mensaje se muestra tal cual al usuario. */
class NetBlocked(val feature: NetFeature, message: String) : IOException(message)

/** Reglas de red aplicadas a la configuración real del usuario. */
object NetPolicy {
    private val s get() = App.settings

    fun overrides(): Map<String, NetRule> = parseRules(s.netRules)

    fun rule(f: NetFeature): NetRule = effectiveRule(s.powerMode, overrides(), f)

    /** Regla elegida a mano para esa función (AUTO si sigue al modo). */
    fun userRule(f: NetFeature): NetRule = overrides()[f.id] ?: NetRule.AUTO

    fun setRule(f: NetFeature, r: NetRule) {
        val m = LinkedHashMap(overrides())
        if (r == NetRule.AUTO) m.remove(f.id) else m[f.id] = r
        s.netRules = encodeRules(m)
    }

    fun allowed(f: NetFeature): Boolean = allowedBy(rule(f), Net.isMetered())

    /** Lanza [NetBlocked] con un mensaje claro si la conexión no está permitida. */
    fun check(f: NetFeature) {
        val r = rule(f)
        if (allowedBy(r, Net.isMetered())) return
        val why = if (r == NetRule.NEVER) "\"${f.label}\" está apagado en tu modo de consumo (${PowerMode.byId(s.powerMode).label}). Podés cambiarlo en Ajustes → Ahorro de datos y batería."
        else "\"${f.label}\" solo funciona con Wi-Fi en tu modo de consumo (${PowerMode.byId(s.powerMode).label}). Podés cambiarlo en Ajustes → Ahorro de datos y batería."
        throw NetBlocked(f, why)
    }

    /** Interruptor simple de la pantalla de privacidad: activar = permitir según el modo; desactivar = nunca. */
    fun enabled(f: NetFeature): Boolean = rule(f) != NetRule.NEVER

    fun setEnabled(f: NetFeature, on: Boolean) {
        if (!on) { setRule(f, NetRule.NEVER); return }
        setRule(f, NetRule.AUTO)
        if (rule(f) == NetRule.NEVER) setRule(f, NetRule.WIFI)
    }

    fun streamQuality(): String = streamQualityFor(s.powerMode, Net.isMetered(), s.streamQuality, s.streamQualityMobile)
    fun smallImages(): Boolean = smallImagesFor(s.powerMode, Net.isMetered())
    fun reduceVisuals(): Boolean = reduceVisualsFor(s.powerMode)
}

/** Cuenta los bytes que realmente pasan por la red (ya comprimidos, tal como viajan). */
class CountingInputStream(inp: InputStream, private val onBytes: (Long) -> Unit) : FilterInputStream(inp) {
    override fun read(): Int = super.read().also { if (it >= 0) onBytes(1) }
    override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, len).also { if (it > 0) onBytes(it.toLong()) }
}

class NetResp(val code: Int, val bytes: ByteArray) {
    val ok: Boolean get() = code in 200..299
    fun text(): String = String(bytes, Charsets.UTF_8)
}

/**
 * Único lugar por donde salen las peticiones HTTP propias de la app: aplica las reglas de consumo,
 * exige https y suma los bytes al medidor de datos.
 */
object Net {
    private const val MAX_BODY = 16L * 1024 * 1024

    @Volatile private var meteredAt = 0L
    @Volatile private var meteredVal = false

    /** true = datos móviles (o Wi-Fi con límite). Se consulta a Android como mucho cada 1,5 s. */
    fun isMetered(): Boolean {
        val now = System.currentTimeMillis()
        if (now - meteredAt < 1500) return meteredVal
        val v = App.instance.getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered ?: false
        meteredVal = v; meteredAt = now
        return v
    }

    /**
     * ¿Hay alguna red con internet? Es tolerante a propósito: en cambios de red (Wi-Fi ↔ datos), con ahorro de batería de algunos
     * fabricantes o en segundo plano, `activeNetwork` puede ser nulo un instante aunque haya conexión; se mira también el resto
     * de las redes y, si el sistema no deja saberlo, se asume que sí hay (el reproductor ya sabe esperar y reintentar).
     */
    @Suppress("DEPRECATION")
    fun hasNetwork(): Boolean {
        val cm = App.instance.getSystemService(ConnectivityManager::class.java) ?: return true
        return runCatching {
            val active = cm.activeNetwork
            if (active != null && cm.getNetworkCapabilities(active)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true) return true
            cm.allNetworks.any { cm.getNetworkCapabilities(it)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true }
        }.getOrDefault(true)
    }

    /** Petición completa. Devuelve el código y el cuerpo (descomprimido). Lanza IOException si no se puede conectar. */
    fun fetch(
        f: NetFeature, url: String, method: String = "GET", body: ByteArray? = null,
        headers: Map<String, String> = emptyMap(), connectMs: Int = 8000, readMs: Int = 10000, module: String = f.id
    ): NetResp {
        NetPolicy.check(f)
        if (!Security.isHttps(url)) throw IOException("Dirección no permitida")
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.requestMethod = method
            c.connectTimeout = connectMs
            c.readTimeout = readMs
            c.setRequestProperty("Accept-Encoding", "gzip")   // lo descomprimimos nosotros para medir lo que viaja de verdad
            for ((k, v) in headers) c.setRequestProperty(k, v)
            if (body != null) {
                c.doOutput = true
                c.outputStream.use { it.write(body) }
            }
            val code = c.responseCode
            val stream = if (code in 200..299) c.inputStream else c.errorStream
            var rx = 0L
            val data = if (stream == null) ByteArray(0) else {
                val counted = CountingInputStream(stream) { rx += it }
                val plain = if ("gzip".equals(c.contentEncoding, true)) GZIPInputStream(counted) else counted
                plain.use { readLimited(it) }
            }
            DataMeter.add(module, rx, (body?.size ?: 0).toLong() + url.length + 300)
            return NetResp(code, data)
        } finally {
            c.disconnect()
        }
    }

    private fun readLimited(i: InputStream): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0L
        while (true) {
            val n = i.read(buf)
            if (n < 0) break
            total += n
            if (total > MAX_BODY) throw IOException("Respuesta demasiado grande")
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    /** GET que devuelve el texto o null si el servidor respondió con error. */
    fun getText(f: NetFeature, url: String, headers: Map<String, String> = emptyMap(), connectMs: Int = 8000, readMs: Int = 10000): String? {
        val r = fetch(f, url, "GET", null, headers, connectMs, readMs)
        return if (r.ok) r.text() else null
    }

    /** POST con JSON. Lanza IOException si la respuesta no es 2xx. */
    fun postJson(
        f: NetFeature, url: String, json: String, headers: Map<String, String> = emptyMap(),
        connectMs: Int = 8000, readMs: Int = 12000, module: String = f.id
    ): String {
        val h = HashMap(headers)
        h["Content-Type"] = "application/json"
        val r = fetch(f, url, "POST", json.toByteArray(Charsets.UTF_8), h, connectMs, readMs, module)
        if (!r.ok) throw IOException("HTTP " + r.code)
        return r.text()
    }

    /** Baja una imagen/archivo chico a [dest] (con tope de tamaño). Devuelve true si quedó bien. */
    fun download(f: NetFeature, url: String, dest: File, maxBytes: Long = 8L * 1024 * 1024, module: String = f.id): Boolean {
        val r = fetch(f, url, "GET", null, emptyMap(), 10_000, 10_000, module)
        if (!r.ok || r.bytes.isEmpty() || r.bytes.size > maxBytes) return false
        dest.parentFile?.mkdirs()
        val tmp = File(dest.path + ".part")
        tmp.writeBytes(r.bytes)
        if (!tmp.renameTo(dest)) { tmp.copyTo(dest, true); tmp.delete() }
        return true
    }
}

/**
 * Medidor de datos de la app. Cuenta por módulo (búsqueda, streaming, imágenes…) y por tipo de red,
 * y además toma el total real que Android le asigna a la app para mostrar lo que no se pudo medir.
 * Se guarda un archivo chico por día y se conservan 62 días. Escribe como mucho cada 20 s.
 */
object DataMeter {
    private const val KEEP_DAYS = 62
    private val ledger = DataLedger()
    private val handler = Handler(Looper.getMainLooper())
    private var loaded = false
    private var pending = false
    private var lastUid = -1L

    /** Bytes gastados hoy con datos móviles (para mostrarlos en el reproductor). */
    var mobileToday by mutableLongStateOf(0L); private set

    private val prefs get() = App.instance.getSharedPreferences("datameter", Context.MODE_PRIVATE)

    @Synchronized
    private fun ensureLoaded() {
        if (loaded) return
        loaded = true
        runCatching {
            val p = prefs
            val keep = recentDays(KEEP_DAYS)
            for (d in keep) p.getString("day_$d", null)?.let { ledger.loadDay(it) }
            lastUid = p.getLong("uid_last", -1L)
            recomputeToday()
        }
    }

    private fun recentDays(n: Int): Set<String> {
        val now = System.currentTimeMillis()
        return (0 until n).map { dayKey(now - it * 86_400_000L) }.toSet()
    }

    private fun recomputeToday() {
        val t = ledger.totals(setOf(dayKey(System.currentTimeMillis())))
        mobileToday = t.filterKeys { it != "_total" }.values.sumOf { it.first }
    }

    /** Suma bytes de un módulo. Seguro desde cualquier hilo. */
    fun add(module: String, rx: Long, tx: Long = 0L, mobile: Boolean = Net.isMetered()) {
        if (rx <= 0 && tx <= 0) return
        ensureLoaded()
        ledger.add(dayKey(System.currentTimeMillis()), module, mobile, rx, tx)
        if (mobile) mobileToday += rx + tx
        schedule()
    }

    private fun schedule() {
        synchronized(this) { if (pending) return; pending = true }
        handler.postDelayed({ flush() }, 20_000L)
    }

    /** Guarda en disco lo de hoy y toma el total de Android. */
    fun flush() {
        synchronized(this) { pending = false }
        ensureLoaded()
        runCatching {
            sampleUid()
            val today = dayKey(System.currentTimeMillis())
            val e = prefs.edit()
            e.putString("day_$today", ledger.encodeDay(today))
            e.putLong("uid_last", lastUid)
            // limpia días viejos
            val keep = recentDays(KEEP_DAYS)
            for (k in prefs.all.keys) if (k.startsWith("day_") && k.removePrefix("day_") !in keep) e.remove(k)
            e.apply()
            ledger.dropDaysNotIn(keep)
        }
    }

    private fun sampleUid() {
        val uid = Process.myUid()
        val total = TrafficStats.getUidRxBytes(uid) + TrafficStats.getUidTxBytes(uid)
        if (total < 0) return                     // este celular no informa el total
        val delta = if (lastUid in 0..total) total - lastUid else 0L
        lastUid = total
        if (delta > 0) ledger.add(dayKey(System.currentTimeMillis()), "_total", Net.isMetered(), delta, 0)
    }

    /** módulo -> (datos móviles, Wi-Fi) de los últimos [days] días (1 = hoy). */
    fun summary(days: Int): Map<String, Pair<Long, Long>> {
        ensureLoaded()
        flush()
        return ledger.totals(recentDays(days))
    }

    fun reset() {
        ensureLoaded()
        ledger.clear()
        mobileToday = 0L
        prefs.edit().clear().apply()
    }
}
