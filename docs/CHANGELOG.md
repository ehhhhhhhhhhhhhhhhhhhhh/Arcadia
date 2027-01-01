# Arcadia 7.0.2

- Descargas más rápidas: el audio se baja por tramos que se retoman si se cortan, y los datos de la canción se completan aparte.
- Al seleccionar varias canciones, la que mantenés apretada ya no se corre de lugar.
- Artistas: «Mostrar más» abre todas las canciones populares en una hoja aparte.
- Artistas: botón «Reordenar» en Tus canciones; el orden queda guardado.
- Artistas: al cambiar más nuevos / más antiguos, los álbumes vuelven al principio.
- Con los números al final, el # del costado queda abajo; álbumes y artistas también respetan esa opción.
- Tocar una letra sin resultados (como la H) ya no manda a los números.
- La búsqueda muestra las canciones en el mismo orden que YouTube Music.
- Para cerrar el reproductor se tira hacia abajo desde cualquier parte, estando arriba. La portada ya deja desplazar la pantalla.
- Año y género se buscan apenas empieza la canción, también en las no descargadas.
No se compiló ni se probó en un celular.
- Copia de seguridad: exporta y restaura artistas seguidos y álbumes guardados; el archivo se vacía antes de escribir.
- Fundido: el control de volumen se revisa enseguida al reanudar.

# Arcadia 7.0.1

**No se compiló ni se probó en un celular** (sin Android SDK ni YouTube en este entorno); solo pruebas JVM y verificaciones estáticas.

## Reproducción
- Causa principal, deducida del diagnóstico y del código: yt-dlp podía entregar una lista HLS en vez del archivo (el reproductor no incluye HLS). La comprobación la rechazaba con el texto engañoso «respondió HTTP 206»; la precarga no la comprobaba y la guardaba en la caché, de donde cada reintento volvía a leerla («formato o códec incompatible»).
- Ahora solo se piden formatos de descarga directa; el reproductor y la caché rechazan lo que no sea audio; al abrir se borra lo que no sea audio; un error de lectura del formato limpia la canción.
- Un enlace que no sirve marca al cliente de YouTube que lo dio: el siguiente peldaño usa otro (antes repetía el mismo). Se sumó el cliente `visionos`.
- «Medir y optimizar yt-dlp» usa el mismo criterio que el reproductor; la elección guardada y los enlaces guardados se descartan al actualizar.
- Si fallan todas las formas de obtener el audio se reintenta una sola vez.
- La precarga cede si pedís una canción mientras se preparaba.
- Límite conocido: si para un video YouTube solo ofreciera listas HLS en todos los clientes, esa canción no se puede reproducir.

## Final de las canciones
- Se dejó de usar el recorte de silencios de Media3, que actuaba en toda la canción (microcortes).
- «Sin pausas» y «Fundido» recortan solo al final: lo muy bajo se retiene y, si vuelve a sonar algo, se entrega intacto. Al terminar se conserva la última nota hasta que deja de oírse (una nota colgada se desvanece tras 5 s) y se descarta el silencio. Ya no recorta silencios al principio de la siguiente.

## Filas
- Se quitaron el artista y álbum tocables en las filas y su ajuste.

# Arcadia 7.0.0

- Descargas de listas largas: freno automático ante el aviso anti-bot (cola de a una con pausas, reintento desde la cola), falso «carpeta no disponible» corregido, avisos agrupados, lectura de links con el mismo cliente/JS/caché que el reproductor.
- Navegación: historial real (Atrás vuelve al reproductor/pantalla previa), sin doble retroceso con el reproductor abierto.
- Deshacer (listas, canciones de lista, cola), rebote ❤️/cola, «Seguir» relleno animado, botones compactos en álbum/lista, fundido al pausar.
- Búsqueda: título limpio, afinidad con lo que escuchás, penalizaciones; limpieza inteligente de descargas sin uso; fin del aleatorio ordenado desde la actual.
- Textos claros ante «instalación rechazada»; defaults nuevos solo para instalaciones nuevas (Descargas oculta, año/género visibles).
- Audio: transición sin pausas (recorte de silencios largos) o fundido, normalización adaptativa de volumen (opcional), fondo animado del reproductor (opcional) y widget «Letra» con letra sincronizada (pantalla de bloqueo donde Android lo permita).
- Pendiente: Cast, mix diario, traducción de letras, rueda rápida, «#» abajo, memoria, módulos Gradle.

# Arcadia 6.4.2

