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
