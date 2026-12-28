package com.bibliotecayt.download

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import android.os.StatFs
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.bibliotecayt.App
import com.bibliotecayt.R
import com.bibliotecayt.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.security.MessageDigest

/** Lo que ve la pantalla. Todo se escribe desde hilos de fondo: los `mutableStateOf` son seguros para eso. */
object UpdateUi {
    var decision: UpdateDecision by mutableStateOf(UpdateDecision.None)
    var downloading by mutableStateOf(false)
    var progress by mutableStateOf(0f)             // 0..1
    var downloadedBytes by mutableStateOf(0L)
    var status by mutableStateOf("")               // línea de estado para Ajustes
    var failure: DownloadFailure? by mutableStateOf(null)
    var failureDetail by mutableStateOf("")
    var needsInstallPermission by mutableStateOf(false)   // hay que enviar al usuario a «Instalar apps desconocidas»
    var readyToInstall by mutableStateOf(false)
    var installing by mutableStateOf(false)         // se pidió la instalación y se espera a Android (muestra la guía paso a paso)
    var confirmMetered by mutableStateOf(false)    // avisar que se gastan datos móviles antes de bajar
    var dialogOpen by mutableStateOf(true)         // el aviso se puede cerrar sin perder el estado
    var checking by mutableStateOf(false)
}

/**
 * Actualizador de Arcadia desde GitHub Releases. Independiente del actualizador de yt-dlp.
 *
 * Flujo: consultar `update.json` → decidir (UpdateLogic) → descargar con reanudación a un `.part` → verificar
 * (tamaño, SHA-256, paquete, versión, firma) → instalar con PackageInstaller (Android pide la confirmación) →
 * en el próximo arranque comprobar que la versión instalada es la esperada y limpiar.
 * Nada se instala sin verificar y nunca se instala una versión igual o inferior.
 */
object AppUpdater {
    private const val PREFS = "arcadia_update"
    const val ACTION_RESULT = "com.bibliotecayt.UPDATE_RESULT"
    @Volatile private var job: Job? = null

    private val sp get() = App.instance.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val ctx: Context get() = App.instance

    // ------------------------------------------------------------ datos de la instalación
    fun repo(): String = runCatching { ctx.getString(R.string.update_repo) }.getOrDefault("").trim()

    @Suppress("DEPRECATION")
    fun installed(): InstalledApp {
        val pi = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
        val code = if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode.toInt() else pi.versionCode
        return InstalledApp(ctx.packageName, code, pi.versionName ?: "?")
    }

