# EstudioFocus v4

App Android nativa (Kotlin, sin dependencias externas) para estudiar con el telefono bloqueado.
Materias, clases y ayudantias marcadas a mano, avance medido contra el examen del 15 de enero en dias
de estudio de verdad (sin domingos ni feriados), y una pantalla de bloqueo con cuenta regresiva, musica
y Gemini.

## La escena se dibuja por codigo, no en video (17 dic 2026)

El camino de los clips esta **descartado**. Los veinte videos fotograficos salen de la app y el
personaje se dibuja con Canvas en una escena de 61 x 72 celdas.

Por que, en dos razones que se pueden verificar:

1. **No existe un par entero de escalas.** Una fila del lienzo son 6 dp, y a densidad 2,625 eso son
   15,75 px de pantalla. Para que el clip se dibujara sin escalas fraccionarias haria falta
   f x k = 15,75 con k y f enteros, y 15,75 es 63/4, asi que ningun k entero lo cumple (k=5 da 3,15;
   k=4 da 3,9375; k=3 da 5,25). Ademas k no puede pasar de 5, porque el lienzo de 61 celdas a 6 px
   son 366 y el clip mide 360 de ancho.
2. **El codec destruye el borde del pixel art.** Con yuv420p el color va a media resolucion y a
   crf 27 el H.264 deja anillos en cada borde duro. Lo que hace legible un dibujo de pixeles es el
   borde limpio, y el video lo borronea.

Se va con esto: los veinte `.mp4`, los veinte `poster_*`, `MascotClips.kt` entero, el `build_new.py`
y las listas de pingpong y de costuras, y las especificaciones de 360x640, 24 fps, 72 cuadros,
Constrained Baseline y bucle sin costura. Nada de eso significa nada cuando no hay archivo de video.

Lo que queda en su lugar, medido en el emulador de 1080 x 2400 px (densidad 2,625):

- paso de **16 px por celda** (6,095 dp), redondeado a pixel entero para que las verticales no tiemblen.
- lienzo de **976 x 1152 px** = 371,8 x 438,9 dp, dibujado **1:1** en las dos pantallas, sin escalar.
- personaje de **512 px = 195 dp**, el mismo tamano en Hoy y en el Bloqueo.
- en Hoy, con el heroe de 288,4 dp (757 px), se ven **47 filas** del lienzo (12,4 a 59,6), con la
  linea de piso a 278,3 dp del borde superior y 10,1 dp de piso a la vista.
- en Bloqueo, el lienzo entra completo: 52 px de margen a los lados y 624 px de franja arriba y abajo.

## Que cambio en la v4

- **Ritmo dinamico.** La tarjeta de HOY compara lo marcado contra lo que deberia llevar a esta
  altura del plan y dice en que situacion estas: MUY ATRASADO, ATRASADO, AL DIA, ADELANTADO o MUY
  ADELANTADO. El esperado sale de los items totales repartidos en los dias de estudio del plan
  (desde el primer dia con marcas hasta el examen, sin domingos ni feriados).
- **Meta recalculada para mañana.** Muestra cuantos items marcar mañana para volver al promedio:
  lo que falta repartido en los dias de estudio que quedan. Si vas adelantado la meta baja sola;
  si vas atrasado sube.
- Los casos de las capturas se siembran con un intent explicito (`--es seed atrasado|aldia|adelantado`);
  en uso normal no se ejecuta.

## Que cambio en la v3

- **El bloqueo ya no se escapa.** La v2 bloqueaba la primera vez y despues dejaba pasar todo: se
  quedaba pegada con una bandera interna (`LockActivity.isShowing`) que se encendia al crear la
  pantalla de bloqueo y no se apagaba nunca, asi que la segunda vez el servicio creia que la pantalla
  seguia arriba y no volvia a mostrarla. Ahora el servicio mira cada 600 ms cual es la app de adelante
  y decide de nuevo, sin banderas: da lo mismo si la app se abre desde el cajon, desde la barra de
  abajo, desde recientes o volviendo con el boton de atras.
