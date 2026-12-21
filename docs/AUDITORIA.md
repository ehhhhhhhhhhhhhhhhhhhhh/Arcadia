# Arcadia 6.2 — Estado contra la especificación 6.2

Clasificación: **CÓDIGO** = confirmado leyendo el código · **JVM** = confirmado con pruebas en la JVM · **PENDIENTE** = implementado pero sin probar en Android/GitHub · **NO HECHO** = no se implementó.
Nada de Android/Compose se compiló ni se ejecutó (no hay SDK donde se trabajó).

| Punto | Estado | Detalle |
|---|---|---|
| §1 Optimización | Parcial | Auditoría por código (claves en listas, IO, caché). **Sin mediciones.** R8, Baseline Profile, JankStats, índices Room: evaluados y NO activados por riesgo (`RENDIMIENTO.md`). |
| §2 Actualizador GitHub | PENDIENTE + JVM | Lógica (versiones, políticas, SHA-256, firma, reanudación, scripts): JVM. Descarga/instalación/UI/workflows: sin probar. **Clave de firma: decisión tuya** (`ACTUALIZACIONES.md`). Sin canal beta dentro de la app ni despliegue gradual. |
| §2.8 Preservar datos | CÓDIGO | Sin cambios de esquema Room; copia previa de la BD + botón de recuperación; defaults nuevos solo para instalaciones nuevas (JVM). |
| §3 Rediseño de reproducción / comparar InnerTube, yt-dlp, servidor, proveedores | NO HECHO | Se mantiene el sistema de 6.1 (watchdog, reintentos acotados, clasificación de versiones). No hice la comparación con pruebas reales (necesita red y dispositivo). |
| §4 Recuperación y precarga | 6.1 | Sin cambios en 6.2. |
| §5 Reproductor | Parcial | Superpuesto por defecto en instalaciones nuevas. NO HECHO: bordes iluminados 85–90 %, mejora del fade, revisión de insets/Atrás. |
| §5/§17 Quitar colas múltiples y omitir silencios | CÓDIGO | Quitados. |
| §6 Transmisión | NO HECHO | Sigue el selector de salida de 6.1 (`DISPOSITIVOS.md`); Cast/Alexa no implementados. |
| §7 Artistas | Parcial | Hecho: favorito ♥ separado de Seguir (JVM+UI sin probar), ambos en la biblioteca, peso en recomendaciones, encuadre de fotos. NO HECHO: cabecera panorámica, secciones «Música / En tu biblioteca», «Mostrar más» de discografía, oyentes mensuales, foto real obligatoria para artistas de la biblioteca (siguen mostrando la portada si no hay foto guardada). |
| §8–§9 Biblioteca/Álbumes | Parcial | Defaults nuevos (Canciones primero, tradicional, orden por artista, selección larga, sin cantidad). NO HECHO: revisión del índice A–Z con scroll rápido, completar álbumes en segundo plano con año. |
| §10 Álbumes/favoritos | 6.1 | Identidad de álbum y 4 modos de guardado ya en 6.1. |
| §11 Listas | CÓDIGO | Sin tope de 300 en listas del sistema; propias primero; 5 + «Ver más»; borrar desde Biblioteca → Listas ya existía. |
| §12 Recomendaciones | Parcial | Último mes por defecto; seguidos/favoritos influyen. NO HECHO: validación extra de resultados, reinicio de scroll. |
| §13 Imágenes | Parcial | `PersonPhoto`. NO HECHO: auditoría completa de caché/bordes de YouTube. |
| §14 Letras | CÓDIGO + JVM | **Bug real:** la opción «buscar sola» no la leía ningún código. Ahora busca al cambiar de canción; 25 sp. |
| §15 Tema | 6.1 | Violeta + coral ya aplicados. |
| §16 Widgets | 6.1 | Sin cambios. |
| §17 Defaults | JVM | Tabla aplicada con las salvedades de abajo. |
| §18 Tutorial | PENDIENTE + JVM | 8 pasos, salteable, repetible. **No resalta elementos reales** con un foco: muestra la pantalla real detrás de una tarjeta. |
| §19 Permisos | Parcial | Notificaciones al empezar a sonar. Resto sin cambios. |
| §20 Estadísticas | NO HECHO | Sigue el contador de 6.1 (se agregó el rubro «appupdate»). |
| §21 Pruebas reales | NO HECHO | 391 pruebas JVM de la lógica pura. Ninguna prueba de reproducción, rendimiento, batería ni del actualizador en un dispositivo. |

