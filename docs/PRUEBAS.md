# Pruebas de Arcadia 6.2

**503 pruebas JVM (JUnit 4), todas pasan**: 6.1 (340) + actualizador (`UpdateLogicTest`: manifiesto, políticas, plazo, frecuencia, verificación de APK, firma, reanudación, salida real de los scripts), `DefaultsLogicTest`, `OnboardingLogicTest`, `DbSafetyLogicTest`, `FavArtistLogicTest`, `PhotoFrameTest`, letras automáticas, `DiagLogicTest` y `ResolveLogicTest` (plan en carrera, interruptor, comprobación de URL, caché en disco). 6.4.2: `YtClientsTest` (elección del cliente de YouTube, guarda de fallos, opciones). 6.4.1: `YtdlpTuningTest` (motor de JavaScript, veredicto del diagnóstico, espera del lote en curso, orden de precarga). 6.4: `ErrorClassTest` (clasificación de errores), `PrefetchLogicTest` (cabecera ≠ límite, claves de caché, canción parcial nunca «completa», reintentos, guarda de formato), `EnginePlanTest` (los tres motores), `PlayMetricsTest`, `SearchRankYtTest`. Verificaciones estáticas: 138 archivos sin problemas de sintaxis/imports/miembros; YAML de los 3 workflows válido; `make_update_json.py` y `set_policy.py` ejecutados con un APK de prueba.

**NO probado** (necesita Android/GitHub): compilación con Gradle, instalación real, permisos, PackageInstaller, descarga interrumpida real, workflows en Actions, reproducción, UI. Los casos de la lista de la sección 2.12 que dependen de un dispositivo (actualizar desde 6.1 con biblioteca grande, APK corrupto real, firma incompatible real) están **pendientes de ejecutar**.

---

# Pruebas de Arcadia 6.0

## Qué se pudo probar y qué no
El entorno donde se trabajó **no tiene Android SDK ni acceso a Maven/Google**, así que **no se pudo ejecutar `gradlew`** ni correr la app. Se probó todo lo que se puede probar sin eso, y se dice con claridad lo que queda sin probar.

### Pruebas automáticas (JVM, reales)
Se compilan con el compilador de Kotlin 2.0.21 y se ejecutan con JUnit 4 las partes puras (sin Android) de la app: **25 archivos de prueba, 273 pruebas** (`app/src/test/kotlin/com/bibliotecayt/`).

| Área | Archivos de prueba |
|---|---|
| Búsqueda y datos de YouTube Music | `SearchRankTest`, `YtmParseTest` |
| Álbumes, artistas, recomendaciones | `AlbumLogicTest`, `ArtistLogicTest`, `RecoLogicTest` |
| Portadas y colores | `CoverFixTest`, `CoverPaletteTest`, `ArcadiaPaletteTest` |
| Navegación, índice, cola, gestos, vocabulario | `NavLogicTest`, `IndexLogicTest`, `QueueMirrorTest`, `GestureLogicTest`, `VocabTest`, `PlayerLogicTest` |
| Ajustes | `SettingsIndexTest` (cada ajuste de la pantalla está en el índice y viceversa) |
| Red, privacidad, seguridad | `NetPolicyCoreTest`, `PrivacyInfoTest`, `SecurityTest` |
| Descargas, duplicados, copias, almacenamiento | `DownloadLogicTest`, `DupLogicTest`, `BackupLogicTest`, `StorageLogicTest` |
| Spotify | `SpotifyLogicTest` |
| Froom y widgets | `FroomLogicTest`, `WidgetLogicTest` |

Resultado antes de empaquetar: **273 pruebas, 0 fallas**.

### Verificaciones estáticas (scripts propios)
| Verificación | Qué comprueba | Resultado |
|---|---|---|
| Sintaxis del compilador de Kotlin | Compilar los 98 archivos sin las librerías de Android: ningún error de sintaxis (los demás errores son referencias a Android/Compose que no están en ese entorno) | 0 errores de sintaxis |
| Equilibrio y duplicados | Llaves, paréntesis y corchetes balanceados; imports duplicados | 98 archivos, 0 problemas |
| Miembros de `object` | Cada `Objeto.miembro` usado existe en la declaración | 0 sin declarar |
| Imports y símbolos del proyecto | Símbolos propios usados sin import, imports a cosas que no existen | 1 error real (`NetFeature` en `DownloadSheet.kt`, **corregido**); el resto, falsos positivos revisados a mano |
| Iconos | Cada `Icons.*` tiene su import; los iconos nuevos respecto a la v5 se revisaron uno por uno | 3 reemplazados por iconos ya probados en la v5 |
| Recursos y manifiesto | Cada `R.tipo.nombre`, cada `@xml/@drawable/@string/…`, cada clase del manifiesto, XML bien formados | 0 problemas |
| Llamadas internas | Argumentos con nombre y cantidad frente a la firma de la función del proyecto | 0 llamadas incorrectas (las demás son nombres que coinciden con funciones de la librería) |
| Opt-in y API | `@OptIn` presente donde se usan APIs experimentales; `VibratorManager` protegido por nivel de API | OK |

### Lo que NO se probó
- Compilación con Gradle (puede aparecer algún error en el código de Android/Compose: en particular `SwipeToDismissBox`, `MediaCodec` en `FroomVideo.kt`, `RemoteViews` de los widgets y las pantallas de Spotify/portadas).
- Ejecución en un dispositivo o emulador: ninguna pantalla, animación, gesto, widget ni exportación MP4.
- Una revisión adicional por revisores independientes quedó **sin hacer**: se lanzaron cinco y se cortaron por el límite de uso antes de leer los archivos, así que no aportaron nada.
- Mediciones de consumo de datos y batería, tiempos de arranque y fluidez.
- Spotify por enlace contra la página real; actualización de yt-dlp contra GitHub; Froom en celulares de distintos fabricantes.

## Cómo repetir las pruebas
Con Android Studio: abrir el proyecto, esperar el *Gradle Sync*, y en el panel Gradle correr Tasks > verification > `testDebugUnitTest` (las 273 pruebas); luego Build > Generate Signed App Bundle / APK, o la variante *release*. El proyecto no incluye `gradlew` (igual que la v5).

## Pruebas finales posteriores a la entrega
Se ejecutan **después** de entregar este ZIP y su resultado se informa en la conversación (no se puede incluir acá porque el ZIP ya está armado).


## Ronda 6.1
Pruebas nuevas de lógica pura: LyricsLogic (8), AlbumIdentity (12, incluye los pasos de «dos álbumes con el mismo nombre»), PlaybackRecovery (15), DeleteFileLogic (7), AlbumSaveLogic (6), StartLogic (2), QueueSessions (5), VersionLogic (7) y las de háptica ampliadas. Se simulan los datos en memoria; **no** se probó Room, Compose ni reproducción real.