**No se compiló ni se probó en un celular** (sin Android SDK ni YouTube en este entorno); pasan las 489 pruebas JVM y las verificaciones estáticas.
- Tope de yt-dlp adaptativo al teléfono (antes 35 s fijos cortaban extracciones válidas), presupuesto total 150 s, medición con reloj desde el turno, interrupciones claras y optimización automática en segundo plano.
- Plugin de yt-dlp que activa la caché del reproductor procesado (caché compartida con descargas), calentamiento en frío al abrir, cliente «default,-tv_samsung» entre los candidatos; año/género al reproducir, en lazo periódico y con respaldo MusicBrainz.
- Escalera de yt-dlp por salud de clientes, sin bucle de reintentos ante «no soy un bot», vigilante de carga mayor que el tope del resolvedor, diagnóstico más claro.

## Lo que mostró «Medir yt-dlp» en tu teléfono
- Arranque: 10–16 s la primera vez, pero una ejecución completa posterior con un cliente de YouTube tardó ~4 s en total. Es decir: el arranque lento es la carga en frío (Android saca de la memoria los archivos de Python y yt-dlp), no el programa.
- Extracción normal: 26 s siempre. Descontando el arranque en caliente, ~22 s son del método normal de YouTube (desafío de JavaScript y varios clientes web), aunque yt-dlp sí detecta QuickJS.
- El cliente `android_vr` respondió rápido pero sin audio utilizable («Requested format is not available»).

## Cambios
- **Medir y optimizar yt-dlp** (Ajustes → Mantenimiento): además de medir, prueba varios clientes de YouTube (`android_vr`, `tv`, `web_embedded`, `web_safari`, `mweb`, `ios`), exige que la URL de audio responda de verdad y deja elegido el más rápido si le gana con claridad (30 %) al método normal. Ese cliente se usa en las canciones; si falla 3 veces seguidas se vuelve al método normal solo. Los métodos de respaldo no heredan el cliente elegido.
- **Calentamiento al abrir la app:** se arranca yt-dlp una vez (sin red) para que la primera canción no pague la carga en frío. No corre con poca memoria ni en modo «InnerTube primero».
- **Buscador mucho más rápido:** las canciones aparecen apenas llegan (álbumes, artistas y el orden por disco se suman después); la búsqueda de YouTube Music se usa siempre para buscar (antes, en «Only YouTube-DLP», cada búsqueda arrancaba Python); yt-dlp queda de respaldo si no devuelve nada; los artistas que escuchaste ya no se recalculan en cada búsqueda; una búsqueda nueva ya no la pisa una vieja.
- **Descargas mucho más rápidas** (Ajustes → Al descargar → «Descarga rápida», activada): el audio original (M4A) se baja directo por la misma fuente que el reproductor, sin arrancar yt-dlp ni convertir con ffmpeg, y lee de la caché de reproducción lo que ya esté (una canción ya escuchada completa se descarga al instante). Mientras se baja una canción se van resolviendo las URLs de las siguientes de la cola. Si la vía rápida falla, pasa sola al método completo. MP3, Opus y videos siguen con el método completo. Contrapartida: el archivo no lleva etiquetas incrustadas (título, artista y portada quedan guardados en Arcadia); apagando el ajuste vuelve el método anterior.
- Se quitó el corazón al lado de «Seguir» en la pantalla del artista.
- El diagnóstico ahora interpreta bien la carga en frío (antes decía que Python era lento).

## Pendiente (requiere dispositivo)
Ejecutar «Medir y optimizar yt-dlp» (unos minutos) y ver qué cliente elige; no hay forma de saber desde acá cuál funcionará en tu red. Si ninguno le gana al método normal, el siguiente paso es resolver el desafío de JavaScript con un motor más rápido.

---

# Arcadia 6.4.1

**No se compiló ni se probó en un celular** (sin Android SDK ni YouTube en este entorno); pasan las 479 pruebas JVM y las verificaciones estáticas.

## Qué mostraba tu diagnóstico
- yt-dlp tardaba 24–28 s por canción, siempre igual: es un costo fijo por llamada (no la red: validar la URL tardaba ~40 ms y el reproductor arrancaba al instante con la URL lista).
- La siguiente canción no estaba lista a los 50 s: la precarga era un lote de 2 canciones en un solo proceso (hasta 55 s) que además esperaba a que terminara la resolución de la canción actual; si se cortaba, se perdía todo. Y al saltar a esa canción, el salto cancelaba justo el lote que la estaba preparando.
- La búsqueda con yt-dlp falló a los 25 s: esperaba el turno único de yt-dlp, ocupado por una canción.
- «Sin conexión» a las 12:26 se informó como error de lectura y la comprobación de red era demasiado estricta.

