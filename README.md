# EstudioFocus v2

App Android nativa (Kotlin, sin dependencias externas) para estudiar con el telefono bloqueado.
Materias, clases y ayudantias marcadas a mano, avance medido contra el examen del 15 de enero, y una
pantalla de bloqueo con cuenta regresiva, musica y Gemini.

## Que hace

- **Bloqueo por horario.** Tramos de estudio de 50 minutos con mini-breaks de 10 (10:30-13:20 y
  16:00-17:50, domingo libre). No hay que activar nada: se arma solo.
- **Siempre permitido** durante el bloqueo: EstudioFocus, Gemini, Telefono y llamadas de emergencia,
  Reloj y alarmas, los controles de musica, la pantalla de inicio y el teclado.
- **Todo lo demas bloqueado**, incluidos Ajustes y el navegador. Cuando abres algo bloqueado aparece la
  pantalla de estudio en vez de la app.
- **Pantalla de bloqueo**: cuenta regresiva, reproductor (anterior / play-pausa / siguiente) y boton
  para abrir Gemini. Nada mas.
- **Avance simple**: marcas cada clase y cada ayudantia vista. El porcentaje es items marcados sobre el
  total del ramo. La pantalla de avance muestra cuantos dias quedan para el examen y cuantos items
  faltan por dia.
- **Salir cuesta**: dos confirmaciones, escribir ESTUDIAR y esperar 15 segundos.

## Como se compila

GitHub Actions compila en cada push a `main` (`.github/workflows/build-apk.yml`) y deja la APK en los
artefactos del run. Tambien levanta un emulador y sube capturas reales de cada pantalla
(artefacto `EstudioFocus-capturas`).

En local:

```
gradle assembleRelease
```

Necesitas JDK 17 y el SDK de Android (compileSdk 34).

## Firma estable

`keystore/estudiofocus.jks` esta en el repo y lo usa tanto `debug` como `release`. Las credenciales
estan en `app/build.gradle.kts` (alias `estudiofocus`, password `estudiofocus2027`). Como el repo es
privado, es la forma simple de que todas las APK futuras se instalen encima de la anterior y conserven
los datos.

La version instalada antes de la v2 se firmo con la clave temporal del runner de GitHub, que ya no
existe. Por eso la v2 pide **una ultima desinstalacion**; desde ahi, todas las actualizaciones entran
encima sin perder nada.

## Estructura

```
app/src/main/java/com/estudio/focus/
  model/Models.kt      ramos, estado, catalogo de los 8 ramos
  data/Store.kt        persistencia en SharedPreferences (JSON del framework)
  logic/Schedule.kt    horario de tramos y estado actual
  logic/BlockRules.kt  lista de paquetes permitidos
  service/BlockerService.kt   servicio de accesibilidad que bloquea
  service/NowPlaying.kt       lectura de la cancion actual (opcional)
  ui/MainActivity.kt   Hoy / Avance / Bloqueo
  ui/CourseActivity.kt marcar clases y ayudantias
  ui/LockActivity.kt   pantalla de bloqueo
  ui/Ui.kt             tema, anillo de cuenta regresiva, barras
app/src/main/assets/courses/   imagen de cada ramo
scripts/shots.sh      capturas en el emulador
```

## Lo que Android no permite sin ser administrador del dispositivo

Sin *device owner* la app no puede: impedir que la desinstalen o la fuercen a cerrarse, reactivar sola
el servicio de accesibilidad si lo apagas desde Ajustes (por eso Ajustes se bloquea durante la sesion),
sobrevivir al modo seguro o a un reinicio con el servicio apagado, ni impedir que bajes la persiana de
notificaciones. Con device owner si se puede, pero hay que configurarlo con el telefono recien
formateado y por cable.
