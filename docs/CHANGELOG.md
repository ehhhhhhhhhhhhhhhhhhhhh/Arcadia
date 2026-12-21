# Arcadia 6.3

## Audio: primero que cargue, después que sea rápido
- La vía que dio una URL que NO sirvió ya no se repite primero en el reintento: se prueba al final (antes devolvía la misma URL mala y la canción fallaba otra vez).
- La comprobación de la URL ya no descarta una URL buena por un tiempo de espera o un servidor ocupado (solo por un error HTTP claro: 403/404…).
- Más margen de red: 8 s/12 s por consulta, 10 s/15 s en el reproductor, hasta 38 s en total antes de rendirse (yt-dlp en frío puede tardar 15–25 s).
- Buffer más prudente: empieza con ~1,5 s cargado y, tras un corte, espera ~4 s. Los datos descargados son los mismos; cambia cuánto se acumula antes de arrancar.
- Todo lo de 6.2.1 sigue (carrera escalonada, comprobación previa, interruptor por vía, caché en disco, sin yt-dlp en la precarga).

## Configuración reorganizada
- Desapareció la página «Funciones de Arcadia»: cada interruptor está ahora donde corresponde (perfiles de artistas y radios en Artistas; Índice A–Z en Biblioteca; completar álbumes en Álbumes).
- Seis grupos: Apariencia · Mi música · Reproducción y audio · Descubrir · Datos y descargas · Privacidad y sistema. Letras, Notificación y segundo plano pasan a Reproducción; Widgets a Apariencia; Recomendaciones y Froom a Descubrir.
- «Copia, actualizaciones y mantenimiento» ordenada: actualizar Arcadia → copia → importar → espacio → diagnóstico → yt-dlp → ayuda.
- Auditoría de ajustes: 157 de 166 estaban conectados a código; los 9 restantes no tenían pantalla ni uso y se eliminaron. El tamaño de la caché avisa que se aplica al reabrir la app.
- La búsqueda de ajustes y «Restablecer esta categoría» se actualizaron a la nueva estructura.
- Corregido `app/build.gradle.kts` (`java.util.Properties` no resolvía en el script de Gradle: error de CI).

# Arcadia 6.2.1

## La música se detenía sola y desaparecía hasta la notificación
Causas encontradas en el código (no pude reproducirlo en un dispositivo, por eso agregué diagnóstico para confirmarlo):
- **Error en una tarea de fondo = proceso muerto.** Ninguna de las ~110 corrutinas de fondo tenía manejo de errores: una sola excepción cerraba toda la app, música y notificación incluidas. Ahora el error se anota y la app sigue (`CrashLog`).
- **Sin «despertar» de red.** Con la pantalla apagada Android duerme CPU y Wi-Fi aunque no haya restricciones de batería. El reproductor ahora pide `WAKE_MODE_NETWORK` (permiso `WAKE_LOCK`), solo mientras suena.
- **Sin forma de reanudar tras un cierre.** Si Android igual cierra el proceso, el botón de reproducir (auriculares, Bluetooth, bloqueo) ahora levanta el servicio y retoma la cola y el segundo guardados (`onPlaybackResumption` + `MediaButtonReceiver`).
- **Diagnóstico** (Mantenimiento → Diagnóstico de reproducción): motivo por el que Android cerró la app la última vez (Android 11+), errores internos, estado de la restricción de batería con acceso directo a los ajustes, y botón para compartir el informe.

## Canciones que tardaban o no cargaban
- Las vías de obtención de audio corrían **en serie** (hasta 11 s + 11 s + 25 s). Ahora corren **en carrera escalonada** (la 2.ª arranca a 1,5 s, yt-dlp a 4 s) y gana la primera que responde; las demás se cancelan, incluido yt-dlp.
- **Comprobación previa** de la URL (petición de 2 bytes): una URL con 403/404 se descarta antes de llegar al reproductor.
- **Interruptor por vía:** una vía que falla 2 veces seguidas pasa al final durante 3 minutos, en vez de sumar segundos a cada canción.
- **Caché en disco** de URL (≤60, ≤20 min de antigüedad, ≥10 min de vida): al reanudar tras un cierre suena en segundos. Se vacía al cambiar de red (las URL van atadas a la IP).
- La precarga y la canción n+1 **ya no lanzan yt-dlp** a ciegas (antes podían hacerlo).
- Estadísticas por vía visibles en el diagnóstico.
- ⚠️ La versión del cliente VR de InnerTube no se pudo actualizar ni verificar (sin acceso a YouTube desde aquí). Si YouTube cambia algo, el diagnóstico muestra qué vía falla.

