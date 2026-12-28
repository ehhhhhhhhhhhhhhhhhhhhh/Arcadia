package com.bibliotecayt.data

import org.json.JSONObject

/*
 * Actualización de Arcadia desde GitHub — parte pura (sin Android): se prueba en la JVM.
 *
 * Qué NO es esto: no toca el actualizador de yt-dlp (el del motor de descarga) ni ningún otro componente.
 *
 * Manifiesto remoto `update.json` (schema 1, NUNCA se quitan ni se renombran campos; solo se agregan opcionales,
 * así una versión vieja del actualizador sigue entendiendo el manifiesto):
 *   { "schema":1, "versionCode":8, "versionName":"6.2", "apkUrl":"https://github.com/<repo>/releases/download/v6.2/Arcadia-6.2.apk",
 *     "sha256":"<64 hex>", "sizeBytes":123, "notes":"…", "publishedAt":"2026-12-18T10:00:00Z",
 *     "packageName":"com.bibliotecayt", "minVersionCode":0, "mandatoryAfter":"2027-01-10T00:00:00Z", "halted":false,
 *     "blockedVersionCodes":[7] }
 */

const val UPDATE_SCHEMA = 1
const val UPDATE_PACKAGE = "com.bibliotecayt"
const val UPDATE_CHECK_EVERY_MS = 12L * 60 * 60 * 1000          // como mucho 2 consultas por día
const val UPDATE_CHECK_RETRY_MS = 30L * 60 * 1000               // tras una falla de red, reintento a los 30 min
const val UPDATE_POSTPONE_SHORT_MS = 24L * 60 * 60 * 1000       // «Más tarde» = 1 día
const val UPDATE_POSTPONE_LONG_MS = 3L * 24 * 60 * 60 * 1000    // «En 3 días»

data class UpdateManifest(
    val versionCode: Int,
    val versionName: String,
    val apkUrl: String,
    val sha256: String,
    val sizeBytes: Long,
    val notes: String,
    val publishedAt: String,
    val packageName: String,
    val minVersionCode: Int,          // instalaciones por debajo de este número deben actualizar (con plazo si hay mandatoryAfter)
    val mandatoryAfterMs: Long?,      // fecha límite en ms epoch; null = sin plazo
    val halted: Boolean,              // versión retirada: no se ofrece
    val blocked: Set<Int>
)

sealed class ManifestResult {
    data class Ok(val m: UpdateManifest) : ManifestResult()
    data class Bad(val why: String) : ManifestResult()
}

private val HEX64 = Regex("^[0-9a-fA-F]{64}$")

/** Lee el manifiesto. Rechaza todo lo que no sea https, no tenga hash válido o tenga números absurdos. */
fun parseManifest(text: String): ManifestResult {
    val j = try { JSONObject(text) } catch (e: Exception) { return ManifestResult.Bad("El manifiesto no es JSON válido") }
    val schema = j.optInt("schema", 0)
    if (schema < 1) return ManifestResult.Bad("Manifiesto sin versión de formato")
    val code = j.optInt("versionCode", -1)
    if (code < 1) return ManifestResult.Bad("versionCode inválido")
    val name = j.optString("versionName", "").trim()
    if (name.isEmpty() || name.length > 32) return ManifestResult.Bad("versionName inválido")
    val url = j.optString("apkUrl", "").trim()
    if (!url.startsWith("https://", ignoreCase = true) || url.length > 600 || url.any { it.code < 33 }) return ManifestResult.Bad("apkUrl debe ser https")
    val sha = j.optString("sha256", "").trim()
    if (!HEX64.matches(sha)) return ManifestResult.Bad("sha256 inválido")
    val size = j.optLong("sizeBytes", 0L)
    if (size < 0L || size > 2_000_000_000L) return ManifestResult.Bad("sizeBytes inválido")
    val pkg = j.optString("packageName", UPDATE_PACKAGE).trim().ifEmpty { UPDATE_PACKAGE }
    val blocked = HashSet<Int>()
    j.optJSONArray("blockedVersionCodes")?.let { a -> for (i in 0 until a.length()) blocked += a.optInt(i, -1) }
    val after = j.optString("mandatoryAfter", "").trim().let { if (it.isEmpty()) null else parseIsoUtcMs(it) }
    return ManifestResult.Ok(
        UpdateManifest(
            versionCode = code, versionName = name, apkUrl = url, sha256 = sha.lowercase(), sizeBytes = size,
            notes = j.optString("notes", "").take(4000), publishedAt = j.optString("publishedAt", ""), packageName = pkg,
            minVersionCode = j.optInt("minVersionCode", 0).coerceAtLeast(0), mandatoryAfterMs = after,
            halted = j.optBoolean("halted", false), blocked = blocked
        )
    )
}