## Interpretaciones de la tabla de defaults
- «Menú: Tradicional» = `navStyle=classic` (una sola pestaña Biblioteca). «Navegación/Barra: Compacta» ya era el estado actual y no se tocó.
- «Historial: último mes» = fuente de recomendaciones «Solo lo reciente» (30 días).
- «Fotos reales» / «Perfiles completos» = el ajuste de perfiles de artista.
- La tabla no menciona letras automáticas; las dejé **activadas** en instalaciones nuevas porque la especificación pide que funcionen.

# Arcadia 6.0 — Auditoría contra la especificación

Estado de cada punto de `Prompt_Arcadia.txt`, **medido contra el código real** (no contra lo que se pretendía hacer).

**Cómo leer los estados**

| Marca | Significa |
|---|---|
| ✅ | Implementado. La lógica pura (sin Android) está cubierta por pruebas JVM que se ejecutan de verdad (ver `PRUEBAS.md`). |
| 🟦 | Implementado, pero la parte de Android/Compose **no se pudo compilar ni probar en un dispositivo** en el entorno donde se trabajó (no hay Android SDK ni acceso a Maven). El primer *Gradle build* lo confirma. |
| 🟡 | Parcial: se hizo una parte y se indica qué falta. |
| ❌ | No implementado. Se explica por qué y qué alternativa hay. |

> Importante: ninguna parte de la interfaz se probó en un dispositivo. Lo que se verificó es la lógica pura, la sintaxis, los imports, los recursos y el manifiesto (ver `PRUEBAS.md`). Las mediciones de ahorro de datos/batería **no se midieron**: no se afirma ninguna cifra.

---

## 0. Auditoría del proyecto
✅ Hecha sobre el código de la v5 (`BibliotecaYT_5.zip`) y registrada en este archivo, `PROGRESO.md` y `CHANGELOG.md`. Stack verificado contra el código real: Kotlin, Compose (BOM 2024.10.01, Material3 1.3.0), Room 2.6.1 (base v6, migración 5→6), Media3 1.4.1, Coil 2.7.0, youtubedl-android 0.17.2 (yt-dlp + FFmpeg), InnerTube (YouTube Music), LRCLIB, iTunes Search y la API de GitHub para el motor de descargas. **Corrección respecto a la especificación:** la app no usa Python propio; el motor de descargas es la librería youtubedl-android.

## 1. Identidad: ARCADIA
🟦 Nombre, textos, ícono (adaptativo + monocromo + notificación + `mipmap` heredados), pantalla de inicio y paleta nuevos. `applicationId` sigue siendo `com.bibliotecayt` (no se cambió, así se actualiza encima de la versión anterior).
- **Cambio pedido por vos:** el logo definitivo es el de las 5 barras (violeta apagado, gris violáceo claro y un centro rojo coral sobre fondo noche), que reemplaza al verde/durazno original de la especificación. Paleta en `ui/ArcadiaPalette.kt` (probada: contraste ≥ 4,5 para texto y ≥ 3 para controles, modo claro y oscuro).
- Íconos en `res/drawable/ic_launcher_foreground.xml`, `ic_launcher_monochrome.xml`, `ic_app.xml`, `ic_notification.xml`; originales en `docs/arcadia_logo_original.png` y `docs/arcadia_icono_512.png`.

## 2. Buscador inteligente
✅🟦 `data/SearchRank.kt` (puntaje combinado de coincidencia de título/artista y señales de YouTube Music; diferencia canción/álbum/artista), `ui/SearchScreen.kt`. Pruebas: `SearchRankTest`.
Límite: no existe un contador público de reproducciones, así que la "popularidad" es la que da YouTube Music (posición y tipo de resultado), no un conteo propio.
Extras: resultados "listos" de antemano (`searchWarm`), reproducir con un toque, acción rápida por fila, efecto "está sonando".

