# Rendimiento — qué se evaluó y qué no (Arcadia 6.2)

**No se midió nada**: donde se desarrolló no hay Android SDK, dispositivo ni Profiler, así que no hay cifras de antes/después y no afirmo ninguna mejora global.

## Auditoría por código (confirmado)
- Las listas perezosas de Biblioteca, Artistas, Álbumes, Búsqueda e Inicio usan `key` estable en todos los `items`.
- Las consultas de Room corren en `Dispatchers.IO`; la biblioteca se carga al arrancar en segundo plano (`Store.warmUp`).
- La verificación de red está centralizada (`Net`/`NetPolicy`): sin red o con la regla en «Nunca», no se hace la petición.
- Las portadas se reducen a ~400 px al guardarlas; caché de imágenes de 48 MB y 12 % de RAM.
- El actualizador no usa tareas periódicas ni servicios: una consulta de unos KB como mucho 2 veces por día, 6 s después de abrir.

## Evaluado y NO aplicado (por riesgo sin poder probar)
| Técnica | Decisión |
|---|---|
| **R8 / reducción de recursos** | Disponible con `-Pminify=true` + `proguard-rules.pro`, **apagado**: youtubedl-android (Jackson, binarios), Room y Media3 usan reflexión; una regla faltante rompería la reproducción o las descargas solo en release. Probar en un dispositivo antes de activarlo. |
| **Baseline Profile / Macrobenchmark** | `profileinstaller` ya está incluido. Un perfil escrito a mano sin generarlo en un dispositivo puede ser inválido; se genera con un módulo de Macrobenchmark (requiere dispositivo). |
| **JankStats** | Útil para medir tirones, pero agrega una dependencia y sin dispositivo no aportaría datos. |
| **Índices nuevos en Room** (p. ej. `playlist_songs(videoId)`) | Cambiar el esquema obliga a una migración 6→7 que no pude ejecutar; un descuido impediría abrir la base de **todos** los usuarios. Se hace solo si una medición lo justifica. |

## Cómo medir (cuando tengas el celular)
Inicio en frío: `adb shell am start -W com.bibliotecayt/.MainActivity` (TotalTime). Fluidez: Perfetto o Android Studio Profiler → Frame timeline, con biblioteca grande. Memoria/batería: Profiler tras 1 hora de reproducción.

## 6.2.1 — carga de canciones y estabilidad en segundo plano
Qué cambió y por qué (sin cifras: no hay dispositivo ni acceso a YouTube en el entorno de desarrollo, así que **no medí tiempos**):
- Resolución en carrera escalonada en lugar de en serie → en el peor caso (una vía caída) ya no se suman 11 + 11 + 25 s.
- Comprobación previa de la URL, interruptor por vía y caché en disco.
- Precarga y canción siguiente sin yt-dlp.
- Manejo de errores en todas las corrutinas de fondo, wake mode de red y reanudación tras cierre del proceso.
Para medir: Mantenimiento → Ver diagnóstico muestra aciertos, fallos y tiempo medio por vía tras usar la app un rato.

## 6.3.1 — medición real (Xiaomi, Android 15) y correcciones
Datos del diagnóstico: InnerTube VR 0/19 (LOGIN_REQUIRED), embebido 0/19 (HTTP 403), yt-dlp 17 bien / 5 fallos, media 17,8 s.
Correcciones: una sola ejecución de yt-dlp sin forzar cliente, caché propia, resolución anticipada en lote de las 2 siguientes,
vías caídas con enfriamiento creciente y persistente, un único yt-dlp a la vez. Volver a medir con «Ver diagnóstico» tras usar la app.