/** «2026-12-18T10:00:00Z» (o solo la fecha) → ms epoch UTC; null si no se entiende. Sin java.time para servir en API 24. */
fun parseIsoUtcMs(s: String): Long? {
    val m = Regex("^(\\d{4})-(\\d{2})-(\\d{2})(?:[T ](\\d{2}):(\\d{2})(?::(\\d{2}))?)?Z?$").matchEntire(s.trim()) ?: return null
    val g = m.groupValues
    val y = g[1].toInt(); val mo = g[2].toInt(); val d = g[3].toInt()
    if (mo !in 1..12 || d !in 1..31) return null
    val h = g[4].ifEmpty { "0" }.toInt(); val mi = g[5].ifEmpty { "0" }.toInt(); val se = g[6].ifEmpty { "0" }.toInt()
    if (h > 23 || mi > 59 || se > 59) return null
    // días desde 1970-01-01 (algoritmo civil de Howard Hinnant)
    val yy = if (mo <= 2) y - 1 else y
    val era = (if (yy >= 0) yy else yy - 399) / 400
    val yoe = yy - era * 400
    val doy = (153 * (mo + (if (mo > 2) -3 else 9)) + 2) / 5 + d - 1
    val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
    val days = era * 146097L + doe - 719468L
    return ((days * 24 + h) * 60 + mi) * 60_000L + se * 1000L
}

data class InstalledApp(val packageName: String, val versionCode: Int, val versionName: String)

/** Lo que se guarda en el celular sobre la política de avisos. */
data class UpdatePrefs(
    val lastCheckMs: Long = 0L,
    val lastFailMs: Long = 0L,
    val postponedCode: Int = 0,        // versión que se pospuso
    val postponedUntilMs: Long = 0L,
    val skippedCode: Int = 0           // «No avisar de esta versión» (no vale si pasa a ser obligatoria)
)

sealed class UpdateDecision {
    object None : UpdateDecision()
    /** Hay una versión nueva. [mandatoryAtMs] != null: tiene plazo (se puede posponer hasta esa fecha). */
    data class Offer(val m: UpdateManifest, val mandatoryAtMs: Long?, val silent: Boolean) : UpdateDecision()
    /** Venció el plazo: ya no se puede posponer. */
    data class Forced(val m: UpdateManifest) : UpdateDecision()
}

/** ¿Es obligatoria para esta instalación? (versión instalada por debajo del mínimo). */
fun isMandatoryFor(installed: InstalledApp, m: UpdateManifest): Boolean = m.minVersionCode > installed.versionCode

fun decideUpdate(installed: InstalledApp, m: UpdateManifest, now: Long, prefs: UpdatePrefs): UpdateDecision {
    if (m.packageName != installed.packageName) return UpdateDecision.None
    if (m.halted || m.versionCode in m.blocked) return UpdateDecision.None        // versión retirada: no se ofrece
    if (m.versionCode <= installed.versionCode) return UpdateDecision.None        // repetida o inferior: nunca se baja de versión
    val mandatory = isMandatoryFor(installed, m)
    val deadline = if (mandatory) m.mandatoryAfterMs else null
    if (mandatory && (deadline == null || now >= deadline)) {
        // obligatoria sin plazo = desde ya; con plazo vencido = desde ya
        return UpdateDecision.Forced(m)
    }
    val silent = !mandatory && ((prefs.skippedCode == m.versionCode) ||
        (prefs.postponedCode == m.versionCode && now < prefs.postponedUntilMs))
    return UpdateDecision.Offer(m, deadline, silent)
}