    /** SHA-256 de los certificados que firman la app instalada. */
    @Suppress("DEPRECATION")
    private fun installedSigners(): Set<String> = runCatching {
        val pm = ctx.packageManager
        if (Build.VERSION.SDK_INT >= 28) {
            val pi = pm.getPackageInfo(ctx.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            val si = pi.signingInfo ?: return@runCatching emptySet<String>()
            (if (si.hasMultipleSigners()) si.apkContentsSigners else si.signingCertificateHistory.takeLast(1).toTypedArray())
                .map { certHash(it.toByteArray()) }.toSet()
        } else {
            val pi = pm.getPackageInfo(ctx.packageName, PackageManager.GET_SIGNATURES)
            pi.signatures.orEmpty().map { certHash(it.toByteArray()) }.toSet()
        }
    }.getOrDefault(emptySet())

    private fun certHash(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }

    /** Lee el APK descargado con PackageManager (nombre, versión y firmantes). null si no se puede leer. */
    @Suppress("DEPRECATION")
    private fun readApk(f: File): ApkMeta? = runCatching {
        val pm = ctx.packageManager
        if (Build.VERSION.SDK_INT >= 28) {
            val pi = pm.getPackageArchiveInfo(f.path, PackageManager.GET_SIGNING_CERTIFICATES) ?: return@runCatching null
            val si = pi.signingInfo ?: return@runCatching null
            val cur = (if (si.hasMultipleSigners()) si.apkContentsSigners else si.signingCertificateHistory.takeLast(1).toTypedArray()).map { certHash(it.toByteArray()) }.toSet()
            val hist = if (si.hasMultipleSigners()) emptySet() else si.signingCertificateHistory.map { certHash(it.toByteArray()) }.toSet()
            ApkMeta(pi.packageName, pi.longVersionCode, cur, hist)
        } else {
            val pi = pm.getPackageArchiveInfo(f.path, PackageManager.GET_SIGNATURES) ?: return@runCatching null
            ApkMeta(pi.packageName, pi.versionCode.toLong(), pi.signatures.orEmpty().map { certHash(it.toByteArray()) }.toSet(), emptySet())
        }
    }.getOrNull()

    // ------------------------------------------------------------ preferencias de aviso
    private fun prefs() = UpdatePrefs(
        lastCheckMs = sp.getLong("last_check", 0L), lastFailMs = sp.getLong("last_fail", 0L),
        postponedCode = sp.getInt("post_code", 0), postponedUntilMs = sp.getLong("post_until", 0L), skippedCode = sp.getInt("skip_code", 0)
    )

    fun postpone(forMs: Long) {
        val d = UpdateUi.decision as? UpdateDecision.Offer ?: return
        sp.edit().putInt("post_code", d.m.versionCode).putLong("post_until", postponeUntil(System.currentTimeMillis(), forMs, d.mandatoryAtMs)).apply()
        UpdateUi.decision = d.copy(silent = true)
    }

    private fun cachedManifest(): UpdateManifest? =
        (sp.getString("manifest", null)?.let { parseManifest(it) } as? ManifestResult.Ok)?.m

    private fun apkFile(m: UpdateManifest) = File(File(ctx.filesDir, "updates").apply { mkdirs() }, "Arcadia-${m.versionCode}.apk")

    // ------------------------------------------------------------ al abrir la app
    /** Comprueba que una instalación pedida antes quedó hecha y limpia lo que sobre. Barato: no usa red. */
    fun onLaunch() {
        val me = installed()
        val expected = sp.getInt("installing_code", 0)
        UpdateUi.installing = false
        UpdatedNotice.cancel(ctx)
        if (expected != 0) {
            if (me.versionCode >= expected) {
                sp.edit().remove("installing_code").remove("manifest").remove("post_code").remove("post_until").apply()
                UpdateUi.status = "Arcadia ${me.versionName} instalada correctamente."
                toast("Arcadia actualizada a ${me.versionName}")
            } else {
                sp.edit().remove("installing_code").apply()
                UpdateUi.status = "La instalación no se completó. Podés reintentar desde Ajustes."
            }
        }
        // APK de versiones ya instaladas o superadas: afuera
        File(ctx.filesDir, "updates").listFiles()?.forEach { f ->
            val code = Regex("Arcadia-(\\d+)\\.apk").matchEntire(f.name)?.groupValues?.get(1)?.toIntOrNull()
            if (code != null && code <= me.versionCode) f.delete()
        }
        // manifiesto guardado: si ya está instalado o ya no sirve, no hay nada que ofrecer; si sirve, se vuelve a mostrar
        cachedManifest()?.let { m ->
            UpdateUi.decision = decideUpdate(me, m, System.currentTimeMillis(), prefs())
            if (UpdateUi.decision is UpdateDecision.Offer || UpdateUi.decision is UpdateDecision.Forced) {
                UpdateUi.readyToInstall = apkFile(m).exists() && sp.getString("verified_apk", "") == apkFile(m).name
            }
        }
    }

    // ------------------------------------------------------------ consulta
    /** Consulta el manifiesto. [force] salta el límite de frecuencia (botón «Buscar ahora»). */
    suspend fun check(force: Boolean): String = withContext(Dispatchers.IO) {
        val repo = repo()
        val url = manifestUrlFor(repo) ?: return@withContext "El repositorio de actualizaciones no está configurado en esta compilación."
        val now = System.currentTimeMillis()
        if (!shouldCheck(prefs(), now, Net.hasNetwork(), force)) {
            return@withContext if (!Net.hasNetwork()) "Sin conexión: se consulta cuando vuelva." else UpdateUi.status
        }
        if (!NetPolicy.allowed(NetFeature.APP_UPDATE)) return@withContext "El modo de consumo actual no permite buscar actualizaciones ahora."
        UpdateUi.checking = true
        try {
            val r = Net.fetch(NetFeature.APP_UPDATE, url, headers = mapOf("User-Agent" to "Arcadia/${installed().versionName}", "Accept" to "application/json"))
            if (r.code == 404) {                       // todavía no hay ninguna versión publicada
                sp.edit().putLong("last_check", now).apply()
                return@withContext "Todavía no hay versiones publicadas."
            }
            if (!r.ok) throw IOException("HTTP ${r.code}")
            val parsed = parseManifest(r.text())
            if (parsed is ManifestResult.Bad) {
                sp.edit().putLong("last_check", now).apply()
                return@withContext "El archivo de versión no es válido (${parsed.why}); se ignora."
            }
            val m = (parsed as ManifestResult.Ok).m
            if (!apkHostAllowed(m.apkUrl, repo)) {
                sp.edit().putLong("last_check", now).apply()
                return@withContext "La descarga anunciada no es del repositorio oficial; se ignora."
            }
            sp.edit().putLong("last_check", now).putLong("last_fail", 0L).putString("manifest", r.text()).apply()
            val d = decideUpdate(installed(), m, now, prefs())
            UpdateUi.decision = d
            UpdateUi.dialogOpen = true
            UpdateUi.readyToInstall = d !is UpdateDecision.None && sp.getString("verified_apk", "") == apkFile(m).name && apkFile(m).exists()
            UpdateUi.status = when (d) {
                is UpdateDecision.None -> "Arcadia está al día (${installed().versionName})."
                is UpdateDecision.Offer -> "Hay una versión nueva: ${m.versionName}."
                is UpdateDecision.Forced -> "Hay que actualizar a ${m.versionName} para seguir."
            }
            UpdateUi.status
        } catch (e: Exception) {
            sp.edit().putLong("last_fail", now).apply()
            // Si ya había una obligatoria guardada, se conserva (la app no queda sin explicación).
            "No se pudo consultar (${kindOf(e).text})"
        } finally {
            UpdateUi.checking = false
        }
    }

    private fun kindOf(e: Throwable): DownloadFailure = when (e) {
        is UnknownHostException, is SocketTimeoutException -> if (Net.hasNetwork()) DownloadFailure.SERVER else DownloadFailure.OFFLINE
        is IOException -> if (!Net.hasNetwork()) DownloadFailure.OFFLINE else DownloadFailure.IO
        else -> DownloadFailure.IO
    }

    // ------------------------------------------------------------ descarga
    /** Pausar = cancelar conservando el `.part`; «Actualizar» lo retoma donde quedó. */
    fun pause() { job?.cancel(); UpdateUi.downloading = false }

    fun start() {
        if (job?.isActive == true) return
        val d = UpdateUi.decision
        val m = (d as? UpdateDecision.Offer)?.m ?: (d as? UpdateDecision.Forced)?.m ?: return
        if (Net.isMetered() && m.sizeBytes > 0 && !UpdateUi.confirmMetered) { UpdateUi.confirmMetered = true; return }
        UpdateUi.confirmMetered = false
        UpdateUi.failure = null; UpdateUi.failureDetail = ""
        job = App.scope.launch {
            UpdateUi.downloading = true
            try {
                // 1) volver a mirar el manifiesto: si la versión se retiró mientras tanto, no se baja
                val repo = repo()
                manifestUrlFor(repo)?.let { u ->
                    val r = runCatching { Net.fetch(NetFeature.APP_UPDATE, u, headers = mapOf("User-Agent" to "Arcadia")) }.getOrNull()
                    val fresh = r?.takeIf { it.ok }?.let { parseManifest(it.text()) as? ManifestResult.Ok }?.m
                    if (fresh != null) {
                        sp.edit().putString("manifest", r!!.text()).apply()
                        val nd = decideUpdate(installed(), fresh, System.currentTimeMillis(), prefs())
                        UpdateUi.decision = nd
                        if (nd is UpdateDecision.None) { UpdateUi.status = "Esa versión ya no está disponible."; return@launch }
                    }
                }
                val cur = UpdateUi.decision
                val mm = (cur as? UpdateDecision.Offer)?.m ?: (cur as? UpdateDecision.Forced)?.m ?: return@launch
                if (!apkHostAllowed(mm.apkUrl, repo())) { fail(DownloadFailure.VERIFY, "Dirección de descarga no permitida"); return@launch }

                // 2) si ya está descargado y verificado, no se vuelve a bajar
                val apk = apkFile(mm)
                if (apk.exists() && sp.getString("verified_apk", "") == apk.name && verify(apk, mm) == null) {
                    UpdateUi.readyToInstall = true
                } else {
                    apk.delete()
                    download(mm, apk)
                    val problem = verify(apk, mm)
                    if (problem != null) {
                        apk.delete(); File(apk.path + ".part").delete()
                        sp.edit().remove("verified_apk").apply()
                        fail(DownloadFailure.VERIFY, problem.text)
                        return@launch
                    }
                    sp.edit().putString("verified_apk", apk.name).apply()
                    UpdateUi.readyToInstall = true
                }
                UpdateUi.progress = 1f
                install(mm)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                val k = if (e is StorageFull) DownloadFailure.STORAGE else kindOf(e)
                fail(k, (e.message ?: "").take(120))
            } finally {
                UpdateUi.downloading = false
            }
        }
    }

    private class StorageFull : IOException("Sin espacio")

    private fun fail(k: DownloadFailure, detail: String) {
        UpdateUi.failure = k; UpdateUi.failureDetail = detail
        UpdateUi.status = "No se actualizó: ${k.text}"
    }

    /** Descarga con reanudación (Range) a `<apk>.part`. Mide los bytes en el contador de datos como «appupdate». */
    private suspend fun download(m: UpdateManifest, apk: File) {
        val part = File(apk.path + ".part")
        var offset = resumeOffset(if (part.exists()) part.length() else 0L, m.sizeBytes)
        if (offset < 0L) { part.delete(); offset = 0L }
        // espacio: lo que falta + margen
        val free = runCatching { StatFs(apk.parentFile!!.path).availableBytes }.getOrDefault(Long.MAX_VALUE)
        if (m.sizeBytes > 0 && free < neededFreeBytes(m.sizeBytes, offset)) throw StorageFull()
        if (m.sizeBytes > 0 && offset == m.sizeBytes) { part.renameTo(apk); return }

        val c = URL(m.apkUrl).openConnection() as HttpURLConnection
        var rx = 0L
        try {
            c.connectTimeout = 12_000; c.readTimeout = 20_000
            c.instanceFollowRedirects = true
            c.setRequestProperty("User-Agent", "Arcadia")
            c.setRequestProperty("Accept-Encoding", "identity")         // el hash es del archivo tal cual
            if (offset > 0) c.setRequestProperty("Range", "bytes=$offset-")
            val code = c.responseCode
            if (code != 200 && code != 206) throw IOException("HTTP $code")
            var start = offset
            if (offset > 0) {
                if (code == 206 && contentRangeStart(c.getHeaderField("Content-Range")) == offset) { /* sigue donde quedó */ }
                else { start = 0L; part.delete() }                      // el servidor ignoró el Range: de cero
            } else if (code == 206) throw IOException("Respuesta parcial inesperada")
            val total = if (m.sizeBytes > 0) m.sizeBytes else (start + c.contentLengthLong.coerceAtLeast(0L))
            RandomAccessFile(part, "rw").use { raf ->
                raf.seek(start)
                c.inputStream.use { inp ->
                    val buf = ByteArray(64 * 1024)
                    var done = start
                    var lastUi = 0L
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = inp.read(buf)
                        if (n < 0) break
                        raf.write(buf, 0, n)
                        done += n; rx += n
                        if (m.sizeBytes > 0 && done > m.sizeBytes) throw IOException("El archivo es más grande de lo anunciado")
                        val t = System.currentTimeMillis()
                        if (t - lastUi > 250) {
                            lastUi = t
                            UpdateUi.downloadedBytes = done
                            UpdateUi.progress = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else 0f
                        }
                    }
                    UpdateUi.downloadedBytes = done
                }
            }
        } finally {
            c.disconnect()
            DataMeter.add("appupdate", rx, 400L)
        }
        if (m.sizeBytes > 0 && part.length() != m.sizeBytes) throw IOException("Descarga incompleta (${part.length()} de ${m.sizeBytes} bytes)")
        if (!part.renameTo(apk)) { part.copyTo(apk, true); part.delete() }
    }

