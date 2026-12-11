package com.bibliotecayt.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bibliotecayt.data.extractUrl
import com.bibliotecayt.download.DlJob
import com.bibliotecayt.download.DownloadManager
import com.bibliotecayt.download.Status

@Composable
fun DownloadsScreen(onUrl: (String) -> Unit) {
    val jobs by DownloadManager.jobs.collectAsState()
    var link by remember { mutableStateOf("") }
    val clip = LocalClipboardManager.current

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = link,
                onValueChange = { link = it },
                singleLine = true,
                label = { Text("Link de YouTube") },
                trailingIcon = {
                    IconButton(onClick = { clip.getText()?.text?.let { link = it } }) {
                        Icon(Icons.Default.ContentPaste, "Pegar")
                    }
                },
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = { extractUrl(link)?.let { onUrl(it); link = "" } },
                enabled = extractUrl(link) != null
            ) { Text("Buscar") }
        }
        if (jobs.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { DownloadManager.clearFinished() }) { Text("Limpiar terminadas") }
            }
        }
        if (jobs.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    "No hay descargas.\nPegá un link arriba, usá la pestaña YouTube\no compartí un video a esta app.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn {
                items(jobs.reversed(), key = { it.id }) { JobRow(it) }
            }
        }
    }
}

@Composable
private fun JobRow(j: DlJob) {
    ListItem(
        headlineContent = { Text(j.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            Column {
                val status = when (j.status) {
                    Status.QUEUED -> "En cola · ${j.qualityLabel}"
                    Status.RUNNING -> j.note ?: ("${(j.progress * 100).toInt()}% · ${j.qualityLabel}" +
                        (if (j.etaSec > 0) " · faltan ${j.etaSec}s" else ""))
                    Status.DONE -> "Listo · ${j.qualityLabel}"
                    Status.ERROR -> "Error: ${j.error ?: ""}"
                    Status.CANCELED -> "Cancelada"
                }
                Text(
                    status, maxLines = 3, overflow = TextOverflow.Ellipsis,
                    color = if (j.status == Status.ERROR) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (j.status == Status.RUNNING || j.status == Status.QUEUED) {
                    LinearProgressIndicator(
                        progress = { j.progress },
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp)
                    )
                }
            }
        },
        trailingContent = {
            when (j.status) {
                Status.QUEUED, Status.RUNNING ->
                    IconButton(onClick = { DownloadManager.cancel(j.id) }) { Icon(Icons.Default.Close, "Cancelar") }
                Status.ERROR, Status.CANCELED ->
                    IconButton(onClick = { DownloadManager.retry(j.id) }) { Icon(Icons.Default.Refresh, "Reintentar") }
                Status.DONE -> Icon(Icons.Default.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
            }
        }
    )
}