- **Modo sesion estricto.** Con la sesion activa solo se puede usar Gemini y esta app. La pantalla de
  inicio, la barra de navegacion, Ajustes, el navegador y todas las demas apps quedan bloqueadas. Se
  dejan pasar solo las llamadas y emergencias, las alarmas, el teclado y los avisos del sistema, porque
  bloquearlos dejaria el telefono inservible.
- **Dias de estudio, no dias corridos.** El conteo ya no cuenta domingos ni el 25 de diciembre, el 31
  de diciembre ni el 1 de enero. Esos dias tampoco hay bloqueo ni cuentan para el ritmo por dia.
- **Plan de hoy.** Tarjeta nueva en la pantalla de Hoy: cuantos items hay que marcar hoy, cuantos
  llevas, la racha de dias y un grafico de los ultimos 7 dias, mas el ramo que conviene tocar.
- La pantalla de bloqueo dice que app se bloqueo ("Se bloqueo: Ajustes"), para que se vea que el
  bloqueo esta trabajando.

## Que hace

- **Bloqueo por horario.** Lunes a sabado, 6 sesiones: 10:30-11:20, 11:30-12:20, 12:30-13:20,
  16:00-16:50, 17:00-17:50 y 18:00-18:30 (las cinco primeras de 50 minutos, la ultima de 30), con
  descansos de 10 entre medio. Libre 13:20-16:00 y desde las 18:30. Domingo, feriados y el dia del
  examen libres todo el dia. No hay que activar nada.
- **Siempre permitido** durante la sesion: EstudioFocus, Gemini, teclado, Telefono y llamadas de
  emergencia, Reloj y alarmas, avisos del sistema.
- **Todo lo demas bloqueado**, incluidos Ajustes, el navegador y la pantalla de inicio.
- **Pantalla de bloqueo**: cuenta regresiva, reproductor (anterior / play-pausa / siguiente) y boton
  para abrir Gemini. Nada mas.
- **Avance simple**: marcas cada clase y cada ayudantia vista. El porcentaje es items marcados sobre el
  total del ramo. La pantalla de avance muestra los dias de estudio que quedan y cuantos items faltan
  por dia.
- **Salir cuesta**: dos confirmaciones, escribir ESTUDIAR y esperar 15 segundos.

## Como se compila

GitHub Actions compila en cada push a `main` (`.github/workflows/build-apk.yml`) y deja la APK en los
artefactos del run. Tambien levanta un emulador y sube capturas reales de cada pantalla, incluida la
prueba del camino que fallaba: abrir una app bloqueada, volver al inicio y abrirla otra vez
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
existe. Por eso la v2 pidio **una ultima desinstalacion**. La v3 usa la misma clave fija que la v2, asi
que se instala encima sin desinstalar y sin perder el avance marcado.

## Estructura

```
app/src/main/java/com/estudio/focus/
  model/Models.kt      ramos, estado, catalogo de los 8 ramos, marcas por dia
  data/Store.kt        persistencia en SharedPreferences (JSON del framework)
  logic/Schedule.kt    horario de tramos y estado actual
  logic/StudyCalendar.kt  dias de estudio: domingos y feriados no cuentan
  logic/Pace.kt        ritmo (atrasado/al dia/adelantado) y meta recalculada
  logic/Seed.kt        datos de ejemplo solo para las capturas del build
  logic/BlockRules.kt  lista estricta de paquetes permitidos
  service/BlockerService.kt   servicio de accesibilidad con revision cada 600 ms
  service/NowPlaying.kt       lectura de la cancion actual (opcional)
  ui/MainActivity.kt   Hoy / Avance / Bloqueo
  ui/CourseActivity.kt marcar clases y ayudantias
  ui/LockActivity.kt   pantalla de bloqueo
  ui/Ui.kt             tema, anillo de cuenta regresiva, barras
app/src/main/assets/courses/   imagen de cada ramo
scripts/shots.sh      capturas y prueba del bloqueo en el emulador
```

## Lo que Android no permite sin ser administrador del dispositivo

Sin *device owner* la app no puede: impedir que la desinstalen o la fuercen a cerrarse, reactivar sola
el servicio de accesibilidad si lo apagas desde Ajustes (por eso Ajustes se bloquea durante la sesion),
sobrevivir al modo seguro o a un reinicio con el servicio apagado, ni impedir que bajes la persiana de
notificaciones. Con device owner si se puede, pero hay que configurarlo con el telefono recien
formateado y por cable.

