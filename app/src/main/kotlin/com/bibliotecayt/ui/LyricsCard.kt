package com.bibliotecayt.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bibliotecayt.App
import com.bibliotecayt.data.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun LyricsCard(
    vid: String,
    song: LibSong,
    posMs: Long,
    fg: Color
) {
    val settings = App.settings
    val dao = App.db.dao()
    val saved by dao.lyricsFlow(vid).collectAsState(initial = null)
    val scope = rememberCoroutineScope()

    var loading by remember(vid) { mutableStateOf(false) }
    var editing by remember(vid) { mutableStateOf(false) }
    var draft by remember(vid) { mutableStateOf("") }
    var status by remember(vid) { mutableStateOf("") }

    suspend fun fetchLyrics() {
        if (loading) return

        loading = true
        status = "Buscando letra en LRCLIB…"

        try {
            val found = withContext(Dispatchers.IO) {
                Lyrics.fetchAndSave(song)
            }
            status = if (found) "Letra encontrada y guardada."
                else "No se encontró una letra para esta canción."
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            status = "No se pudo buscar la letra. Comprobá tu conexión."
        } finally {
            loading = false
        }
    }

    // Búsqueda automática opcional. Primero comprueba si ya existe una letra guardada.
    LaunchedEffect(vid, settings.lyricsAuto) {
        if (settings.lyricsAuto && vid.isNotBlank()) {
            val existing = withContext(Dispatchers.IO) {
                dao.lyricsOnce(vid)
            }
            if (existing == null) fetchLyrics()
        }
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.92f)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
            ) {
                Text(
                    "Letra",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row {
                    if (saved != null && !editing) {
                        TextButton(onClick = {
                            draft = saved?.plain.orEmpty()
                            editing = true
                            status = ""
                        }) {
                            Text("Editar")
                        }
                    }

                    if (!editing) {
                        TextButton(
                            onClick = { scope.launch { fetchLyrics() } },
                            enabled = !loading
                        ) {
                            Text(if (loading) "Buscando…" else if (saved == null) "Buscar letra" else "Volver a buscar")
                        }
                    }
                }
            }

            if (editing) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 140.dp),
                    placeholder = { Text("Escribí o pegá la letra…") },
                    minLines = 5,
                    maxLines = 12
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = {
                        editing = false
                        draft = ""
                    }) {
                        Text("Cancelar")
                    }

                    Button(
                        onClick = {
                            scope.launch {
                                try {
                                    withContext(Dispatchers.IO) {
                                        Lyrics.save(
                                            vid = vid,
                                            plain = draft.trim(),
                                            synced = null,
                                            edited = true
                                        )
                                    }
                                    editing = false
                                    status = "Letra guardada."
                                } catch (e: Exception) {
                                    status = "No se pudo guardar la letra."
                                }
                            }
                        },
                        enabled = draft.isNotBlank()
                    ) {
                        Text("Guardar")
                    }
                }
            } else {
                val row = saved

                if (row == null) {
                    Text(
                        "Todavía no hay una letra guardada.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        "Podés buscarla en LRCLIB o agregarla manualmente cuando haya una letra guardada.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall
                    )
                } else {
                    val lines = remember(row.synced) {
                        row.synced?.let { parseLrc(it) }.orEmpty()
                    }

                    val highlight = settings.lyricsSynced &&
                        !row.edited &&
                        lines.isNotEmpty()

                    if (highlight) {
                        val activeLine = currentLine(lines, posMs)

                        val annotated = buildAnnotatedString {
                            lines.forEachIndexed { index, line ->
                                if (index == activeLine) {
                                    withStyle(
                                        SpanStyle(
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.Bold
                                        )
                                    ) {
                                        append(line.text)
                                    }
                                } else {
                                    append(line.text)
                                }

                                if (index < lines.lastIndex) append("\n")
                            }
                        }

                        Text(
                            text = annotated,
                            fontSize = settings.lyricsSize.sp,
                            lineHeight = (settings.lyricsSize * 1.55f).sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    } else {
                        Text(
                            text = row.plain,
                            fontSize = settings.lyricsSize.sp,
                            lineHeight = (settings.lyricsSize * 1.55f).sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    if (row.edited) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Letra editada manualmente",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else if (lines.isEmpty() && row.synced != null) {
                        Text(
                            "Sincronización no disponible; se muestra la letra completa.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (loading) {
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }

            if (status.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    status,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
