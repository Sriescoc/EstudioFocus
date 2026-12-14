# EstudioFocus (Android Nativo · Kotlin)

Aplicación nativa Android precargada con tus 8 ramos, Macro-Bloques (Mañana 10:30–13:20 y Tarde 16:00–17:50), Mini-Breaks de 10 minutos y servicio nativo de auto-bloqueo integrado.

## Cómo generar el APK sin instalar nada en tu computador (GitHub Actions)
1. Crea un repositorio nuevo (público o privado) en GitHub.
2. Sube todos los archivos de esta carpeta respetando su estructura (incluyendo `.github/workflows/build-apk.yml`).
3. Ve a la pestaña **Actions** en GitHub, selecciona **Compilar APK EstudioFocus** y pulsa **Run workflow** (o espera a que termine el push inicial).
4. En ~3 minutos aparecerá el artefacto **EstudioFocus-APK** con `app-debug.apk` listo para descargar e instalar en tu teléfono Android.

## Activación del bloqueo automático en tu teléfono
1. Instala `app-debug.apk` y abre **EstudioFocus**.
2. Pulsa **Activar Bloqueo** (arriba a la izquierda), busca **EstudioFocus · Bloqueador de Estudio** en *Servicios instalados* de Accesibilidad y actívalo.
3. Usa el botón **Probar 1m** para verificar que durante 60 segundos bloquea cualquier otra app pero permite llamadas, Reloj y se desbloquea automáticamente al terminar.