## v16 (14 dic 2026)

- Arreglo del video que no se movia: al calcular el alto de la tarjeta por su cuenta, la vista no medía al TextureView hijo, asi que el video se quedaba sin superficie y solo se veia la foto. Ahora se mide al hijo con el alto exacto y el video vuelve a dibujar.
- Se mantiene el aviso visible y el reintento sin recorte redondeado de la v15.

## v15 (14 dic 2026)

- Reproductor con diagnostico a la vista: si el video no arranca, la tarjeta escribe el nombre del clip y el codigo de error (o "no arranco"), para poder mandar una foto. Antes el fallo era silencioso y solo se veia la foto.
- Segundo intento automatico a los 3,5 s sin cuadro: se reintenta sin el recorte redondeado de las esquinas, que en algunos telefonos deja la superficie del video sin dibujar.
- Los 20 clips ya eran H.264 Constrained Baseline, nivel 3.0, yuv420p, 24 fps, sin B-frames, con el moov al principio: nada que cambiar ahi.

## v14 (14 dic 2026)

- Personaje mas grande sin perder el reloj: 186 dp de ancho (alto por proporcion 9:16, sin recortes), reloj a 168 dp y margenes mas ajustados, para que el reloj, la linea de la sesion y los dos botones se vean sin bajar la pantalla en un telefono de 1080x2400.

## v13 (14 dic 2026)

- El personaje ocupa todo el ancho de su tarjeta y el alto sale de la proporcion del video (9:16): se ve grande, centrado y completo, sin recortarle la cabeza ni las manos. La tarjeta sigue redondeada.
- El cuadre del contador corre en cada arranque de la app (Store.load), no una sola vez: es idempotente, solo ajusta la diferencia entre el total y el libro por dia, asi que ninguna actualizacion futura puede volver a descuadrar "hoy" contra "en total".

## v12 (14 dic 2026)

- Arreglo del contador: el libro de marcas por dia se cuadra con el total al abrir la app. Las marcas que quedaron sin fecha (de versiones anteriores) o anteriores al primer dia del plan se cuentan en el primer dia del plan, asi "Hoy llevas" y "En total" nunca dicen cosas distintas. En el dia 1 los dos numeros son iguales.
- El plan sigue en 172 items: 152 clases y 20 ayudantias (17+10, 20+5, 25+0, 20+0, 22+5, 15+0, 22+0, 11+0).

## v9 (14 dic 2026)

- La foto del primer cuadro queda siempre debajo del video, sin esconderse nunca: la tarjeta muestra al personaje aunque el telefono no pueda dibujar el video.
- Nada mas cambia respecto de v8.

## v8 (14 dic 2026)

- Cada clip tiene su foto de respaldo (el primer cuadro) detras del reproductor: la tarjeta del personaje se ve siempre, incluso mientras el video carga o si el telefono no puede dibujarlo.
- Nada mas cambia respecto de v7.

## v7 (14 dic 2026)

- Escenas nuevas: 20 clips en total (9 de estudio y 11 de descanso). Se suman pizarra, subrayado, calculadora, tarjetas de memoria y estudiar en el suelo; snack, caminata, serie, audifonos, agua y baile.
- Cada clip es un bucle de 3 s sin costura (ida y vuelta) a 360x640, sin audio, y rota uno distinto en cada sesion y en cada descanso.
- Nada mas cambia: horario, regla de dias, tarjeta de juego y bloqueo quedan igual que en v6.

## v6 (14 dic 2026)

- El personaje (clips verticales 360x640, 3 s, sin audio) se reproduce en bucle en la tarjeta del reloj: rota uno distinto en cada sesion (4 clips) y en cada descanso (5 clips).
- Tarjeta de juego: nivel, XP (10 por item marcado, 100 por nivel) y racha de dias seguidos marcando.
- Horario y regla de dias intactos: 6 sesiones (cinco de 50 min y la ultima de 30), descansos de 10, domingos y feriados libres, 26 dias de estudio del 14 dic al 14 ene.