## 3. Álbumes completos y automáticos
✅🟦 Orden real por disco y pista con alternativas si faltan metadatos (`data/AlbumLogic.kt`, `AlbumLogicTest`); completar álbum a mano o solo (`data/AlbumAuto.kt`: de a uno, con pausa, no repite, reintenta a los 7 días, respeta el modo de consumo); catálogo local para no volver a pedir (`data/Catalog.kt`); pantalla de álbum (`ui/AlbumScreen.kt`); modos de biblioteca `albumSongsMode` (guardadas/todas/ambas) y `albumListFilter` (biblioteca / con ♥ / escuchados); orden manual de álbumes. Desactivable: `albumAutoComplete` y `albumAutoPlay` vienen **apagados** de fábrica.

## 4. Portadas e imágenes
✅🟦 Detección de bordes lisos (mediana por lado, hasta 3 pasadas, con rechazo si recorta de más), recorte cuadrado, ajuste de brillo/contraste/saturación, "Mejorar", vista previa, guardar y **recuperar la anterior** (`data/CoverFix.kt`, `data/Covers.kt`, `ui/CoverEditor.kt`). Se aplica a una canción o a todo el álbum (solo las canciones que son de ese álbum). Pruebas: `CoverFixTest`. La corrección automática de bordes al elegir una imagen es opcional (`coverAutoBorders`, apagada).
Imágenes pedidas al tamaño con que se muestran (`data/ImagePolicy.kt`).

## 5. Artistas y discografías
✅🟦 Perfil con foto, biografía, discografía cronológica, sencillos, colaboraciones y más conocidas, con carga progresiva y caché (`ui/ArtistScreen.kt`, `data/ArtistLogic.kt`, `data/Catalog.kt`). Seguir/dejar de seguir, y tres modos (`artistMode`: seguidos / todos / ambos por separado). Todo se apaga con `artistProfiles` (apagado de fábrica). Pruebas: `ArtistLogicTest`.

## 6. Radios inteligentes
✅🟦 Modos: **artista** (nunca incorpora otros artistas), **similares** (varios artistas sin que uno llene la lista) y **descubrir** (artistas que todavía no tenés). Modo por defecto configurable; se pueden desactivar. Desde canción, álbum o artista (`data/Radios.kt`, `data/RecoLogic.kt`). La especificación decía "cuatro modalidades" pero listaba tres; se implementaron las tres listadas.

## 7. Índice A-Z y orden manual
✅🟦 Índice (rueda, indicador lateral o burbuja; letras activables) para canciones, álbumes y artistas (`ui/AzIndex.kt`, `data/IndexLogic.kt`; probado con ñ, tildes y símbolos). Orden manual de álbumes y playlists que se conserva (`ui/Reorder.kt`). Apagado de fábrica (`azIndex`).

## 8. Navegación y pestañas
✅🟦 Tres diseños (`navDesign`: compacto / clásico con indicador disimulado / moderno). Causa de los errores de pestañas corregida en la lógica de estado (`data/NavLogic.kt`: una sola fuente de verdad para la pestaña marcada, con la regla "la pedida, si no la de inicio, si no la primera"); pruebas `NavLogicTest`. Pestañas ocultables, reordenables y con nombre editable (`tabNames`).

## 9. Buscador de ajustes
✅🟦 Buscador local sin Internet, tolerante a mayúsculas, tildes y errores chicos; muestra el nombre exacto y dónde está, y abre el ajuste (`data/SettingsIndex.kt`). Una prueba obliga a que **cada ajuste de la pantalla esté en el índice** y viceversa (`SettingsIndexTest`).

## 10. Reproductor: fondo
✅🟦 Colores de la portada calculados y guardados antes de entrar (`ui/CoverTonesStore.kt`, `data/CoverPalette.kt`, pruebas `CoverPaletteTest`). Modos: suave, inmediato, estático, apagado; origen del color (mezcla / dominante / bordes) e intensidad.

