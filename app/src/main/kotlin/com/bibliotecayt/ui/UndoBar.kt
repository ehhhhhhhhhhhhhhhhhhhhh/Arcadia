package com.bibliotecayt.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.bibliotecayt.data.Undo
import kotlinx.coroutines.delay

/** Barra «Deshacer» de [Undo] (quitar de una lista, eliminar una lista…). Se ubica sobre el mini reproductor. */
@Composable
fun BoxScope.UndoHost() {
    val item by Undo.current.collectAsState()
    // se recuerda el último texto para que no se vacíe mientras la barra se esconde con animación
    var shown by remember { mutableStateOf(item) }
    if (item != null) shown = item
    val fileUndoOpen = DeleteFileUi.undo != null

    item?.let { cur -> LaunchedEffect(cur.id) { delay(Undo.SHOW_MS); Undo.dismiss(cur.id) } }

    AnimatedVisibility(
        visible = item != null,
        modifier = Modifier.align(Alignment.BottomCenter).padding(start = 16.dp, end = 16.dp, bottom = if (fileUndoOpen) 210.dp else 150.dp),
        enter = fadeIn() + slideInVertically { it / 2 },
        exit = fadeOut() + slideOutVertically { it / 2 }
    ) {
        Surface(shape = RoundedCornerShape(12.dp), tonalElevation = 6.dp, shadowElevation = 6.dp) {
            Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 2.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(shown?.message ?: "", Modifier.weight(1f, fill = false), style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = { Undo.perform() }) { Text("Deshacer") }
            }
        }
    }
}