    /** Verifica tamaño, SHA-256, paquete, versión y firma. null = todo bien. */
    private fun verify(apk: File, m: UpdateManifest): ApkProblem? {
        UpdateUi.status = "Verificando…"
        return verifyApk(readApk(apk), installed(), installedSigners(), m, apk.length(), Security.sha256(apk))
    }

    // ------------------------------------------------------------ instalación
    fun canInstall(): Boolean = Build.VERSION.SDK_INT < 26 || ctx.packageManager.canRequestPackageInstalls()

    /** Abre la pantalla de Android donde se permite instalar desde Arcadia. */
    fun openInstallPermissionSettings(c: Context) {
        runCatching {
            c.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, android.net.Uri.parse("package:" + c.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    /**
     * Instala el APK ya verificado. Android muestra su propia confirmación: no se puede (ni se intenta) saltear.
     * Todo el trabajo pesado (verificar de nuevo y copiar el APK a Android) corre en un hilo de fondo: antes se hacía en el
     * principal y la pantalla se trababa. Mientras tanto [UpdateUi.installing] muestra una guía de lo que va a pasar.
     */
    fun install(m: UpdateManifest? = null) {
        if (UpdateUi.installing) return
        val mm = m ?: ((UpdateUi.decision as? UpdateDecision.Offer)?.m ?: (UpdateUi.decision as? UpdateDecision.Forced)?.m) ?: return
        UpdateUi.installing = true
        App.scope.launch(Dispatchers.IO) {
            val committed = try { installNow(mm) } catch (e: Throwable) { fail(DownloadFailure.IO, "No se pudo iniciar la instalación: " + (e.message ?: "").take(100)); false }
            if (!committed) UpdateUi.installing = false
        }
    }

    /** true si la instalación quedó entregada a Android (ahí se espera su respuesta). */
    private fun installNow(mm: UpdateManifest): Boolean {
        val apk = apkFile(mm)
        if (!apk.exists() || sp.getString("verified_apk", "") != apk.name) { UpdateUi.readyToInstall = false; return false }
        if (!canInstall()) { UpdateUi.needsInstallPermission = true; return false }
        UpdateUi.needsInstallPermission = false
        // última comprobación antes de instalar (por si el archivo cambió en disco)
        val p = verify(apk, mm)
        if (p != null) { apk.delete(); sp.edit().remove("verified_apk").apply(); UpdateUi.readyToInstall = false; fail(DownloadFailure.VERIFY, p.text); return false }
        return runCatching {
            val pi = ctx.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(ctx.packageName)
                if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
            val id = pi.createSession(params)
            pi.openSession(id).use { s ->
                apk.inputStream().use { inp -> s.openWrite("arcadia.apk", 0, apk.length()).use { out -> inp.copyTo(out); s.fsync(out) } }
                val intent = Intent(ACTION_RESULT).setClass(ctx, InstallResultReceiver::class.java).setPackage(ctx.packageName)
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
                sp.edit().putInt("installing_code", mm.versionCode).apply()   // al volver a abrir se comprueba que quedó instalada
                s.commit(PendingIntent.getBroadcast(ctx, id, intent, flags).intentSender)
            }
            UpdateUi.status = "Android te va a pedir confirmar la instalación."
            true
        }.getOrElse {
            sp.edit().remove("installing_code").apply()
            fail(DownloadFailure.IO, "No se pudo iniciar la instalación: " + (it.message ?: "").take(100))
            false
        }
    }

    /** Resultado que informa Android (lo llama InstallResultReceiver). */
    fun onInstallResult(status: Int, message: String?) {
        if (status != PackageInstaller.STATUS_SUCCESS) UpdateUi.installing = false
        when (status) {
            PackageInstaller.STATUS_SUCCESS -> UpdateUi.status = "Instalación completada."
            PackageInstaller.STATUS_FAILURE_ABORTED -> {
                sp.edit().remove("installing_code").apply(); UpdateUi.status = "Instalación cancelada. Podés reintentar cuando quieras."
                UpdateUi.dialogOpen = true; toast("Instalación cancelada")
            }
            PackageInstaller.STATUS_FAILURE_CONFLICT, PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> {
                sp.edit().remove("installing_code").remove("verified_apk").apply()
                fail(DownloadFailure.VERIFY, "Android rechazó el paquete por firma incompatible (${message ?: ""}). No se tocó nada de tu biblioteca.")
            }
            PackageInstaller.STATUS_FAILURE_BLOCKED, PackageInstaller.STATUS_FAILURE_INVALID -> {
                sp.edit().remove("installing_code").apply()
                if (status == PackageInstaller.STATUS_FAILURE_INVALID) sp.edit().remove("verified_apk").apply()
                fail(DownloadFailure.IO, installFailureText(status, message) ?: "Android rechazó la instalación.")
            }
            PackageInstaller.STATUS_FAILURE_STORAGE -> { sp.edit().remove("installing_code").apply(); fail(DownloadFailure.STORAGE, message ?: "") }
            else -> { sp.edit().remove("installing_code").apply(); fail(DownloadFailure.IO, "Android informó un error de instalación (${message ?: status}).") }
        }
    }

    /** Página de lanzamientos, por si el usuario prefiere bajar el APK desde el navegador. */
    fun releasesPageUrl(): String? = repo().takeIf { manifestUrlFor(it) != null }?.let { "https://github.com/$it/releases/latest" }
}