## 11. Archivos y almacenamiento
🟡 Hecho: acceso a la carpeta, explicación de dónde se guardan, elegir carpeta de descargas (SAF), exportar/compartir, importar música que ya tenés, **limpieza** de temporales/incompletos sin tocar música de la biblioteca (`data/Storage.kt`, `data/StorageLogic.kt`, `ui/StorageDialog.kt`; prueba `StorageLogicTest`).
❌ **Falta: la migración automática de canciones al cambiar de carpeta** (copiar, verificar integridad, actualizar rutas y borrar originales). No se implementó porque borrar originales sin poder probarlo en un dispositivo ponía en riesgo tu música. Alternativa: exportar/restaurar con la copia de seguridad o mover los archivos y volver a importarlos.

## 12. Importar desde Spotify
✅🟦 Archivos oficiales de exportación (CSV y JSON: playlists, biblioteca, historial) y enlace de playlist; revisión de coincidencias dudosas, lista de no encontradas, máximo 500 por importación, una búsqueda por vez con pausa (`data/SpotifyLogic.kt`, `data/SpotifyImport.kt`, `ui/SpotifyImportScreen.kt`; `SpotifyLogicTest`). Solo metadatos; no se extrae audio.
Límite: la lectura por **enlace** depende del formato interno de la página de Spotify, que no se pudo verificar contra la página real; puede cambiar o traer solo las primeras ~100 canciones. Los archivos exportados son el camino confiable.

## 13. Cola de reproducción
✅🟦 Arrastre con vista sincronizada con el reproductor, sin duplicados ni pérdidas, y persistencia (`ui/Reorder.kt`, `data/QueueMirror.kt`; `QueueMirrorTest` con movimientos rápidos y consecutivos). Al abrir la cola queda posicionada en la canción que suena.

## 14. Información de canciones
✅🟦 Campos elegibles para la biblioteca, los detalles y el reproductor (`detailFields`, `playerInfo`, `rowYear/rowGenre/rowTrackNo/rowQuality`); guardado local para no volver a consultar (`metaAuto`, `data/Enrich.kt`, `data/MetaMatch.kt`).

## 15. Rendimiento
🟦 Imágenes al tamaño real, listas con claves estables, caché y precarga acotadas, `ProfileInstaller`, animaciones más rápidas por defecto (`animScale=70`, configurable de 0 a 140). **No se midieron tiempos**; no se afirma ninguna mejora numérica.

## 16. Ahorro de datos y batería
✅🟦 Capa de red única (`data/Net.kt` + `data/NetPolicyCore.kt`): cada función (búsqueda, escuchar en la nube, precarga, imágenes, letras, portadas, metadatos, descubrimiento, artistas, descargas, actualizaciones, Spotify) tiene su regla (automático / siempre / solo Wi-Fi / nunca) según el modo **Normal / Ultra rendimiento / Ahorro / Ultra ahorro**. Contador de datos móviles gastados y aviso por tope mensual (`dataBadge`, `dataWarnMb`). Sin servicios ni tareas periódicas nuevas: lo "periódico" (resumen de Froom, completar álbumes) corre solo con la app activa.
Pruebas: `NetPolicyCoreTest`. **El objetivo "hasta 10×" no se verificó**: no hay mediciones; queda como medición pendiente en un dispositivo real.
Límite: en modo Normal la precarga ocurre solo con Wi-Fi.

## 17. Configuración general
✅🟦 157 preferencias con índice de búsqueda; interfaz grande nueva apagada de fábrica. Incluye: nombres de pestañas editables y vocabulario propio (`data/Vocab.kt`), mantener apretado para seleccionar (`longPress`), ocultar y reordenar acciones del menú ⋮ (`menuHidden`, `menuOrder`), símbolo en canciones importadas (`importMarker`), autocompletar año y datos (`metaAuto`), gestos de deslizar configurables (`data/GestureLogic.kt`), vibración global y por sección, botón "anterior" configurable (`prevRestartSec`: 0 = siempre la anterior), velocidad de animaciones.
Límite: el vocabulario propio cubre las piezas principales de la interfaz, no cada texto.

