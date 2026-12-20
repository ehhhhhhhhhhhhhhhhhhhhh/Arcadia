# Actualizaciones de Arcadia desde GitHub

> Estado: **implementado pero NO probado en un dispositivo ni en GitHub Actions** (donde se desarrolló no hay Android SDK ni acceso a GitHub). La lógica de decisión, verificación, descarga reanudable y los scripts están probados con 40+ pruebas en la JVM; el flujo con Android (PackageInstaller, permisos, pantallas) y los workflows hay que probarlos una vez. Ver «Primera prueba» al final.

## ⚠️ Decisión pendiente tuya: la clave de firma

El `build.gradle.kts` de 6.1 firmaba el release con la clave **debug**, y el workflow viejo compilaba en un runner de GitHub que **genera una clave debug nueva en cada ejecución**. Consecuencia: un APK bajado de ese workflow *nunca* se instala encima de otro (Android exige la misma firma).

No generé ninguna clave nueva. Lo que hay que decidir es **con qué clave están firmadas las Arcadia que ya tenés instaladas**:

| Caso | Qué hacer |
|---|---|
| Las instalaste desde **Android Studio** (lo más probable) | Están firmadas con tu `debug.keystore` local (`%USERPROFILE%\.android\debug.keystore` en Windows). Subí **ese mismo archivo** como secreto (abajo). Alias `androiddebugkey`, contraseñas `android`. |
| Las instalaste desde un APK de GitHub Actions viejo | Esa clave se perdió (era efímera). **No hay forma de actualizar encima**: habría que desinstalar (perdiendo las descargas: hacé copia de seguridad antes). Avisame y armamos una clave propia y una migración. |
| No estás seguro | Compará huellas: `keytool -list -v -keystore debug.keystore` (SHA-256) contra la del APK instalado (`apksigner verify --print-certs`). |

La app **se protege sola**: antes de instalar compara la firma del APK descargado con la de la app instalada y, si no coinciden, no instala nada y lo explica.

## Configuración (una sola vez)
1. En el repositorio: *Settings → Secrets and variables → Actions*.
2. **Secrets**: `ARCADIA_KEYSTORE_BASE64` (el keystore en base64: PowerShell `[Convert]::ToBase64String([IO.File]::ReadAllBytes("ruta\debug.keystore"))`), `ARCADIA_KEYSTORE_PASSWORD`, `ARCADIA_KEY_ALIAS`, `ARCADIA_KEY_PASSWORD`.
3. **Variable** `ARCADIA_CERT_SHA256`: huella SHA-256 del certificado de las instalaciones actuales. Es **obligatoria**: el workflow no publica si la firma del APK no coincide.
4. Nunca subas el keystore al repositorio (`.gitignore` ya lo excluye).
5. Compilaciones locales: poné `updateRepo=usuario/repositorio` en `version.properties` (en GitHub Actions se completa solo).

## Publicar una versión (3 pasos)
1. Editá `version.properties`: subí `versionCode` (siempre mayor) y `versionName`. Opcional: escribí las novedades en `RELEASE_NOTES.md`.
2. Subí los cambios y creá la etiqueta: `git tag v6.3 && git push origin v6.3` (debe ser `v` + `versionName`).
3. El workflow **Publicar versión** corre pruebas, compila, verifica paquete/versión/firma, genera `update.json` + SHA-256 y crea el lanzamiento. Las apps lo detectan solas.

Una etiqueta con guion (`v6.3-beta.1`) se publica como **pre-lanzamiento**: la app nunca la ofrece (solo lee el lanzamiento «latest»). Las compilaciones de `ci.yml` (cada push) son de prueba, quedan 7 días como artefacto y no se publican.

El workflow **falla sin publicar** si: la etiqueta no coincide con `version.properties`, el `versionCode` no supera al publicado, ya existe esa etiqueta, faltan los secretos, fallan las pruebas, el paquete no es `com.bibliotecayt` o la firma no es la esperada.

## Qué ve el usuario
Al abrir la app (y como mucho 2 veces por día, sin red no hace nada) se consulta `releases/latest/download/update.json` (unos KB). Si hay versión nueva: cartel con versión actual → nueva, tamaño, «Ver cambios», **Actualizar ahora / Más tarde (mañana) / Recordarme en 3 días**. Con datos móviles pide confirmar el gasto. La descarga se puede **pausar y retomar** (HTTP Range), no se repite si ya está verificada, y se mide en el contador de datos como «appupdate». Antes de instalar se verifica: tamaño, SHA-256, paquete `com.bibliotecayt`, que coincida con el manifiesto, versión **superior** y **misma firma**. Se instala con `PackageInstaller`: **Android siempre pide confirmación** (no existe, sin permisos especiales, la instalación silenciosa) y, la primera vez, hay que permitir «Instalar apps desconocidas» para Arcadia (la app explica por qué y abre esa pantalla). Al abrir la nueva versión se comprueba que quedó instalada y se borran los APK. Se instala **encima**: no se toca nada de los datos; además, antes de abrir la base con una versión nueva se guarda una copia (`db_backup`, 2 últimas) con un botón de recuperación en Ajustes → Mantenimiento.

## Políticas (sin recompilar)
Workflow manual **Política de una versión publicada** (edita el `update.json` del lanzamiento):
- `min_version_code`: las instalaciones por debajo **deben** actualizar. Con `mandatory_after` (fecha UTC) se pueden posponer hasta esa fecha; después ya no (cartel sin «Más tarde»). Sin fecha: obligatoria desde ya.
- `halted=true`: retira la versión (las apps dejan de ofrecerla). `blocked`: lista de versionCode que no se ofrecen.
- Si la actualización obligatoria falla por red o servidor, el cartel explica el problema y ofrece **Reintentar**, **Abrir página de descarga** y **Seguir sin actualizar por ahora** (no deja la app inutilizable).
- Para revertir una versión mala a todos: retirala y publicá una nueva con `versionCode` mayor (Android no permite bajar de versión).

## Compatibilidad hacia adelante
`update.json` schema 1: no se quitan ni renombran campos, solo se agregan opcionales; las apps ignoran campos desconocidos. El actualizador de Arcadia es independiente del de yt-dlp (`YtDlpUpdater`).

## Primera prueba (obligatoria antes de repartir)
1. Configurá secretos y variable; publicá `v6.2` (ya está en `version.properties`).
2. Instalá 6.1 en un celular, abrí Arcadia, Ajustes → Mantenimiento → «Buscar ahora» (debe decir que hay 6.2), actualizá y comprobá que canciones, listas y ajustes siguen ahí.
3. Probá: sin red durante la descarga, «Pausar/Retomar», rechazar el permiso, y una política con plazo vencido.

## Límites conocidos
- Sin Android SDK no pude compilar ni ejecutar nada de esto en un dispositivo.
- No hay verificación de firma GPG ni de transparencia: la confianza descansa en HTTPS de GitHub + SHA-256 del manifiesto + firma del APK.
- No hay canal de pruebas dentro de la app (los pre-lanzamientos simplemente no se ofrecen). No hay despliegue gradual por porcentaje.
- Las consultas ocurren al abrir la app (no hay tarea periódica en segundo plano, a propósito: ahorra batería).