## Cambios
- Precarga de a UNA canción, la más cercana primero; en cuanto su enlace está listo se baja su cabecera sin esperar a las demás.
- Si saltás a una canción que se está preparando, se espera ese trabajo (hasta 70 s) en lugar de cortarlo y empezar de cero; el salto ya no cancela el lote de esa canción.
- La búsqueda tiene prioridad sobre la precarga y espera hasta 60 s por su turno.
- «Sin conexión» siempre se clasifica como error de red; la comprobación de red mira todas las redes y, si el sistema no deja saberlo, asume que hay.
- Caché de yt-dlp en almacenamiento interno de la app (los limpiadores de Xiaomi vacían la caché normal).
- Motor de JavaScript: si la biblioteca trae QuickJS ejecutable se lo pide a yt-dlp explícitamente (yt-dlp solo activa «deno» por defecto).
- Clientes alternativos de yt-dlp sin PO Token (`android_vr`, `web_embedded`, `tv`); `tv_simply` lo exige.
- **Ajustes → Mantenimiento → Medir yt-dlp**: mide arranque, extracción normal y extracción sin JavaScript, y dice qué motor de JavaScript detectó yt-dlp. El resultado queda también en «Ver diagnóstico».
- **Animación de entrada más visible**: dura ~1,4 s (antes 0,76 s y no se notaba). Las barras arrancan apagadas, se encienden una tras otra y quedan encendidas; después el acercamiento. La app carga debajo y se puede quitar en Ajustes → Diseño de la barra inferior → «Animación de entrada».

## Pendiente (requiere dispositivo)
Confirmar con «Medir yt-dlp» dónde está el costo fijo en tu teléfono. Sin esa medición no se puede asegurar cuánto baja el tiempo de extracción.

---

# Arcadia 6.4.0

**No se compiló ni se probó en un celular** (en este entorno no hay Android SDK ni acceso a YouTube); pasan las 469 pruebas JVM y las verificaciones estáticas. Las pruebas de dispositivo están listadas al final.

## Motores (Ajustes → Audio en la nube y caché → Motor de búsqueda y audio)
- **Only YouTube-DLP (predeterminado en instalaciones nuevas)**: yt-dlp busca y obtiene el audio; InnerTube no se usa para reproducir. Si un método falla, prueba los alternativos de yt-dlp (cliente alternativo, formato compatible) uno tras otro, nunca a la vez. Los álbumes y artistas se piden después (solo con perfiles de artista activos).
- **InnerTube primero**: el método rápido de siempre; si no encuentra o no sirve, yt-dlp de respaldo. Un corte de internet no cambia de motor: espera y reintenta.
- **Carrera simultánea**: los dos a la vez; gana el primero con una fuente validada y el otro se corta de verdad (proceso, turno y conexión). Avisa de que gasta más.
- Las instalaciones existentes conservan «carrera» (no se pisan sus ajustes); se puede cambiar en Ajustes.
- yt-dlp pasa a la biblioteca 0.18.1 (trae el runtime JavaScript QuickJS que YouTube exige; con 0.17.x la extracción tardaba 18–25 s o fallaba).

## Cortes y precarga
- Causa del corte a los ~25 s: la precarga solo guardaba la cabecera y, al agotarla, el reproductor necesitaba una URL que aún no existía (yt-dlp tarda); además las resoluciones canceladas contaban como fallos y apagaban yt-dlp hasta 1 h.
- Precarga inteligente (predeterminada): 25 s como objetivo inicial, nunca como límite; el reproductor sigue pidiendo y guardando la canción entera (buffer de 4 a 8 min con datos normales) en la misma caché y con la misma clave.
- Precargar canción completa: opcional; solo con espacio, batería y datos permitidos; nunca se marca completa sin verificar.
- La canción actual manda: cambiar de canción cancela la precarga y las extracciones adelantadas; la precarga nunca lanza yt-dlp.
- Recuperación: clasificación central de errores (13 tipos), URL nueva con la posición conservada, otro formato si es incompatible, caché limpiada solo si está corrompida, guarda contra mezclar formatos en la caché.
- Diagnóstico: tiempos de búsqueda, extracción, validación, reproductor listo, primer sonido, bytes de red/caché, reintentos y recuperaciones (sin URLs ni tokens) en el informe de Ajustes.

## Sin cambios
`applicationId`/namespace, base de datos Room (sin migración nueva), firma y actualizador intactos.