## 18. Seguridad y actualización
✅🟦 Motor de descargas: versión y archivos de la API oficial de GitHub de `yt-dlp/yt-dlp` por https, huella **SHA-256** contra `SHA2-256SUMS` de la misma versión, y no se instala lo que no coincide (`download/YtDlpUpdater.kt`, `data/Security.kt`; `SecurityTest`). Validación de enlaces (solo https), nombres de archivo y rutas; los procesos externos reciben argumentos separados, nunca texto concatenado.
❌ **No se verifican firmas GPG** de yt-dlp (no hay forma de verificarlas en Android sin sumar una dependencia). Solo SHA-256. Python/FFmpeg vienen empaquetados dentro de la librería y no se actualizan por separado.

## 19. Validación de descargas
✅🟦 Comprobación al terminar (existencia, tamaño, pista de audio, duración contra lo esperado) con rechazo de lo vacío, ilegible o cortado; reintentos limitados con esperas progresivas, cancelación y limpieza (`data/DownloadLogic.kt`, `download/DownloadManager.kt`; `DownloadLogicTest`). M4A/AAC por defecto, MP3 como alternativa, sin recodificar de más.
Límite: los datos del intento fallido no se suman al contador de datos.

## 20. Privacidad
✅🟦 Pantalla que explica qué se envía a YouTube, LRCLIB, iTunes y GitHub, para qué, qué se guarda en el celular y qué es opcional, **generada desde las mismas reglas que usa la red** (así no puede decir algo distinto del código; `data/PrivacyInfo.kt`, `PrivacyInfoTest`). Cada servicio opcional se puede apagar.

## 21. Duplicados, copias y restauración
✅🟦 Duplicados por archivo, por registro y entre formatos, **con revisión antes de borrar** y sin confundir canciones distintas con el mismo título (`data/DupLogic.kt`, `ui/DuplicatesDialog.kt`; `DupLogicTest`). Copia de seguridad **v3** (fecha, versión, lo propio de cada celular queda afuera) que sigue restaurando las v1 y v2, con verificación y vista previa de lo que se recupera (`data/Backup.kt`, `data/BackupLogic.kt`; `BackupLogicTest`). Copia automática opcional a una carpeta elegida (`autoBackup`, apagada).

## 22. Información técnica de audio
✅🟦 Formato, códec, bitrate, frecuencia de muestreo, profundidad de bits, canales, duración, tamaño, ruta y fecha, leídos del archivo (`data/FileInfo.kt` con `MediaExtractor`/`MediaMetadataRetriever`, sin FFprobe: es más liviano y ya viene en Android). Los valores que no se pueden leer se muestran como no disponibles.

## 23. Arcadia Froom
🟦 Historia con escenas a pantalla completa, progreso segmentado, tocar para avanzar/volver, mantener para pausar, autoplay, períodos (semana, mes, mes pasado, año, año pasado, todo) y recomendación anual en diciembre y enero; solo con datos reales del historial local (`data/FroomLogic.kt`, `ui/Wrapped.kt`; `FroomLogicTest`). Compartir escenas como imagen y **MP4 vertical 9:16** (720 o 1080 de ancho) con progreso y cancelación, codificado con `MediaCodec` (`data/FroomVideo.kt`). Exportar/borrar el historial, desactivar el registro, reducir movimiento, avisos desactivables (`data/FroomNotify.kt`).
❌ **No implementado:** música de acompañamiento, abrir el detalle de canción/álbum/artista o reproducir desde las escenas, período "personalizado" por fechas, y tipografía/animaciones tan elaboradas como las de la referencia. Las escenas son tarjetas dibujadas con fundidos, no un video generado por escena.
Límites: el MP4 **no lleva audio** y no se probó en ningún dispositivo (el codificador varía entre fabricantes); el tiempo escuchado se estima como duración × reproducciones; los avisos solo aparecen mientras la app está activa o suena música (no hay tareas en segundo plano, a propósito).