## Rendimiento
- Auditadas las listas de Compose: todas ya usan claves (`key`) salvo dos pantallas menores. Sin mediciones nuevas: no hay dispositivo aquí; ver `docs/RENDIMIENTO.md`.

# Arcadia 6.2

## Actualizaciones desde GitHub (nuevo)
- Actualizador propio, independiente del de yt-dlp: consulta `update.json` (≤2 veces/día), avisa con versión, tamaño y cambios; **Actualizar ahora / Más tarde / En 3 días**; descarga reanudable; verifica tamaño, SHA-256, paquete, versión y **firma**; instala con PackageInstaller (Android confirma) y comprueba el resultado al reabrir.
- Políticas sin recompilar: actualización obligatoria con plazo, retirar o bloquear una versión (`policy.yml`).
- Workflows: `ci.yml` (pruebas + compilación de prueba, nunca se publica), `release.yml` (etiqueta `v…` → pruebas, build firmado, verificación, GitHub Release), `policy.yml`.
- Versión en un solo archivo (`version.properties`); la firma sale solo de GitHub Secrets.
- ⚠️ Pendiente de tu decisión: clave de firma (ver `docs/ACTUALIZACIONES.md`).

## Datos y seguridad
- Copia automática de la base de datos antes de abrirla con una versión nueva (2 últimas) + botón «Volver a los datos previos» en Ajustes → Mantenimiento. Sin cambios de esquema Room.
- Valores de fábrica nuevos **solo para instalaciones nuevas**: al actualizar se conservan los anteriores de quien ya usaba la app.

## Cambios de funciones
- Quitadas las **colas múltiples** y **Omitir silencios**. (El archivo `queues.tsv` con colas viejas queda en el celular, sin usarse.)
- **Letras**: la búsqueda automática ahora funciona de verdad (la opción existía pero nada la leía): se busca al empezar cada canción, sin repetir el mismo intento por 6 h.
- **Artistas favoritos** (♥ en el perfil) separado de **Seguir**; ambos aparecen en la biblioteca; seguidos y favoritos pesan en las recomendaciones (+5 / +12, moderado).
- **Fotos de artistas** en círculos: ancladas hacia arriba y, si son muy anchas o altas, completas; sin deformar.
- **Listas**: sin tope de 300 (Agregadas, Reproducidas, Más escuchadas); propias primero, luego las del sistema, 5 visibles + «Ver más».
- **Asistente de bienvenida** (8 pasos, se puede saltar, solo instalación nueva) y «Ver introducción» en Ajustes → Mantenimiento.
- El permiso de notificaciones se pide cuando empieza a sonar algo, no al abrir la app.

## Valores de fábrica 6.2 (instalaciones nuevas)
Abre en Biblioteca → Canciones, menú tradicional, reproductor superpuesto, orden por artista, selección múltiple con pulsación larga, índice A–Z, perfiles de artista completos, guardar álbum al reproducir, radio solo del artista, recomendaciones del último mes, letras 25 sp con búsqueda automática, álbumes sin cantidad de canciones, «Agregadas recientemente» sin límite.

# Arcadia 6.1 (sobre la 6.0)

`versionCode` 7, `versionName` "6.1". Base de datos: **sin cambios de esquema** (solo consultas nuevas). Instalar encima de la 6.0 / v5, sin desinstalar.

## Corrección de un error de compilación de la 6.0
- Faltaba la definición de `LyricsCard` (la pantalla del reproductor la llamaba y no existía). Restaurada y ampliada en `ui/LyricsCard.kt`.

