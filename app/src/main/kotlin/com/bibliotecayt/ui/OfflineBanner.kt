package com.bibliotecayt.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.bibliotecayt.data.Connectivity

/**
 * Aviso compacto cuando no hay conexión. Connectivity es observable y actualiza
 * la visibilidad cuando el monitor de red cambia su estado.
 */
@Composable
fun OfflineBanner(
    showButton: Boolean = true,
    onOpenDownloads: () -> Unit
) {
    AnimatedVisibility(
        visible = !Connectivity.isOnline,
        enter = fadeIn(),
        exit = fadeOut()
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                androidx.compose.material3.Icon(
                    imageVector = Icons.Default.WifiOff,
                    contentDescription = null
                )
                Text(
                    text = "Sin conexión a Internet",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f)
                )
                if (showButton) {
                    TextButton(onClick = onOpenDownloads) {
                        Text("Descargas")
                    }
                }
            }
        }
    }
}