---

## Extras pedidos
- **Botón "anterior"**: vuelve al inicio si pasaron más de N segundos (5 por defecto) o siempre a la anterior (`prevRestartSec`). ✅🟦
- **Animaciones y sensación de velocidad**: `animScale` (0 sin animaciones … 140 lentas), por defecto 70. 🟦
- **Álbumes en orden real y listas movibles / aleatorio sin desordenar**: ✅🟦 (orden real, orden manual de listas y álbumes, el aleatorio mezcla pero guarda el orden original para poder volver a él, y la cola se puede reordenar a mano).
- **Widgets**: 4 tamaños nuevos (pequeño, grande, mini, portada), con fondo (5 opciones con contraste automático del texto), esquinas, transparencia, tamaño de texto y qué mostrar; se actualizan solo con el estado de la reproducción, sin tareas periódicas. ✅🟦 (`widget/PlayerWidgets.kt`, `data/WidgetLogic.kt`; `WidgetLogicTest`).
- **No perder lo hecho al instalar la nueva**: ver la advertencia de abajo.

## ⚠️ Cómo actualizar sin perder tu biblioteca
- **Instalá Arcadia ENCIMA de la versión anterior (sin desinstalar).** El `applicationId` es el mismo (`com.bibliotecayt`), la base de datos se migra con migraciones seguras y no se tocó el esquema en esta versión (sigue en v6).
- Esto solo funciona si la firma es la misma. Si compilás en *debug* una app que tenías en *release* (o al revés), Android obliga a desinstalar, **y al desinstalar se borra todo lo que está en la carpeta de la app**, incluidas las canciones descargadas (`Android/data/com.bibliotecayt/files`).
- **Antes de desinstalar** hacé una copia de seguridad (Ajustes → Mantenimiento → Copia de seguridad) en una carpeta fuera de la app, o activá la copia automática. El manifiesto no define reglas de copia de Android propias: el respaldo automático de Google, si está activo en tu celular, no cubre una biblioteca grande.

## Pendiente (resumen honesto)
1. Compilar y correr en un dispositivo real (nada de la interfaz se probó).
2. Medir datos y batería antes/después (no hay cifras).
3. Migración de canciones entre carpetas (❌).
4. Froom: música de acompañamiento, detalle/reproducción desde escenas, período personalizado, audio en el MP4 (❌).
5. Firmas GPG de yt-dlp (❌).


---
## Ronda 6.1 — hallazgos y clasificación

| Tema | Hallazgo | Clasificación |
|---|---|---|
| Compilación | `LyricsCard` llamada y no definida en la 6.0 | Confirmado por código (corregido) |
| Reproducción | Vigilante de 8 s sin mirar avance; a los 3 intentos salta sola sin avisar; intentos se reponían al llegar a READY; caché vaciada desde el 2.º intento; yt-dlp sin tope | Confirmado por código (corregido) |
| Reproducción | Causa exacta de la lentitud al arrancar / cortes al terminar lo precargado en un teléfono real | Pendiente de reproducir |
| Álbumes | El favorito usaba `artista+nombre` normalizado: dos ediciones con el mismo nombre compartían fila | Confirmado por código (corregido, con pruebas lógicas) |
| Álbumes | «Desaparecen canciones al quitar el ♥ de un álbum»: ningún camino de código borra canciones al alternar ese corazón; lo que sí puede pasar es que un álbum que solo se veía por su fila favorita deje de verse | Pendiente de reproducir (la causa de borrado real no se encontró) |
| Háptica | Amplitud máxima 128/255 y 16 ms | Confirmado por código (corregido) |
| Check azul | Solo decorativo; no había forma de borrar solo el archivo | Confirmado (implementado) |
| Playlists sin límite | No hay tope en base de datos ni listas; la cola del reproductor tiene una ventana de 400 canciones a propósito (memoria) | Confirmado por código (sin cambios) |

Las pruebas son de **lógica pura** (JVM). Nada de Android/Compose se compiló ni se probó en un dispositivo.