## Reproducción (§2)
- Reintentos en escalera (mismo enlace → enlace nuevo → yt-dlp), con espera creciente, y **nunca se salta una canción en silencio**: se avisa en el reproductor (Reintentar / Siguiente) y con un aviso al pasar de canción.
- El vigilante de carga mira el **avance del buffer** y si el enlace se está resolviendo; ya no da por trabada una canción que va cargando. Los intentos se reponen tras escuchar 15 s seguidos (antes se reponían al instante y podía reintentar sin fin).
- Sin conexión no se gastan intentos; la espera tiene tope (90 s) y deja en pausa con aviso.
- La caché de una canción solo se vacía si los datos están corruptos (antes se vaciaba a partir del 2.º intento aunque fuera la red).
- yt-dlp tiene tope de 25 s.
- Ajustes nuevos: pasar a la siguiente si falla (sí) e intentos antes de rendirse (4).

## Álbumes (§13, §14)
- Corazón de álbum **independiente por edición** (`yt:<browseId>`): quitárselo a un sencillo ya no se lo quita al álbum del mismo nombre. Los favoritos viejos se conservan y se mueven a su edición cuando hace falta. No toca canciones, ♥ de canciones, historial, descargas ni listas.
- Guardado automático de álbumes con 4 modos (por defecto: al darle ♥ a una canción) y "guardado" distinto de "favorito" y de "escuchado". Quitar el ♥ a una canción no quita el álbum si hay otras con ♥, es favorito o se guardó a mano.

## Check azul (§9)
- Tocar el check azul (listas, filas y reproductor) pregunta «¿Querés eliminar el archivo descargado?». Solo se borra el archivo; la canción sigue en la biblioteca con año, género, ♥, historial y listas. Muestra el espacio liberado y ofrece **Deshacer** 8 s. Los archivos del celular que la app no creó no se borran. Se puede apagar en Ajustes.

## Reproductor y navegación (§8, §10)
- Reproductor como **pantalla superpuesta** (mini reproductor → abre encima; cerrar no corta la música). Ajuste: pestaña / superpuesto / ambos (por defecto ambos).
- Pestaña de inicio: preguntar (una vez), fija, la última o Inicio. La barra de pestañas ya no reaparece desplazada.

## Letras (§7)
- Línea actual resaltada con las vecinas más claras, auto-scroll centrado, tocar una línea sincronizada salta a ese momento, búsqueda dentro de la letra, tamaño con +/−, edición que conserva los tiempos. Sin sincronizar se avisa y no se finge.

## Búsqueda (§4)
- Clasificación de versiones (oficial, Topic, con letra, en vivo, remix, acústica, cover, remasterizada, instrumental) y **sin repetidos de la misma grabación**; las versiones reales siguen apareciendo.

## Háptica (§12)
- La intensidad ahora fija la amplitud real (antes el máximo llegaba a la mitad). Duraciones cortas (20–60 ms), patrones de éxito y error, sección nueva «Confirmaciones y avisos» y respeto del ajuste de vibración del sistema.

## Colas (§16) y dispositivos (§3)
- Colas guardadas: guardar la cola actual, cambiar entre colas (cada una recuerda canciones, orden, canción actual y posición), renombrar, borrar, sumar a la actual. Solo suena una; las otras son datos en un archivo.
- Botón de salida de audio: muestra los dispositivos conectados y abre los paneles del sistema (cambiar salida, Bluetooth, transmitir).

## Ajustes (§17)
- «Restablecer esta categoría» al final de cada página (con confirmación; no toca canciones ni listas).

---

# Cambios — de Biblioteca YT v5 a Arcadia 6.0

`applicationId`: `com.bibliotecayt` (sin cambios). `versionCode` 6, `versionName` "6.0". Base de datos: **sin cambios de esquema** (sigue en v6 con la migración 5→6). Todo lo que ya existía en la v5 se conserva; las ampliaciones grandes de interfaz vienen **apagadas** de fábrica.

El detalle de las versiones 3 a 5 está en `HISTORIAL_v3-v5.md`.

