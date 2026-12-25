package com.bibliotecayt.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.bibliotecayt.App
import com.bibliotecayt.data.*
import com.bibliotecayt.download.AppUpdater
import com.bibliotecayt.download.UpdateUi
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

private fun dateText(ms: Long) = SimpleDateFormat("d 'de' MMMM 'de' yyyy", Locale("es")).format(Date(ms))

/**
 * Avisos de actualización de Arcadia. Un solo lugar para todo el flujo: aviso, datos móviles, descarga,
 * permiso de instalación, fallas y actualización obligatoria.
 */
@Composable
fun UpdateHost() {
    val ctx = LocalContext.current
    val d = UpdateUi.decision
    val m = (d as? UpdateDecision.Offer)?.m ?: (d as? UpdateDecision.Forced)?.m ?: return
    val forced = d is UpdateDecision.Forced
    val me = remember { AppUpdater.installed() }
    var showNotes by remember(m.versionCode) { mutableStateOf(false) }
    val failure = UpdateUi.failure

    fun openBrowser() = AppUpdater.releasesPageUrl()?.let { u -> runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }

    // ---- permiso de Android para instalar desde Arcadia
    if (UpdateUi.needsInstallPermission) {
        AlertDialog(
            onDismissRequest = { UpdateUi.needsInstallPermission = false },
            title = { Text("Permitir instalar actualizaciones") },
            text = { Text("Android pide que autorices a Arcadia a instalar su propia actualización. Se abre la pantalla de ajustes: activá «Permitir desde esta fuente» y volvé. Tus datos no se tocan.") },
            confirmButton = { TextButton(onClick = { AppUpdater.openInstallPermissionSettings(ctx) }) { Text("Abrir ajustes") } },
            dismissButton = { TextButton(onClick = { UpdateUi.needsInstallPermission = false }) { Text("Ahora no") } }
        )
        return
    }

    // ---- descargando
    if (UpdateUi.downloading) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text("Descargando Arcadia ${m.versionName}") },
            text = {
                Column {
                    if (m.sizeBytes > 0) LinearProgressIndicator(progress = { UpdateUi.progress }, Modifier.fillMaxWidth())
                    else LinearProgressIndicator(Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    Text(if (m.sizeBytes > 0) "${sizeText(UpdateUi.downloadedBytes)} de ${sizeText(m.sizeBytes)}" else sizeText(UpdateUi.downloadedBytes), style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(4.dp))
                    Text(UpdateUi.status.ifBlank { "Se verifica antes de instalar. Podés seguir usando la app." }, style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = { TextButton(onClick = { AppUpdater.pause() }) { Text("Pausar") } }
        )
        return
    }

    // ---- aviso de datos móviles
    if (UpdateUi.confirmMetered) {
        AlertDialog(
            onDismissRequest = { UpdateUi.confirmMetered = false },
            title = { Text("Estás con datos móviles") },
            text = { Text("La descarga usa unos ${sizeText(m.sizeBytes)}. Si querés, esperá a tener Wi-Fi.") },
            confirmButton = { TextButton(onClick = { AppUpdater.start() }) { Text("Descargar igual") } },
            dismissButton = { TextButton(onClick = { UpdateUi.confirmMetered = false }) { Text("Esperar al Wi-Fi") } }
        )
        return
    }

    // ---- instalando: guía paso a paso (antes la app quedaba muda mientras Android trabajaba)
    if (UpdateUi.installing) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text("Instalando Arcadia ${m.versionName}") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Spacer(Modifier.height(12.dp))
                    Text("1. Android te muestra una pantalla para confirmar: tocá «Instalar». Si aparece «Instalar de todas formas» (Play Protect), elegí esa opción: es Arcadia.")
                    Spacer(Modifier.height(8.dp))
                    Text("2. Cuando termina, Arcadia se cierra sola. Es normal. Te llega una notificación para abrirla de nuevo, o abrila desde su ícono.")
                    Spacer(Modifier.height(8.dp))
                    Text("Tus canciones, listas y ajustes se conservan.", style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = { TextButton(onClick = { UpdateUi.installing = false }) { Text("Ocultar") } }
        )
        return
    }

    // ---- falla
    if (failure != null && (UpdateUi.dialogOpen || forced)) {
        AlertDialog(
            onDismissRequest = { if (!forced) UpdateUi.failure = null },
            title = { Text("No se pudo actualizar") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(failure.text)
                    if (UpdateUi.failureDetail.isNotBlank()) { Spacer(Modifier.height(6.dp)); Text(UpdateUi.failureDetail, style = MaterialTheme.typography.bodySmall) }
                    Spacer(Modifier.height(6.dp))
                    Text("No se instaló nada y tu biblioteca está intacta.", style = MaterialTheme.typography.bodySmall)
                    if (forced) { Spacer(Modifier.height(6.dp)); Text("Esta versión es obligatoria. Podés reintentar, bajar el APK desde el navegador o seguir un rato sin actualizar si el problema es de conexión.", style = MaterialTheme.typography.bodySmall) }
                }
            },
            confirmButton = {
                Column(horizontalAlignment = androidx.compose.ui.Alignment.End) {
                    if (failure.retry) TextButton(onClick = { UpdateUi.failure = null; AppUpdater.start() }) { Text("Reintentar") }
                    if (AppUpdater.releasesPageUrl() != null) TextButton(onClick = { openBrowser() }) { Text("Abrir página de descarga") }
                    if (!forced || failure.retry) TextButton(onClick = { UpdateUi.failure = null; UpdateUi.dialogOpen = false }) { Text(if (forced) "Seguir sin actualizar por ahora" else "Cerrar") }
                }
            }
        )
        return
    }

    // ---- ya descargada y verificada (por ejemplo, volvió del permiso o canceló la instalación)
    if (UpdateUi.readyToInstall && (UpdateUi.dialogOpen || forced) && !(d is UpdateDecision.Offer && d.silent)) {
        AlertDialog(
            onDismissRequest = { if (!forced) UpdateUi.dialogOpen = false },
            title = { Text("Arcadia ${m.versionName} lista para instalar") },
            text = { Text("La descarga está verificada (tamaño, SHA-256, paquete y firma). Android te va a pedir confirmar: tocá «Instalar» (o «Instalar de todas formas» si aparece Play Protect). Después Arcadia se cierra sola y la abrís de nuevo. Tus canciones, listas y ajustes se conservan.") },
            confirmButton = { TextButton(onClick = { AppUpdater.install(m) }) { Text("Instalar ahora") } },
            dismissButton = if (forced) null else ({ TextButton(onClick = { UpdateUi.dialogOpen = false }) { Text("Más tarde") } })
        )
        return
    }

    // ---- aviso de versión nueva / obligatoria
    if (d is UpdateDecision.Offer && (d.silent || !UpdateUi.dialogOpen)) return
    if (!forced && !UpdateUi.dialogOpen) return
    val deadline = (d as? UpdateDecision.Offer)?.mandatoryAtMs
    AlertDialog(
        onDismissRequest = { if (!forced) UpdateUi.dialogOpen = false },
        title = { Text(if (forced) "Hay que actualizar Arcadia" else "Nueva versión de Arcadia") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Tenés la ${me.versionName} y está disponible la ${m.versionName}" + (if (m.sizeBytes > 0) " (${sizeText(m.sizeBytes)})." else "."))
                if (forced) { Spacer(Modifier.height(6.dp)); Text("Esta actualización es obligatoria para seguir usando las funciones que dependen de esta versión. Tu música descargada y tu biblioteca se conservan.", style = MaterialTheme.typography.bodySmall) }
                else if (deadline != null) { Spacer(Modifier.height(6.dp)); Text("Es una actualización importante: se puede posponer hasta el ${dateText(deadline)}.", style = MaterialTheme.typography.bodySmall) }
                val notes = notesSummary(m.notes)
                if (notes.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    TextButton(onClick = { showNotes = !showNotes }, contentPadding = PaddingValues(0.dp)) { Text(if (showNotes) "Ocultar cambios" else "Ver cambios") }
                    if (showNotes) Text(notes, style = MaterialTheme.typography.bodySmall)
                }
                if (!AppUpdater.canInstall()) { Spacer(Modifier.height(6.dp)); Text("Android va a pedirte permiso la primera vez para instalar desde Arcadia.", style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            Column(horizontalAlignment = androidx.compose.ui.Alignment.End) {
                TextButton(onClick = { AppUpdater.start() }) { Text("Actualizar ahora") }
                if (!forced) {
                    TextButton(onClick = { AppUpdater.postpone(UPDATE_POSTPONE_SHORT_MS); UpdateUi.dialogOpen = false }) { Text("Más tarde (mañana)") }
                    TextButton(onClick = { AppUpdater.postpone(UPDATE_POSTPONE_LONG_MS); UpdateUi.dialogOpen = false }) { Text("Recordarme en 3 días") }
                }
            }
        }
    )
}