/** Nuevo «posponer»: nunca pasa de la fecha límite. */
fun postponeUntil(now: Long, forMs: Long, deadlineMs: Long?): Long {
    val t = now + forMs.coerceAtLeast(0L)
    return if (deadlineMs != null) minOf(t, deadlineMs) else t
}

fun canPostpone(d: UpdateDecision): Boolean = d is UpdateDecision.Offer

/** ¿Toca consultar el manifiesto? Sin red no se intenta (no gasta nada). */
fun shouldCheck(prefs: UpdatePrefs, now: Long, hasNetwork: Boolean, force: Boolean): Boolean {
    if (!hasNetwork) return false
    if (force) return true
    if (now < prefs.lastCheckMs) return true                    // reloj corrido hacia atrás: no quedar bloqueado
    val wait = if (prefs.lastFailMs > prefs.lastCheckMs) UPDATE_CHECK_RETRY_MS else UPDATE_CHECK_EVERY_MS
    val ref = maxOf(prefs.lastCheckMs, prefs.lastFailMs)
    return now - ref >= wait
}

// ---------------------------------------------------------------- verificación del APK descargado

enum class ApkProblem(val text: String) {
    SIZE("El archivo no tiene el tamaño esperado (descarga incompleta)."),
    HASH("El SHA-256 no coincide: el archivo está dañado o fue alterado."),
    PACKAGE("El paquete no es Arcadia."),
    NOT_NEWER("La versión del archivo no es superior a la instalada."),
    MANIFEST_MISMATCH("El archivo no corresponde a la versión anunciada."),
    SIGNATURE("El archivo está firmado con otra clave: Android no lo instalaría encima de tu Arcadia (se perderían los datos)."),
    UNREADABLE("No se pudo leer el paquete.")
}

/** Datos leídos del APK con PackageManager (en Android) — aquí solo se comparan. */
data class ApkMeta(
    val packageName: String,
    val versionCode: Long,
    val signers: Set<String>,          // SHA-256 (hex) de cada certificado que firma el APK
    val signerHistory: Set<String>     // certificados anteriores de la cadena de rotación, si hay
)

/** Mismo criterio que Android: el firmante instalado debe ser el actual del APK o estar en su historial de rotación. */
fun signaturesCompatible(installed: Set<String>, apk: ApkMeta): Boolean {
    if (installed.isEmpty() || apk.signers.isEmpty()) return false
    if (apk.signers == installed) return true
    return installed.all { it in apk.signerHistory || it in apk.signers } && apk.signerHistory.isNotEmpty()
}

fun verifyApk(
    meta: ApkMeta?, installed: InstalledApp, installedSigners: Set<String>, m: UpdateManifest,
    actualSize: Long, actualSha256: String
): ApkProblem? {
    if (m.sizeBytes > 0 && actualSize != m.sizeBytes) return ApkProblem.SIZE
    if (!Security.sameHash(actualSha256, m.sha256)) return ApkProblem.HASH
    if (meta == null) return ApkProblem.UNREADABLE
    if (meta.packageName != installed.packageName || meta.packageName != m.packageName) return ApkProblem.PACKAGE
    if (meta.versionCode != m.versionCode.toLong()) return ApkProblem.MANIFEST_MISMATCH
    if (meta.versionCode <= installed.versionCode.toLong()) return ApkProblem.NOT_NEWER
    if (!signaturesCompatible(installedSigners, meta)) return ApkProblem.SIGNATURE
    return null
}

// ---------------------------------------------------------------- descarga reanudable

/** Desde qué byte seguir: -1 = empezar de cero; == esperado = ya está completo (solo verificar). */
fun resumeOffset(partBytes: Long, expected: Long): Long = when {
    partBytes <= 0L -> 0L
    expected <= 0L -> 0L                  // sin tamaño esperado no se puede asegurar: de cero
    partBytes > expected -> -1L
    else -> partBytes
}

/** «bytes 100-999/1000» → 100. null si no es un 206 coherente. */
fun contentRangeStart(h: String?): Long? {
    val m = Regex("^bytes (\\d+)-(\\d+)/(\\d+|\\*)$").matchEntire(h?.trim() ?: return null) ?: return null
    return m.groupValues[1].toLongOrNull()
}