## Marca
- Nombre **Arcadia** y textos actualizados; logo nuevo de 5 barras (violeta apagado, gris violáceo y coral sobre fondo noche): ícono adaptativo, monocromo, notificación, pantalla de inicio y widgets.
- Paleta nueva (`ArcadiaPalette`), clara y oscura, con contraste comprobado. Opción de color dinámico del sistema y de acento coral.

## Música y biblioteca
- Búsqueda con puntaje combinado, diferenciando canciones, álbumes y artistas; resultados listos de antemano y reproducción con un toque.
- Álbumes completos: completar a mano o solo, orden real por disco y pista, pantalla de álbum, modos de la biblioteca (guardadas / todas / ambas; con ♥ / escuchados), orden manual.
- Artistas con perfil (foto, biografía, discografía, sencillos, colaboraciones), seguimiento y tres modos.
- Radios inteligentes (artista, similares, descubrir) desde canciones, álbumes y artistas.
- Índice A-Z (rueda / lateral / burbuja) y orden manual de álbumes y listas.
- Editor de portadas (recorte, bordes, ajustes, vista previa, restaurar) por canción o por álbum.
- Información de canciones elegible y datos técnicos del archivo.
- Duplicados con revisión previa y limpieza de almacenamiento segura.
- Importación de listas desde Spotify (archivos exportados y enlace) con revisión de dudosos.
- Recomendaciones configurables (secciones, origen, novedad, frecuencia de actualización).

## Reproductor
- Fondo calculado antes de entrar (suave / inmediato / estático / apagado), origen e intensidad configurables.
- Cola: arrastre sincronizado, sin duplicados ni pérdidas, persistente; abre posicionada en la canción actual.
- Botón "anterior" configurable; vibración global y por sección; gestos de deslizar configurables.
- Velocidad de animaciones configurable (por defecto más rápidas).

## Datos, batería y seguridad
- Capa de red única con reglas por función y por modo de consumo (Normal, Ultra rendimiento, Ahorro, Ultra ahorro); contador de datos móviles y aviso por tope.
- Imágenes pedidas al tamaño con que se muestran; catálogo local de álbumes y artistas.
- Actualización de yt-dlp con verificación SHA-256; validación de enlaces, nombres y rutas; argumentos de procesos externos siempre separados.
- Descargas con validación del archivo, reintentos limitados con esperas progresivas y limpieza.
- Pantalla de privacidad generada desde las mismas reglas de red.
- Copia de seguridad v3 (restaura también v1 y v2) y copia automática opcional.

## Arcadia Froom
- Resumen en historias (semana, mes, mes pasado, año, año pasado, todo), exportación a MP4 vertical y tarjetas, avisos opcionales, historial local exportable y borrable. Antes "Wrapped"; "este mes" ahora es el mes calendario (antes eran los últimos 30 días).

## Widgets
- Cuatro widgets (pequeño, grande, mini, portada) con fondo, esquinas, transparencia, texto y contenido personalizables; sin actualizaciones periódicas.

## Ajustes
- Buscador de ajustes sin conexión, 157 preferencias organizadas por categorías, nombres de pestañas editables.

## Corregido en el camino
- Faltaba `import NetFeature` en `DownloadSheet.kt` (error de compilación seguro, detectado en la revisión estática).
- Íconos `BatterySaver`, `PersonRemove` y `PrivacyTip` reemplazados por íconos que ya compilaban en la v5 (no se podía confirmar que existieran en `material-icons-extended`).
- `okhttp` declarado explícitamente (ya llegaba con Coil) porque lo usa el filtro de imágenes.
- Correcciones de lógica durante el desarrollo (pruebas y relecturas): detección de bordes de portadas, rangos de fechas de Froom, estado del importador de Spotify al reiniciar y filtros de su pantalla de revisión.

## No incluido (ver `AUDITORIA.md`)
Migración de canciones al cambiar de carpeta, firmas GPG de yt-dlp, música de acompañamiento y detalle/reproducción desde las escenas de Froom, audio en el MP4, mediciones de datos/batería.
