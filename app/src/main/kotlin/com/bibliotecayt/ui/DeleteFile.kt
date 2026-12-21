package com.bibliotecayt.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.bibliotecayt.App
import com.bibliotecayt.data.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Estado del "eliminar el archivo descargado" que se abre al tocar el check azul (desde cualquier lista o desde el reproductor). */
object DeleteFileUi {
    var pendingVid by mutableStateOf<String?>(null)                 // pide confirmación
    var undo: Library.DeletedFile? by mutableStateOf(null)          // barra para deshacer (unos segundos)

    fun ask(vid: String) { if (App.settings.tapCheckDeletes && vid.isNotBlank()) pendingVid = vid }
}

/**
 * Diálogo de confirmación («¿Querés eliminar el archivo descargado?») y barra para deshacer.
 * Solo se borra el archivo: la canción sigue en la biblioteca con sus datos, me gusta, historial y listas.
 */
@Composable
fun BoxScope.DeleteFileHost() {
    val scope = rememberCoroutineScope()
    val byVid by Store.trackByVid.collectAsState()
    val music by Store.music.collectAsState()
    val vid = DeleteFileUi.pendingVid
    val track = vid?.let { v -> byVid[v] ?: music?.firstOrNull { trackKey(it) == v } }
    var kind by remember(vid) { mutableStateOf<DeleteKind?>(null) }

    LaunchedEffect(vid, track?.id) {
        if (vid != null && track == null) DeleteFileUi.pendingVid = null
        else if (track != null) kind = Library.deleteKindOf(track)
    }

    val k = kind
    if (track != null && k != null) {
        val bytes = remember(track.id) { Library.fileBytes(track) }
        AlertDialog(
            onDismissRequest = { DeleteFileUi.pendingVid = null },
            title = { Text(deleteDialogTitle(k)) },
            text = { Text(deleteDialogBody(k, bytes)) },
            confirmButton = {
                TextButton(onClick = {
                    DeleteFileUi.pendingVid = null
                    Haptics.fire("confirm", "click")
                    scope.launch {
                        // el borrado anterior ya no se puede deshacer
                        DeleteFileUi.undo?.let { Library.finalizeDelete(it); DeleteFileUi.undo = null }
                        val d = Library.deleteFile(track, k)
                        if (d != null) DeleteFileUi.undo = d
                        else toast(if (k == DeleteKind.EXTERNAL_REMOVE_ONLY) "Se quitó de la biblioteca (el archivo sigue en tu celular)" else "Se quitó de la biblioteca")
                    }
                }) { Text(deleteConfirmLabel(k)) }
            },
            dismissButton = { TextButton(onClick = { DeleteFileUi.pendingVid = null }) { Text("Cancelar") } }
        )
    }

    val u = DeleteFileUi.undo
    if (u != null) {
        LaunchedEffect(u) {
            delay(8_000)
            if (DeleteFileUi.undo === u) { Library.finalizeDelete(u); DeleteFileUi.undo = null }
        }
        Surface(
            Modifier.align(Alignment.BottomCenter).padding(start = 16.dp, end = 16.dp, bottom = 150.dp),
            shape = RoundedCornerShape(12.dp), tonalElevation = 6.dp, shadowElevation = 6.dp
        ) {
            Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 2.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Archivo eliminado" + (if (u.bytes > 0) " · liberaste ${freedText(u.bytes)}" else ""),
                    Modifier.weight(1f, fill = false), style = MaterialTheme.typography.bodyMedium
                )
                TextButton(onClick = {
                    Haptics.fire("confirm", "success")
                    scope.launch {
                        val ok = Library.undoDeleteFile(u)
                        DeleteFileUi.undo = null
                        toast(if (ok) "Archivo restaurado" else "No se pudo restaurar")
                    }
                }) { Text("Deshacer") }
            }
        }
    }
}