enum class DownloadFailure(val text: String, val retry: Boolean) {
    OFFLINE("Sin conexión. Se retoma cuando vuelva.", true),
    SERVER("El servidor no respondió bien. Probá más tarde.", true),
    IO("Se cortó la descarga. Se puede reintentar.", true),
    STORAGE("No hay espacio suficiente en el celular.", false),
    VERIFY("La verificación falló. No se instaló nada.", false)
}

fun neededFreeBytes(expected: Long, already: Long): Long = (expected - already).coerceAtLeast(0L) + 32L * 1024 * 1024

// ---------------------------------------------------------------- textos

fun sizeText(bytes: Long): String = when {
    bytes <= 0L -> ""
    bytes >= 1024L * 1024 * 1024 -> "%.1f GB".format(java.util.Locale.US, bytes / 1073741824.0)
    bytes >= 1024L * 1024 -> "%.0f MB".format(java.util.Locale.US, bytes / 1048576.0)
    else -> "%.0f KB".format(java.util.Locale.US, bytes / 1024.0)
}

/** Resumen corto de las notas: primeras líneas con contenido, sin marcas de Markdown. */
fun notesSummary(notes: String, maxLines: Int = 8, maxChars: Int = 600): String {
    val lines = notes.lineSequence().map { it.trim().trimStart('#', '*', '-', ' ').trim() }.filter { it.isNotEmpty() }.take(maxLines).toList()
    val t = lines.joinToString("\n")
    return if (t.length > maxChars) t.take(maxChars - 1).trimEnd() + "…" else t
}

/** Compara «6.2», «6.10.1», «6.2-beta1»: solo para mostrar; la decisión real usa versionCode. */
fun versionNameCompare(a: String, b: String): Int {
    fun parts(s: String) = s.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
    val pa = parts(a); val pb = parts(b)
    for (i in 0 until maxOf(pa.size, pb.size)) {
        val x = pa.getOrElse(i) { 0 }; val y = pb.getOrElse(i) { 0 }
        if (x != y) return x.compareTo(y)
    }
    return 0
}

/** URL del manifiesto estable de un repositorio «dueño/repo». null si el repo no es válido. */
fun manifestUrlFor(repo: String): String? {
    val r = repo.trim()
    if (!Regex("^[A-Za-z0-9._-]{1,39}/[A-Za-z0-9._-]{1,100}$").matches(r)) return null
    return "https://github.com/$r/releases/latest/download/update.json"
}

/** El APK solo puede venir de GitHub (del mismo repo o de su CDN de descargas). */
fun apkHostAllowed(url: String, repo: String): Boolean {
    val u = url.trim()
    if (!u.startsWith("https://github.com/$repo/releases/download/", ignoreCase = true)) return false
    return !u.contains("..") && !u.contains('@')
}


/** ¿Hay que avisar «Arcadia se actualizó»? Solo si la actualización la pidió la propia app y la versión instalada ya es la esperada. */
fun shouldAnnounceUpdate(expectedCode: Int, installedCode: Int): Boolean = expectedCode != 0 && installedCode >= expectedCode

/**
 * Texto claro para los errores que informa el instalador de Android (códigos de PackageInstaller):
 * 2 = bloqueada por el sistema (Play Protect, instalador del fabricante, política del dispositivo), 4 = archivo inválido.
 * Devuelve null si el código no tiene un texto propio.
 */
fun installFailureText(status: Int, message: String?): String? = when (status) {
    2 -> "Tu celular bloqueó la instalación" + (message?.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: "") +
        ". No es un permiso que falte en Arcadia: lo decide el sistema (Play Protect o el instalador del fabricante, por ejemplo en Xiaomi). " +
        "Probá permitir instalar desde Arcadia, apagar un momento «Analizar apps» de Play Protect, o instalar el APK desde la página de descargas."
    4 -> "Android dice que el archivo descargado no es un APK válido. Se va a volver a bajar; si sigue igual, instalalo desde la página de descargas."
    else -> null
}
