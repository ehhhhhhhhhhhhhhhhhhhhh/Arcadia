package com.bibliotecayt.ui

import android.content.Context
import android.content.Intent
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

/** Botón del reproductor para ver por dónde sale el audio y cambiarlo (abre el panel nativo del sistema; Arcadia no integra Cast/DLNA/Alexa por su cuenta: sin el SDK de Cast no se puede transmitir a un Nest Hub con su portada). */
@Composable
fun OutputDeviceButton(fg: Color) {
    var open by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    // un toque: el panel nativo de Android con los dispositivos disponibles (Bluetooth, parlantes, Cast del sistema…). Si el teléfono no lo tiene, el diálogo de siempre.
    IconButton(onClick = {
        val ok = Build.VERSION.SDK_INT >= 29 && runCatching {
            ctx.startActivity(Intent(Settings.Panel.ACTION_VOLUME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.isSuccess
        if (!ok) open = true
    }) { Icon(Icons.Default.Cast, "Salida de audio", tint = fg) }
    if (open) OutputDialog { open = false }
}

private fun typeLabel(t: Int): String? = when (t) {
    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Bluetooth"
    AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "Auriculares con cable"
    AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_ACCESSORY -> "USB"
    AudioDeviceInfo.TYPE_HDMI, AudioDeviceInfo.TYPE_HDMI_ARC -> "HDMI (TV / equipo)"
    AudioDeviceInfo.TYPE_HEARING_AID -> "Audífono"
    else -> null       // parlante o auricular del propio teléfono: no se lista como "externo"
}

/** Salidas externas conectadas ahora (nombre + tipo). */
private fun connectedOutputs(ctx: Context): List<String> {
    val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return emptyList()
    return runCatching {
        am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).mapNotNull { d ->
            typeLabel(d.type)?.let { t -> val n = d.productName?.toString().orEmpty(); if (n.isBlank()) t else "$t · $n" }
        }.distinct()
    }.getOrDefault(emptyList())
}

@Composable
private fun OutputDialog(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val outs = remember { connectedOutputs(ctx) }
    fun open(action: String) { runCatching { ctx.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.onFailure { com.bibliotecayt.data.toast("Tu teléfono no tiene esa pantalla") } }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Salida de audio") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(if (outs.isEmpty()) "Ahora suena por el parlante o los auriculares del teléfono." else "Conectado ahora:", style = MaterialTheme.typography.bodyMedium)
                outs.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
                OutlinedButton(onClick = {
                    open(if (Build.VERSION.SDK_INT >= 29) Settings.Panel.ACTION_VOLUME else Settings.ACTION_SOUND_SETTINGS)
                }, Modifier.fillMaxWidth()) { Text("Cambiar de dispositivo") }
                OutlinedButton(onClick = { open(Settings.ACTION_BLUETOOTH_SETTINGS) }, Modifier.fillMaxWidth()) { Text("Ajustes de Bluetooth") }
                OutlinedButton(onClick = { open(Settings.ACTION_CAST_SETTINGS) }, Modifier.fillMaxWidth()) { Text("Transmitir a una TV o Chromecast") }
                Text(
                    "Bluetooth, USB y cable funcionan solos: el audio sale por donde el sistema lo mande y se pausa si desenchufás los auriculares (se puede cambiar en Ajustes). " +
                        "Chromecast, Alexa y DLNA no están integrados en la app: se usan desde el sistema.",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Cerrar") } }
    )
}
