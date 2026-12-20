# Registro de progreso — Arcadia 6.2

Hecho en 6.2: actualizador GitHub + workflows + versión única, copia/recuperación de la BD, defaults solo para instalaciones nuevas, quitar colas múltiples y omitir silencios, letras automáticas, favorito de artista, listas sin tope, encuadre de fotos, asistente de bienvenida.

**Pendiente (no se hizo)**: rediseño y comparación de resolución de audio (§3), transmisión real a Cast/Alexa, cabecera panorámica y secciones del perfil de artista, bordes iluminados del reproductor, fade mejorado, estadísticas de consumo por rubro con gráficos, widgets personalizables, completar álbumes en segundo plano con año, revisión del índice A–Z, mediciones de rendimiento, pruebas en dispositivo.

**Primeros archivos a mirar si el primer build falla**: `download/AppUpdater.kt`, `ui/UpdateHost.kt`, `ui/Onboarding.kt`, `ui/LibraryScreen.kt` (lista de listas), `ui/Common.kt` (`PersonPhoto`), `data/DbSafety.kt`, `app/build.gradle.kts` (firma y `resValue`).

---

# Registro de progreso — Arcadia 6.0

Estado del trabajo al momento de armar el ZIP final. Detalle por punto de la especificación en `AUDITORIA.md`.

## Hecho (por bloques)
1. **Base**: auditoría de la v5; versión 6.0; `applicationId` sin cambios; base de datos sin cambios de esquema.
2. **Red y ahorro**: capa de red única con modos de consumo, contador de datos, privacidad generada desde las reglas.
3. **Música**: búsqueda, álbumes completos, catálogo local, artistas, radios, recomendaciones, información de canciones y datos técnicos.
4. **Biblioteca**: índice A-Z, orden manual, duplicados, almacenamiento (limpieza), importación local, importación de Spotify.
5. **Reproductor**: fondo previo, cola con arrastre, botón "anterior", gestos, vibración, animaciones, "está sonando".
6. **Portadas**: detección de bordes, editor, restaurar, por canción o álbum.
7. **Seguridad y descargas**: validación de enlaces/nombres/rutas, actualización de yt-dlp con SHA-256, validación de archivos, reintentos.
8. **Copias**: formato v3 compatible con v1 y v2, copia automática opcional.
9. **Froom**: historias, períodos, exportación a MP4 y tarjetas, avisos, historial local.
10. **Widgets**: cuatro tamaños personalizables.
11. **Marca final**: logo de 5 barras (violeta / gris violáceo / coral sobre noche) en íconos, paleta, textos, widgets y documentos.
12. **Revisión estática**: sintaxis, imports, íconos, recursos, manifiesto, llamadas internas. Un error real corregido (import de `NetFeature`), tres íconos cambiados por seguros, `okhttp` declarado.

## Pendiente / no hecho
| Qué | Motivo / alternativa |
|---|---|
| Compilar con Gradle y probar en dispositivo | No hay Android SDK ni Maven en el entorno de trabajo. **Es lo primero que hay que hacer.** |
| Medir datos y batería | Necesita un dispositivo; no se afirma ninguna cifra. |
| Migración de canciones al cambiar de carpeta | No se hizo para no arriesgar tu música sin poder probarlo. |
| Firmas GPG de yt-dlp | Solo SHA-256. |
| Froom: música de acompañamiento, detalle/reproducción desde escenas, período personalizado, audio en el MP4 | No implementado. |
| `play_events` (tabla de la v5) | Existe pero nadie la escribe; Froom usa `play_log`. Se dejó para no tocar el esquema. |
| Revisión por revisores independientes | Se cortó por el límite de uso; no aportó nada. |

## Si la primera compilación falla
Los puntos con más riesgo de error de compilación (por ser código de Android/Compose que no se pudo compilar):
1. `ui/SwipeRow.kt` (API de `SwipeToDismissBox` de Material3 1.3.0).
2. `data/FroomVideo.kt` (`MediaCodec` / `MediaMuxer`) y `ui/Wrapped.kt`.
3. `widget/PlayerWidgets.kt` (RemoteViews, cuatro layouts nuevos).
4. `ui/CoverEditor.kt`, `ui/SpotifyImportScreen.kt`, `ui/AzIndex.kt`.
Cualquier error de Gradle indica archivo y línea; todos los archivos están comentados en español.

## Punto de continuación
Compilar → corregir lo que marque Gradle → probar en un dispositivo con los modos de consumo, widgets y Froom → medir datos y batería.


## Pendiente tras la 6.1
- §5 memoria persistente de recomendaciones/radios (recomendado, escuchado, ignorado) y rotación.
- §6 revisión de homónimos en artistas y orden cronológico de discografía.
- §15 paginación de playlists muy grandes (hoy sin tope pero se cargan completas).
- §16 crear colas desde el menú de canción/álbum/artista (hoy: guardar la cola actual y cambiar entre colas) y colas de radio con continuación.
- §3 Cast / Alexa / DLNA (ver `DISPOSITIVOS.md`).
- Archivos nuevos o muy cambiados que más probablemente fallen en el primer build: `ui/LyricsCard.kt`, `ui/DeleteFile.kt`, `player/PlaybackService.kt`, `ui/AppRoot.kt` (superposición), `ui/OutputDevices.kt`, `data/QueueStore.kt`.