## Pruebas que faltan en un dispositivo
100 canciones seguidas · 2 h con pantalla apagada · Wi-Fi ↔ datos · URL vencida en medio de una canción · cortar y recuperar la red · adelantar/retroceder · los tres motores con YouTube real · confirmar que yt-dlp 0.18.1 usa QuickJS (tiempos de extracción) · que los nombres de cliente alternativo (`visionos`, `tv_simply`) existan en el yt-dlp instalado.

---

# Arcadia 6.3.3

**No se compiló ni se probó en un celular** (en este entorno no hay Android SDK ni acceso a YouTube); sí pasan las 431 pruebas JVM y las verificaciones estáticas.

## Compilación (GitHub Actions)
- `AppUpdater`: `pi.signatures.orEmpty()` (en API 28+ la propiedad puede ser nula). `StreamResolver`: `Callable` explícito en `ecs.submit`. Manifiesto: se quitó `extractNativeLibs` (ya lo cubre `useLegacyPackaging` en Gradle). `java.util.Properties` importado en `app/build.gradle.kts`.

## Descargas, año y género
- Si yt-dlp falla, plan B: descarga directa del audio por la misma vía del reproductor (m4a/webm, sin conversión a MP3). Carpeta SAF inválida: vuelve al almacenamiento interno con aviso. Motivo del fallo en un aviso.
- Año, género y álbum se completan solos (`Enrich.autoFill`, 30 canciones por tanda, reintento a los 14 días, respeta el modo de datos).

## Descargadas y sin conexión
- Lista del sistema **Descargadas**. Cartel «Sin conexión» con acceso directo, paneles explicativos en Inicio y Buscar, y arranque en la lista de descargadas si no hay red.

## Entrada y actualizaciones
- Animación de entrada de 760 ms con las barras del logo; la app se compone por debajo desde el primer cuadro.
- Actualizador: verificación e instalación fuera del hilo principal, diálogo «Instalando…», receptor `MY_PACKAGE_REPLACED` con notificación para reabrir la app.

## Listas y cola
- Barra lateral de desplazamiento rápido (`FastScrollBar`) en canciones, álbumes y artistas cuando no se muestra el índice A–Z. Ajuste nuevo en Biblioteca.
- Cola: mientras se arrastra una fila la cola real ya no pisa la copia local (la fila volvía a su lugar pasado 1,6 s) y los intercambios se hacen de a un lugar.

## Entrega
- El ZIP trae el proyecto en la raíz (sin carpeta contenedora), con `.github/`.
- Nuevo `docs/MEJORAS_FUTURAS.md`.

# Arcadia 6.3.2

Reproductor superpuesto, perfil de artista, fotos de artistas y descargas. **No se compiló ni se probó en un celular** (en este entorno no hay Android SDK); lo verificado son las 410 pruebas de la lógica pura y las comprobaciones estáticas.

## Reproductor superpuesto
- Respeta la cámara y la barra superior (zonas seguras del sistema + recorte de pantalla). El botón de cerrar ahora está en el encabezado, ya no flota encima.
- Se cierra arrastrando hacia abajo (umbral ~18 % de la pantalla; si no llega, vuelve con un resorte) y al tocar atrás. Los toques ya no «atraviesan» a la pantalla de abajo.
- Los botones de **artista** y **álbum** funcionaban «detrás» del reproductor (que seguía abierto). Ahora cualquier navegación lo cierra. Si el artista o el álbum no están en tu biblioteca, se busca y se abre su perfil de YouTube Music.
- Animaciones: carátula con cambio suave y «respiración» al pausar/reproducir, título y artista con deslizamiento, play con cambio de icono, botones con efecto de pulsación, corazón con rebote, cola con entrada animada. Respetan la velocidad de animación de Ajustes.

## Perfil de artista (rediseño)
- Foto panorámica arriba, sin bordes, con «volver» a la izquierda y los tres puntos a la derecha.
- Nombre, seguidores y un botón «Seguir» discreto a la derecha del nombre. Reproducir y Aleatorio, chicos, debajo. La descripción del artista ocupa el lugar de los botones grandes.
- Dos secciones: **Canciones** (la del artista; se abre sola) y **Tus canciones**. Sin conexión o sin perfil, y si tenés canciones suyas, abre directo en «Tus canciones».
- «Mostrar todas» trae todas las canciones del artista en orden de popularidad.
- La discografía (álbumes, sencillos y EP) se completa sola y se desliza hacia el costado, si el modo de consumo permite artistas.

