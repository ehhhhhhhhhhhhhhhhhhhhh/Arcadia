# Arcadia 7.0.0

Descargar listas largas ya no se rompe con «Sign in to confirm you're not a bot»: la cola se frena sola y reintenta.
Al pegar un link ya no sale el texto técnico de yt-dlp: el mensaje es claro y se prueba otro cliente de YouTube automáticamente.
Deshacer al quitar una canción de una lista, de la cola o al eliminar una lista.
El botón Atrás vuelve a donde estabas (por ejemplo, al reproductor tras tocar el artista) y ya no retrocede la pantalla de atrás.
Los resultados de búsqueda se ordenan mejor: canción oficial primero, lo que más escuchás arriba y sin clips sueltos.
Botones más chicos en álbumes y listas, «Seguir» relleno con animación, rebote al marcar ❤️ o agregar a la cola, fundido al pausar.
Año y género visibles en todas las filas en instalaciones nuevas; artista y álbum tocables en cada fila.
Limpieza inteligente: sugiere borrar descargas que no escuchás hace más de 6 meses (nunca las favoritas).
Nuevo: transición «sin pausas» o con fundido entre canciones, normalización de volumen, fondo animado y widget «Letra» (portada + letra sincronizada).

**No se compiló ni se probó en un celular** (sin Android SDK ni YouTube en este entorno); pasan las 542 pruebas JVM y las verificaciones estáticas.

## Descargas de listas enteras (error de 344 canciones, solo 5 bajaron)
- Causa: la cola lanzaba cientos de extracciones seguidas desde la misma conexión; YouTube respondía con el aviso anti-bot y cada canción se marcaba como error tras 3 intentos casi simultáneos.
- Ahora, al primer aviso la cola se frena (20 s, 40 s, 80 s… hasta 3 min), baja de a una canción con una pausa entre una y otra mientras haya avisos recientes, y la canción afectada vuelve a la cola (hasta 12 veces) en vez de quedar como error. Cada canción bajada con éxito relaja el freno. Si la vía rápida recibe el aviso no se insiste con yt-dlp por el mismo muro.
- «La carpeta de descargas no está disponible»: era un falso aviso por consultar la carpeta a la vez desde muchas descargas. Ahora se mira el permiso guardado (instantáneo), se recuerda 60 s que funciona, las copias a la carpeta se hacen de a una y el aviso no se repite.
- Los avisos de error se agrupan (uno cada 8 s; el detalle queda en Descargas).
- Para el link que no se podía leer: leer el link y las descargas usaban yt-dlp «pelado»; ahora usan el mismo cliente, motor JavaScript y caché que el reproductor, y rotan de cliente si hay aviso anti-bot. Videos muy cortos: los mínimos de tamaño y duración de la validación se escalan a la duración esperada.

## Navegación
- Con el reproductor abierto, Atrás ya no retrocede también las pantallas de detrás (los controladores de Atrás de esas pantallas se desactivan mientras el reproductor está arriba).
- Historial de navegación: ir al artista o álbum desde el reproductor, una fila o un álbum y volver con Atrás deja todo como estaba.
- Cola: «Quitar» deja el aviso Deshacer. Listas: quitar canciones o eliminar la lista también.
- Al sacar el aleatorio, lo que sigue queda en el orden original empezando por la canción siguiente a la que suena (luego las anteriores).

## Pantallas
- Álbum, lista y artista: Reproducir / Aleatorio compactos, «Descargar N que faltan» como texto chico; en el álbum el artista es un texto tocable (ya no un botón grande).
- «Seguir»: mismo botón, se rellena con una transición y rebota apenas; tilde y «Siguiendo».
- Rebote breve al marcar ❤️ y al agregar a la cola o «a continuación» (Ajustes → Navegación; se puede apagar).
- Al pausar, el volumen baja en ~0,3 s (Ajustes → Cola y errores → Al pausar; se puede apagar).
- Pestaña Descargas oculta por defecto en instalaciones nuevas; quien ya usaba Arcadia la sigue viendo.
- Año y género en las filas por defecto (instalaciones nuevas); en las existentes se respeta lo que ya tenían.
- Tocar el artista o el álbum en una fila abre su pantalla (Ajustes → Canciones; se puede apagar).
- El botón de salida de audio abre directamente el panel nativo de Android con los dispositivos disponibles.

## Búsqueda (máxima prioridad)
- Se ignoran etiquetas como «Remastered» / «Official» al comparar el título con lo buscado, y una versión en vivo o remix solo gana si lo escribiste.
- Bonus por posición de la fuente, por artista y canción que más escuchás (hasta 14 y 8 puntos) y penalización a clips sin álbum o de duración dudosa.

## Actualizaciones e instalación rechazada
- El instalador de Android informa ahora con textos claros si el sistema bloquea la instalación (Play Protect, instalador del fabricante como en Xiaomi) o si el archivo es inválido. No faltan permisos en Arcadia: lo decide el sistema.

## Compilación
- gradle.properties: construcción en paralelo, caché de compilación y compilación incremental de Kotlin. Módulos de Gradle separados: no se hicieron (riesgo alto sin poder compilar aquí).

## Audio entre canciones (nuevo)
- Ajustes → Reproductor → Entre canciones. **Sin pausas:** recorta los silencios de más de 1 s (final de una canción / comienzo de la siguiente); las pausas musicales cortas se respetan y Media3 corrige la posición. **Fundido:** baja el final y sube el comienzo (2–8 s); no superpone dos canciones: un crossfade con superposición necesita un segundo reproductor y no se hizo.
- **Normalizar el volumen** (apagado por defecto): mide el nivel de lo que suena y lo lleva hacia un nivel parejo (−9 dB … +6 dB, sin cortar el sonido). Es adaptativa: se ajusta en los primeros segundos de cada canción (no usa datos de volumen de YouTube).
- Todo corre en una etapa de audio propia (16 bits); con otro formato se desactiva sola. La salida en punto flotante queda desactivada para que esa etapa funcione.

## Fondo animado y widget «Letra» (nuevo)
- **Fondo animado** (Reproductor, apagado por defecto): tres manchas con los colores de la portada se mueven despacio mientras suena (una vuelta cada 90 s). No reacciona al ritmo (eso exigiría capturar el audio y pedir el permiso de micrófono). Se queda quieto en pausa y en los modos de ahorro; usa algo más de batería.
- **Widget «Letra»** (Ajustes → Widgets): portada grande, título y la línea de la letra sincronizada que suena, con la siguiente más tenue; solo trabaja si hay uno colocado y suena algo, y al cambiar de línea solo envía el texto. Android solo permite widgets en la pantalla de bloqueo en algunos dispositivos (tablets con Android 14 o más y teléfonos de versiones nuevas); donde no, funciona igual en la pantalla de inicio. Necesita que la canción tenga letra sincronizada (se busca sola si «Buscar letras automáticamente» está activo).

## No incluido en esta versión (pendiente)
Transmisión nativa a Nest Hub (requiere el SDK de Google Cast y probarlo en un dispositivo), recomendaciones con «mix diario» y «porque escuchaste X», traducción de letras, arreglo del reordenamiento en listas, rueda rápida en las listas, «#» abajo en el índice y reducción de memoria. Ninguno se simuló.