## Fotos de artistas
- Las fotos de la lista de artistas y del encabezado ya no son la portada de un álbum: son las reales del perfil de YouTube Music (se guardan en el teléfono, se piden de a una en segundo plano). Mientras no hay foto se ve la inicial del artista.
- Las fotos llenan el círculo siempre (sin bandas ni bordes), ancladas arriba para no cortar la cabeza.

## Descargas
- yt-dlp en las descargas usa la misma caché propia y persistente que el reproductor, y un tiempo de espera de red de 20 s.
- Si una descarga falla ahora aparece un aviso con la canción y el motivo (antes fallaba en silencio y la marca de «descargada» simplemente no aparecía). El detalle completo sigue en Descargas.
- El estado «Descargada / faltan N» del artista se ve centrado y con margen.
- **Canciones descargadas que no suenan:** si el archivo no se puede leer (borrado, carpeta sin permiso, archivo dañado), antes se saltaba la canción. Ahora, con conexión y «Escuchar en la nube» permitido, suena en línea (una vez por canción) y avisa. El error real queda en Ver diagnóstico («Archivo descargado no reproducible (código)»). Limitación: sin ese diagnóstico no puedo saber la causa exacta del reporte; si no hay conexión, la canción sigue sin poder sonar.
- Limitación: no pude reproducir el fallo original de las descargas desde aquí. Si siguen fallando, el aviso nuevo dice el motivo exacto: mandámelo.

# Arcadia 6.3.1

Basado en el diagnóstico real de un Xiaomi (Android 15): las dos vías rápidas (InnerTube VR y embebido) tenían **0 aciertos y 19 fallos** («LOGIN_REQUIRED» y «HTTP 403»: YouTube las cerró) y yt-dlp tardaba **17,8 s de media** (hasta 24,8 s). Además la precarga nunca precargaba y había cierres «por poca memoria».

## Por qué yt-dlp tardaba ~18 s
- Se lo forzaba a usar el cliente `android_vr` (que yt-dlp sacó de sus clientes por defecto en agosto de 2026). Fallaba y entonces se **corría yt-dlp otra vez completo**: cada canción pagaba dos ejecuciones. Ahora es **una sola ejecución** y yt-dlp elige y mantiene sus propios clientes.
- yt-dlp no tenía carpeta de caché propia y volvía a bajar el código del reproductor de YouTube. Ahora usa `cache/ytdlp` (persistente).
- `--extractor-retries 1`: no insiste en bucle.

## La precarga ahora sí precarga
- Antes usaba solo las vías rápidas (cerradas) → no resolvía ni precargaba nada. Ahora, al empezar una canción se resuelven las **2 siguientes en una sola ejecución de yt-dlp** (el arranque de Python y la página se pagan una vez) y se bajan los primeros segundos de la siguiente.
- Tiene prioridad baja: espera su turno (hasta 90 s) y si pedís otra canción, el lote se corta y pasa la tuya.
- Al tocar una canción, la resolución arranca **en ese instante** (con yt-dlp si hace falta), en paralelo a que el servicio se conecte.
- La URL guarda su vencimiento real (`expire`), no un valor fijo.

## Vías caídas: ya no gastan nada
- El enfriamiento de una vía que falla crece (3 min, 6, 12… hasta 6 h) y se **guarda entre sesiones** (Android cierra el proceso seguido): una vía cerrada por YouTube deja de hacer una consulta por canción, y se vuelve a probar cada pocas horas o tras actualizar la app. Quedan como último recurso si todo lo demás falla.

## Memoria («Android la cerró por poca memoria»)
- **Nunca dos yt-dlp a la vez** (cada uno es un Python de >100 MB): antes la carrera, la precarga y las canciones abandonadas podían superponerse. Una canción que dejás de pedir ya no deja un proceso vivo.
- Menos ejecuciones por canción (una en vez de dos).
- Ajustes → Reproducción y audio → Notificación y segundo plano muestra ahora los pasos específicos de **Xiaomi/Redmi/POCO, Huawei/Honor, OPPO/realme/OnePlus/vivo y Samsung** (inicio automático, «sin restricciones» y candado en Recientes). Deslizar la tarjeta o «Limpiar» en MIUI/HyperOS mata la app y no se puede evitar desde el código.

## Límites
- No pude medir tiempos: no hay acceso a YouTube desde el entorno de desarrollo. Mejora esperada por lógica (una ejecución en vez de dos + caché + precarga), no por cifras.
- La primera canción tras una búsqueda sigue dependiendo de yt-dlp (varios segundos). Las siguientes de la cola deberían estar listas.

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
