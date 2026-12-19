#!/usr/bin/env bash
# Capturas reales de la app v3 corriendo en un emulador de telefono.
# Ademas de las pantallas de la app, prueba el bloqueo en el camino que fallaba:
# abrir una app bloqueada, volver a la pantalla de inicio y abrirla otra vez.
set -uxo pipefail

APK=apk/app-release.apk
PKG=com.estudio.focus
SVC="$PKG/$PKG.service.BlockerService"

# Matar la app con force-stop le saca el servicio de accesibilidad al sistema:
# hay que volver a activarlo despues de cada force-stop o el bloqueo no existe.
activar_accesibilidad() {
  adb shell settings put secure enabled_accessibility_services "$SVC" >/dev/null 2>&1 || true
  adb shell settings put secure accessibility_enabled 1 >/dev/null 2>&1 || true
}
mkdir -p shots

adb shell settings put global window_animation_scale 0 || true
adb shell settings put global transition_animation_scale 0 || true
adb shell settings put global animator_duration_scale 0 || true
adb shell svc power stayon true || true
adb shell settings put system screen_off_timeout 1800000 || true
# El emulador de CI es lento: los avisos de "no responde" tapan las capturas.
adb shell settings put global hide_error_dialogs 1 || true
adb shell input keyevent KEYCODE_WAKEUP || true
adb shell wm dismiss-keyguard || true
adb shell svc power stayon true || true

adb install -r "$APK"

# 0) El icono en el telefono. Va aca arriba, antes de activar la accesibilidad y con
# la app cerrada: con el servicio andando el telefono vuelve solo a la app y la
# captura sale la app, no el inicio.
adb shell am force-stop "$PKG" || true
adb shell input keyevent KEYCODE_HOME || true
sleep 3
adb exec-out screencap -p > shots/00-inicio-telefono.png
echo "== captura 00-inicio-telefono ($(stat -c %s shots/00-inicio-telefono.png) bytes)"
adb shell input keyevent KEYCODE_ALL_APPS || true
sleep 2
# Gesto lento desde el borde de abajo: es lo que abre el cajon en el lanzador de Pixel.
adb shell input swipe 540 2280 540 700 700 || true
sleep 4
echo "FOCO cajon: $(adb shell dumpsys window 2>/dev/null | grep -m1 mCurrentFocus)"
adb exec-out screencap -p > shots/00b-cajon-apps.png
echo "== captura 00b-cajon-apps ($(stat -c %s shots/00b-cajon-apps.png) bytes)"
# La ficha de la app en Ajustes muestra el icono en grande: es la prueba mas directa.
adb shell am start -a android.settings.APPLICATION_DETAILS_SETTINGS -d "package:$PKG" || true
sleep 10
echo "FOCO ficha: $(adb shell dumpsys window 2>/dev/null | grep -m1 mCurrentFocus)"
adb exec-out screencap -p > shots/00c-icono-ficha.png
echo "== captura 00c-icono-ficha ($(stat -c %s shots/00c-icono-ficha.png) bytes)"
adb shell input keyevent KEYCODE_HOME || true
sleep 2

# Hora y zona dentro de la ultima sesion (lunes 14 de diciembre, 18:00 = sesion 6 de 6).
adb root || true
sleep 3
adb shell cmd alarm set-timezone America/Santiago || true
adb shell setprop persist.sys.timezone America/Santiago || true
sleep 1
adb shell date 121518002026.00 || adb shell "su 0 date 121518002026.00" || true
adb shell date

# La misma cuenta que hace la app: del 14 de diciembre al 14 de enero.
python3 - <<'EOF'
import datetime
exam = datetime.date(2027, 1, 15)
today = datetime.date(2026, 12, 14)
feriados = {datetime.date(2026, 12, 25), datetime.date(2027, 1, 1)}
d = today
corridos = domingos = feriados_n = estudio = 0
while d < exam:
    corridos += 1
    if d.weekday() == 6:
        domingos += 1
    elif d in feriados:
        feriados_n += 1
    else:
        estudio += 1
    d += datetime.timedelta(days=1)
print(f"CUENTA: del {today} al {exam - datetime.timedelta(days=1)} corridos={corridos} domingos={domingos} feriados={feriados_n} dias_de_estudio={estudio}")
EOF

# Servicio de accesibilidad activado por adb (en el telefono lo activa el usuario una vez).
adb shell settings put secure enabled_accessibility_services "$SVC"
adb shell settings put secure accessibility_enabled 1
sleep 3
adb shell dumpsys accessibility | grep -i "estudiofocus" | head -5 || true

adb logcat -c || true

wake() {
  adb shell input keyevent KEYCODE_WAKEUP >/dev/null 2>&1 || true
  adb shell wm dismiss-keyguard >/dev/null 2>&1 || true
  sleep 1
}

resumed() {
  adb shell dumpsys activity activities 2>/dev/null | grep -E 'ResumedActivity' | head -1 | tr -d '\r'
}

# Espera a que cierta actividad quede arriba. Devuelve 1 si no llego en 25 s.
wait_for() {
  want=$1
  cur=""
  for i in $(seq 1 25); do
    cur=$(resumed)
    case "$cur" in
      *"$want"*) echo "ARRIBA: $cur"; return 0;;
    esac
    sleep 1
  done
  echo "NO LLEGO A '$want'. Quedo: $cur"
  return 1
}


# Cuanto CPU gasta la app en una ventana de tiempo, leido del propio proceso.
# 1 tick = 1/100 s: el porcentaje es ticks / segundos (100% = un nucleo entero).
medir_cpu() {
  etiqueta=$1
  seg=${2:-20}
  pid=$(adb shell pidof $PKG 2>/dev/null | tr -d '\r' | awk '{print $1}')
  if [ -z "$pid" ]; then echo "CPU $etiqueta: sin proceso"; return; fi
  a=$(adb shell cat /proc/$pid/stat 2>/dev/null | awk '{print $14+$15}' | tr -d '\r')
  sleep "$seg"
  b=$(adb shell cat /proc/$pid/stat 2>/dev/null | awk '{print $14+$15}' | tr -d '\r')
  if [ -z "$a" ] || [ -z "$b" ]; then echo "CPU $etiqueta: no se pudo leer"; return; fi
  echo "CPU $etiqueta: $((b-a)) ticks en ${seg}s = $(( (b-a)/seg ))% de un nucleo (pid $pid)"
}

shot() {
  name=$1
  adb exec-out screencap -p > "shots/$name.png"
  echo "== captura $name ($(stat -c %s "shots/$name.png") bytes) :: $(resumed)"
}

# Abre una app y deja que el bloqueo actue.
startapp() {
  wake
  adb shell am start "$@" 2>&1 | head -3
  sleep 6
  wake
}

wake

# Si la hora no quedo dentro del tramo, se fuerza el bloqueo por 30 minutos.
EXTRA=""
HORA=$(adb shell date +%H 2>/dev/null | tr -d '\r')
if [ "$HORA" != "18" ]; then
  echo "AVISO: la hora del emulador es $HORA, uso bloqueo de prueba"
  EXTRA="--ez testlock true"
fi

# 1) Pantalla de hoy con el horario real (sesion de la manana).
# Primero se deja el telefono como lo deja el onboarding: una instalacion limpia ya no siembra
# el catalogo, y sin ramos todas las capturas de estados saldrian vacias.
startapp -n $PKG/.ui.MainActivity --es seed instalado
wait_for "$PKG" || true
sleep 2
shot 01-hoy

# Cuanto cuesta tener la app adelante con la sesion andando.
medir_cpu app-adelante 20

# 2) Abrir una app que no esta permitida (Ajustes): debe salir la pantalla de estudio.
startapp -n com.android.settings/.Settings
wait_for "LockActivity" || true
shot 02-bloqueo-ajustes

# 3) EL BUG QUE REPORTÓ: volver al inicio y abrir la misma app otra vez.
adb shell input keyevent KEYCODE_HOME >/dev/null 2>&1 || true
sleep 5
startapp -n com.android.settings/.Settings
wait_for "LockActivity" || true
shot 03-bloqueo-reentrada

# 4) La pantalla de inicio tambien queda bloqueada durante la sesion.
adb shell input keyevent KEYCODE_HOME >/dev/null 2>&1 || true
sleep 6
wake
wait_for "LockActivity" || true
shot 04-bloqueo-inicio

# 5) Otra app distinta a la del primer bloqueo.
startapp -a android.intent.action.VIEW -d https://example.com
wait_for "LockActivity" || true
shot 05-bloqueo-navegador

# 6) Pantallas de la app.
startapp -n $PKG/.ui.MainActivity $EXTRA --ez testlock true
wait_for "$PKG" || true
shot 06-hoy-sesion

startapp -n $PKG/.ui.MainActivity --es tab avance
wait_for "$PKG" || true
shot 07-avance

startapp -n $PKG/.ui.MainActivity --es tab bloqueo
wait_for "$PKG" || true
shot 08-bloqueo-ajustes-app

# Marcar clases y ayudantias de verdad, tocando las casillas en pantalla.
startapp -n $PKG/.ui.CourseActivity --es courseId corp_fin
wait_for "CourseActivity" || true
for xy in "179 996" "414 996" "648 996" "179 1106" "414 1705"; do
  adb shell input tap $xy >/dev/null 2>&1 || true
  sleep 1
done
sleep 1
shot 09-ramo

# El intent de am start se entrega a la actividad que este arriba (CourseActivity lo ignora),
# asi que cerramos la app para que cada captura arranque con su estado.
adb shell am force-stop $PKG >/dev/null 2>&1 || true
  activar_accesibilidad
sleep 2
startapp -n $PKG/.ui.MainActivity --ez lock true
wait_for "LockActivity" || true
shot 10-pantalla-bloqueo

# 8) Despues del bloque (18:45) para ver el texto en castellano simple.
adb shell date 121518452026.00 || adb shell "su 0 date 121518452026.00" || true
adb shell date
adb shell am force-stop $PKG >/dev/null 2>&1 || true
  activar_accesibilidad
sleep 2
startapp -n $PKG/.ui.MainActivity --es seed limpio
wait_for "MainActivity" || true
shot 11-dia-terminado

# 7) Ritmo: tres casos sembrados a proposito (atrasado, al dia y adelantado).
# La misma cuenta que hace la app, para que quede en el log junto a las capturas.
python3 - <<'EOF'
import datetime
exam = datetime.date(2027, 1, 15)
today = datetime.date(2026, 12, 14)
feriados = {datetime.date(2026, 12, 25), datetime.date(2027, 1, 1)}
def estudio(d): return d.weekday() != 6 and d not in feriados
# el plan parte seis dias de estudio atras
inicio = today
n = 0
while n < 6:
    inicio -= datetime.timedelta(days=1)
    if estudio(inicio): n += 1
pasados = sum(1 for i in range((today - inicio).days) if estudio(inicio + datetime.timedelta(days=i)))
quedan = sum(1 for i in range(0, (exam - today).days) if estudio(today + datetime.timedelta(days=i)))
total_dias = pasados + quedan
items = 172
esperado = round(items * pasados / total_dias)
print(f"RITMO: inicio={inicio} pasados={pasados} quedan={quedan} dias_totales={total_dias} plan_por_dia={items/total_dias:.2f} esperado={esperado}")
faltan1 = items - 3
print(f"  dia1: hechos=3 pasados=0 quedan={quedan} meta_hoy={-(-faltan1//quedan)} mañana={-(-faltan1//(quedan-1))}")
for nombre, hechos in (("atrasado", 8), ("aldia", 28), ("adelantado", 70)):
    faltan = items - hechos
    print(f"  {nombre}: hechos={hechos} ratio={hechos/esperado:.2f} mañana={-(-faltan//(quedan-1))} hoy={-(-faltan//quedan)}")
EOF

for caso in atrasado aldia adelantado; do
  adb shell am force-stop $PKG >/dev/null 2>&1 || true
  activar_accesibilidad
  sleep 2
  startapp -n $PKG/.ui.MainActivity --es seed "$caso"
  wait_for "MainActivity" || true
  shot "1x-ritmo-$caso"
done

# 12) El personaje en el reloj: un clip real corriendo en sesion y otro en descanso.
adb shell date 121518002026.00 || adb shell "su 0 date 121518002026.00" || true
adb shell am force-stop $PKG >/dev/null 2>&1 || true
  activar_accesibilidad
sleep 2
startapp -n $PKG/.ui.MainActivity
wait_for "MainActivity" || true
sleep 5
shot 12-personaje-sesion
sleep 2
shot 12b-personaje-sesion-dos

adb shell date 121511222026.00 || adb shell "su 0 date 121511222026.00" || true
adb shell am force-stop $PKG >/dev/null 2>&1 || true
  activar_accesibilidad
sleep 2
startapp -n $PKG/.ui.MainActivity
wait_for "MainActivity" || true
sleep 5
shot 13-personaje-descanso
sleep 2
shot 13b-personaje-descanso-dos

# 14) El caso que reporto: dia 1 del plan con 10 items marcados (dos sin fecha, de una version
# anterior). "Hoy llevas" y "En total" tienen que decir lo mismo.
adb shell date 121518002026.00 || adb shell "su 0 date 121518002026.00" || true
adb shell am force-stop $PKG >/dev/null 2>&1 || true
  activar_accesibilidad
sleep 2
startapp -n $PKG/.ui.MainActivity --es seed dia1
wait_for "MainActivity" || true
sleep 3
shot 14-hoy-dia1
# El cuadro de contadores queda abajo del personaje: se baja dos veces para que se vean los dos numeros.
adb shell input swipe 540 1900 540 800 300 || true
sleep 2
adb shell input swipe 540 1900 540 800 300 || true
sleep 2
shot 14b-hoy-dia1-contadores
# Dos arrastres cortos mas, dentro del texto y no sobre los botones, para que el cuadro HOY
# con la barra en palabras quede entero.
adb shell input swipe 540 2100 540 1500 400 || true
sleep 1
adb shell input swipe 540 2100 540 1500 400 || true
sleep 2
shot 14c-hoy-dia1-palabras
# Avance con el mismo estado sembrado: los numeros tienen que cuadrar con la tarjeta de Hoy.
adb shell am force-stop $PKG >/dev/null 2>&1 || true
  activar_accesibilidad
sleep 2
startapp -n $PKG/.ui.MainActivity --es seed dia1 --es tab avance
wait_for "MainActivity" || true
sleep 3
shot 14d-avance-dia1
adb shell am force-stop $PKG >/dev/null 2>&1 || true
  activar_accesibilidad
sleep 2
startapp -n $PKG/.ui.MainActivity --es seed dia1
wait_for "MainActivity" || true
sleep 2
for i in 1 2 3 4; do
  adb shell input swipe 540 1500 540 2100 300 || true
  sleep 1
done

# El clip tiene que estar corriendo: dos capturas seguidas no pueden ser iguales.
python3 - <<'EOF'
from PIL import Image, ImageChops, ImageStat
def movimiento(a, b):
    ia = Image.open(a).convert("L")
    ib = Image.open(b).convert("L")
    if ia.size != ib.size:
        return -1
    return sum(ImageStat.Stat(ImageChops.difference(ia, ib)).mean)
for a, b in (("shots/12-personaje-sesion.png", "shots/12b-personaje-sesion-dos.png"),
             ("shots/13-personaje-descanso.png", "shots/13b-personaje-descanso-dos.png")):
    print("MOVIMIENTO", a, round(movimiento(a, b), 2))
    ia = Image.open(a).convert("L"); ib = Image.open(b).convert("L")
    w, h = ia.size
    caja = (int(w * 0.327), int(h * 0.188), int(w * 0.670), int(h * 0.462))
    da = ia.crop(caja); db = ib.crop(caja)
    m = round(sum(ImageStat.Stat(ImageChops.difference(da, db)).mean), 2)
    print("TARJETA", a, "movimiento_en_la_tarjeta", m,
          "VIDEO_CAPTURADO" if m > 0.3 else "SOLO_FOTO_FIJA")
EOF

# 15) Sabado liviano: 12:00-12:50, 13:00-13:50, 16:00-16:50 y 17:00-17:50, con la meta del dia
# calculada por capacidad (200 minutos el sabado contra 280 un dia de semana).
adb shell date 121912302026.00 || adb shell "su 0 date 121912302026.00" || true
adb shell date
adb shell am force-stop $PKG >/dev/null 2>&1 || true
  activar_accesibilidad
sleep 2
startapp -n $PKG/.ui.MainActivity --es seed sabado
wait_for "MainActivity" || true
sleep 3
shot 15-sabado-hoy
adb shell input swipe 540 1900 540 800 300 || true
sleep 2
adb shell input swipe 540 1900 540 800 300 || true
sleep 2
shot 15a-sabado-horario
adb shell input swipe 540 2100 540 1500 400 || true
sleep 1
adb shell input swipe 540 2100 540 1500 400 || true
sleep 2
shot 15b-sabado-meta

# 16) La cuenta de dias sale de la fecha del telefono, no del inicio del plan.
#     Dos fechas distintas para ver que los numeros se mueven solos.
adb shell date 121518002026.00 || adb shell "su 0 date 121518002026.00" || true
adb shell date
adb shell am force-stop $PKG >/dev/null 2>&1 || true
  activar_accesibilidad
sleep 2
startapp -n $PKG/.ui.MainActivity --es seed dia1 --es tab avance
wait_for "MainActivity" || true
sleep 3
shot 16-avance-dic15
adb shell am force-stop $PKG >/dev/null 2>&1 || true
  activar_accesibilidad
sleep 2
startapp -n $PKG/.ui.MainActivity --es seed dia1
wait_for "MainActivity" || true
sleep 2
adb shell input swipe 540 1900 540 800 300 || true
sleep 1
adb shell input swipe 540 1900 540 800 300 || true
sleep 2
adb shell input swipe 540 2100 540 1500 400 || true
sleep 1
adb shell input swipe 540 2100 540 1500 400 || true
sleep 2
shot 16a-hoy-dic15

adb shell date 010218002027.00 || adb shell "su 0 date 010218002027.00" || true
adb shell date
adb shell am force-stop $PKG >/dev/null 2>&1 || true
  activar_accesibilidad
sleep 2
startapp -n $PKG/.ui.MainActivity --es seed dia1 --es tab avance
wait_for "MainActivity" || true
sleep 3
shot 16b-avance-ene2

# 17) Grabacion: arranque, sesion con la bolita, la hoja y el cambio de pestana.
adb shell settings put global window_animation_scale 1 || true
adb shell settings put global transition_animation_scale 1 || true
adb shell settings put global animator_duration_scale 1 || true
adb shell am force-stop com.android.chrome >/dev/null 2>&1 || true
adb shell am force-stop $PKG >/dev/null 2>&1 || true
  activar_accesibilidad
adb shell date 121518002026.00 || adb shell "su 0 date 121518002026.00" || true
adb shell input keyevent KEYCODE_WAKEUP || true
adb shell wm dismiss-keyguard || true
sleep 2
# VEINTICUATRO SEGUNDOS, que es lo que Santiago pidio: entre veinte y treinta. Antes eran
# treinta y cuatro y el final abria la hoja de accesibilidad, que no es una animacion de la app.
# LA SEGUNDA VERSION DEL VIDEO: el personaje cambiando de lugar. Se graba con la app ya arriba,
# asi no entra el arranque negro, y despues se lanza a tres horas distintas para que el itinerario
# lo ponga en tres lugares distintos: cocina a las 10:15, terraza a las 13:30 y biblioteca a las
# 16:30. Al final, los tres cambios de pestana, que son la transicion, el dock y los numeros.
adb shell am force-stop $PKG >/dev/null 2>&1 || true
sleep 1
startapp -n $PKG/.ui.MainActivity --es seed dia1 --es hora 10:15 --es forma A
wait_for "MainActivity" || true
sleep 6
adb shell screenrecord --time-limit 32 --bit-rate 12000000 --size 720x1600 /sdcard/demo.mp4 &
REC=$!
sleep 5
adb shell am force-stop $PKG >/dev/null 2>&1 || true
startapp -n $PKG/.ui.MainActivity --es seed dia1 --es hora 13:30 --es forma A
wait_for "MainActivity" || true
sleep 6
adb shell am force-stop $PKG >/dev/null 2>&1 || true
startapp -n $PKG/.ui.MainActivity --es seed dia1 --es hora 16:30 --es forma B
wait_for "MainActivity" || true
sleep 6
adb shell input tap 530 2228 || true
sleep 4
adb shell input tap 880 2228 || true
sleep 3
adb shell input tap 190 2228 || true
sleep 3
wait $REC || true
adb pull /sdcard/demo.mp4 shots/demo.mp4 || true
if command -v ffmpeg >/dev/null 2>&1; then
  ffmpeg -y -v error -i shots/demo.mp4 -t 26 -r 30 -c:v libx264 -pix_fmt yuv420p -crf 20 shots/demo30.mp4 \
    && mv shots/demo30.mp4 shots/demo.mp4 || true
fi
ffprobe -v error -show_entries stream=width,height,avg_frame_rate -show_entries format=duration \
  -of default=nw=1 shots/demo.mp4 || true

# 18) El bloqueo es la app en estado de sesion, no una pantalla aparte.
arriba_app() {
  adb shell dumpsys activity activities 2>/dev/null | grep -m1 -o 'topResumedActivity.*' | grep -c 'estudio.focus' || true
}
adb shell settings put global animator_duration_scale 0 || true
adb shell date 121518002026.00 || adb shell "su 0 date 121518002026.00" || true
adb shell input keyevent KEYCODE_WAKEUP || true
adb shell wm dismiss-keyguard || true
adb shell am force-stop $PKG >/dev/null 2>&1 || true
  activar_accesibilidad
sleep 2

startapp -n $PKG/.ui.MainActivity --ez testlock true
wait_for "MainActivity" || true
sleep 4
echo "PRUEBA sesion: app adelante=$(arriba_app)"
shot 18a-sesion-en-la-app

tap_texto "Terminar la sesión" || true
sleep 3
adb shell input tap 540 2100 || true
sleep 3
echo "PRUEBA salir: app adelante=$(arriba_app)"
shot 18b-tras-salir

startapp -n $PKG/.ui.MainActivity --ez testlock true
wait_for "MainActivity" || true
sleep 3
# Con la app ya corriendo, el servicio se activa y se comprueba antes de medir.
activar_accesibilidad
sleep 2
echo "PRUEBA accesibilidad: $(adb shell settings get secure enabled_accessibility_services 2>/dev/null | tr -d '\r')"
adb shell am start -a android.settings.SETTINGS >/dev/null 2>&1 || true
sleep 6
echo "PRUEBA vuelve: app adelante=$(arriba_app)"
adb shell dumpsys activity activities 2>/dev/null | grep -m1 -o 'topResumedActivity.*' || true
shot 18c-vuelve-la-app

adb shell am force-stop $PKG >/dev/null 2>&1 || true
  activar_accesibilidad
sleep 3
startapp -n $PKG/.ui.MainActivity
wait_for "MainActivity" || true
sleep 4
echo "PRUEBA force-stop: app adelante=$(arriba_app)"
shot 18d-tras-force-stop

# 19) Lo que NO se puede arrancar de vuelta durante la sesion.
arriba_es() {
  adb shell dumpsys activity activities 2>/dev/null | grep -m1 -o 'topResumedActivity.*' | grep -c "$1" || true
}
startapp -n $PKG/.ui.MainActivity --ez testlock true
wait_for "MainActivity" || true
sleep 4
adb shell monkey -p com.google.android.googlequicksearchbox -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1 || true
sleep 10
echo "PRUEBA gemini: arriba=$(arriba_es googlequicksearchbox) app=$(arriba_es estudio.focus)"
# La app quedo atras: esto mide solo el servicio.
medir_cpu app-atras 20
shot 18g-gemini-diez-segundos
adb shell am start -a android.intent.action.DIAL >/dev/null 2>&1 || true
sleep 8
echo "PRUEBA telefono: arriba=$(arriba_es dialer) app=$(arriba_es estudio.focus)"
adb shell am force-stop $PKG >/dev/null 2>&1 || true
  activar_accesibilidad

# 19b) Un ramo sin ayudantias: la seccion no tiene que aparecer.
adb shell am force-stop $PKG >/dev/null 2>&1 || true
  activar_accesibilidad
sleep 2
startapp -n $PKG/.ui.CourseActivity --es courseId intl_fin
wait_for "CourseActivity" || true
sleep 2
shot 19b-ramo-sin-ayudantias

# 20) Tanda que pidio el disenador para cerrar P2. Todas con el estado exacto, sin tocar
# la pantalla salvo donde el gesto es justamente lo que se quiere ver.

# Hoy sin lengueta, con sesion activa: el heroe, el anillo, el boton y la fila Siguiente.
adb shell am force-stop $PKG >/dev/null 2>&1 || true
  activar_accesibilidad
sleep 2
startapp -n $PKG/.ui.MainActivity --ez testlock true
wait_for "MainActivity" || true
sleep 6
shot 20-hoy-sin-lengueta

# Tres cambios de pestana seguidos: uno por captura, y una cuarta de vuelta a Hoy.
adb shell input tap 530 2228 || true
sleep 1
shot 20b-pestana-avance-1
adb shell input tap 880 2228 || true
sleep 1
shot 20c-pestana-bloqueo-1
adb shell input tap 190 2228 || true
sleep 1
shot 20d-pestana-hoy-1
adb shell input tap 530 2228 || true
sleep 1
shot 20e-pestana-avance-2
adb shell input tap 880 2228 || true
sleep 1
shot 20f-pestana-bloqueo-2
adb shell input tap 190 2228 || true
sleep 2
shot 20g-pestana-hoy-2

# Bloqueo con el bloqueador encendido.
adb shell am force-stop $PKG >/dev/null 2>&1 || true
  activar_accesibilidad
sleep 2
startapp -n $PKG/.ui.MainActivity --es tab bloqueo
wait_for "MainActivity" || true
sleep 4
shot 21-bloqueo-encendido

# Ajustes con la hoja abierta.
adb shell am force-stop $PKG >/dev/null 2>&1 || true
  activar_accesibilidad
sleep 2
startapp -n $PKG/.ui.MainActivity --ez ajustes true
wait_for "MainActivity" || true
sleep 4
shot 22-ajustes-hoja

# La ficha del item abierta.
adb shell am force-stop $PKG >/dev/null 2>&1 || true
  activar_accesibilidad
sleep 2
startapp -n $PKG/.ui.MainActivity --es seed dia1 --ez ficha true
wait_for "MainActivity" || true
sleep 4
shot 23-ficha-item

# La franja de deshacer: en Curso se desmarca un cuadro que ya estaba marcado.
adb shell am force-stop $PKG >/dev/null 2>&1 || true
  activar_accesibilidad
sleep 2
startapp -n $PKG/.ui.CourseActivity --es courseId corp_fin
wait_for "CourseActivity" || true
adb shell input tap 179 996 >/dev/null 2>&1 || true
sleep 2
shot 24-deshacer

# Avance con datos sembrados y desplazado hasta abajo.
adb shell am force-stop $PKG >/dev/null 2>&1 || true
  activar_accesibilidad
sleep 2
startapp -n $PKG/.ui.MainActivity --es seed dia1 --es tab avance
wait_for "MainActivity" || true
sleep 3
shot 25-avance-arriba-sembrado
adb shell input swipe 540 1900 540 500 300 || true
sleep 1
adb shell input swipe 540 1900 540 500 300 || true
sleep 2
shot 26-avance-abajo

# El heroe en dos tiempos: al aparecer y un segundo despues. Tienen que coincidir.
adb shell am force-stop $PKG >/dev/null 2>&1 || true
  activar_accesibilidad
sleep 2
startapp -n $PKG/.ui.MainActivity --ez testlock true
wait_for "MainActivity" || true
shot 27-heroe-primer-cuadro
sleep 2
shot 28-heroe-un-segundo

# 30-34) Los estados vacios del disenador (seccion 8 de la especificacion).
# Recien instalada: sin onboarding hecho, asi que la app abre en el paso 1 del onboarding.
adb shell pm clear $PKG >/dev/null 2>&1 || true
sleep 1
startapp -n $PKG/.ui.MainActivity
wait_for "MainActivity" || true
sleep 4
shot 30-onboarding-paso-1

# Ya paso el onboarding y se quedo sin ramos: la hoja de configurar plan, no el onboarding.
adb shell am force-stop $PKG >/dev/null 2>&1 || true
sleep 1
startapp -n $PKG/.ui.MainActivity --es seed sinplan
wait_for "MainActivity" || true
sleep 3
shot 30b-sin-plan-configurar

# Un ramo que no esta en el catalogo, con el id generado del nombre como los del onboarding.
adb shell am force-stop $PKG >/dev/null 2>&1 || true
sleep 1
startapp -n $PKG/.ui.MainActivity --es seed nuevo
wait_for "MainActivity" || true
sleep 3
shot 30c-ramo-nuevo-hoy
adb shell input tap 530 2228 || true
sleep 2
shot 30d-ramo-nuevo-avance

# Los ocho ramos del catalogo con sus marcas dibujadas y un ramo armado a mano con iniciales,
# en la misma lista: la marca se queda donde hay marca y el cuadro vacio no vuelve.
adb shell am force-stop $PKG >/dev/null 2>&1 || true
sleep 1
startapp -n $PKG/.ui.MainActivity --es seed catalogo --es tab avance
wait_for "MainActivity" || true
sleep 3
shot 30e-catalogo-avance
# Baja hasta la lista de ramos: ahi se ven las ocho marcas y el ramo con iniciales juntos.
adb shell input swipe 540 1900 540 500 300 || true
sleep 1
adb shell input swipe 540 1900 540 500 300 || true
sleep 2
shot 30e2-catalogo-avance-lista
adb shell input tap 190 2228 || true
sleep 2
shot 30f-catalogo-hoy

# La escena dibujada por codigo, para medir el encuadre: lienzo de 61 x 72 celdas a 16 px por
# celda, 47,3 filas visibles y el personaje de relleno entero con los pies en el piso.
adb shell am force-stop $PKG >/dev/null 2>&1 || true
sleep 1
startapp -n $PKG/.ui.MainActivity --es seed dia1 --es escena pieza
wait_for "MainActivity" || true
sleep 4
shot 30g-escena-hoy
# El mismo cuadro en densidad 3 (360 dp de ancho): el lienzo de 1098 px no entra en 1080 y la
# vista lo recorta media celda por lado. Sirve para ver que el recorte se lee como margen.
adb shell wm density 480 || true
sleep 2
adb shell am force-stop $PKG >/dev/null 2>&1 || true
sleep 1
startapp -n $PKG/.ui.MainActivity --es seed dia1 --es escena pieza
wait_for "MainActivity" || true
sleep 4
shot 30h-escena-hoy-densidad-3
# La misma densidad 3 pero con el personaje DE PIE: es donde se ve el tamano de verdad, porque
# el acostado ocupa 29 celdas a lo ancho y no dice nada del alto.
adb shell am force-stop $PKG >/dev/null 2>&1 || true
sleep 1
startapp -n $PKG/.ui.MainActivity --es seed dia1 --es escena pieza --es pose de_pie
wait_for "MainActivity" || true
sleep 4
shot 30l-escena-densidad-3-de-pie
adb shell wm density reset || true
sleep 2
# La misma escena con la otra familia de pose: sentado en el ancla 48, con la silla y el
# escritorio de Su pieza. Aca se mide si la cadera apoya en el asiento de la fila 47.
adb shell am force-stop $PKG >/dev/null 2>&1 || true
sleep 1
startapp -n $PKG/.ui.MainActivity --es seed dia1 --es escena pieza --es pose computador
wait_for "MainActivity" || true
sleep 4
shot 30i-escena-hoy-sentado
# La misma escena con la pose de escribir: es la que lleva el cuaderno en la mano, y sirve para
# ver el canto del cuaderno contra la pared y la mesa, que es lo que el revisor mide.
adb shell am force-stop $PKG >/dev/null 2>&1 || true
sleep 1
startapp -n $PKG/.ui.MainActivity --es seed dia1 --es escena pieza --es pose escribir
wait_for "MainActivity" || true
sleep 4
shot 30j-escena-hoy-escribir
# El laboratorio: el unico lugar cuyo frente arranca en la columna 24 y sube a la fila 39.
adb shell am force-stop $PKG >/dev/null 2>&1 || true
sleep 1
startapp -n $PKG/.ui.MainActivity --es seed dia1 --es escena laboratorio --es pose escribir --es ancla 40
wait_for "MainActivity" || true
sleep 4
shot 30k-escena-laboratorio
# Tres cuadros seguidos de la pose escribiendo: con una sola imagen no se puede medir si el
# personaje se mueve entre cuadros. Van sin pausa, a lo que tarde el screencap.
adb shell am force-stop $PKG >/dev/null 2>&1 || true
sleep 1
startapp -n $PKG/.ui.MainActivity --es seed dia1 --es escena pieza --es pose escribir
wait_for "MainActivity" || true
sleep 4
# Un segundo entre cuadro y cuadro: el parpadeo y el aliento no cambian en trescientos
# milisegundos, y con las tres capturas seguidas salian dos identicas.
shot 30m-escribir-cuadro-1
sleep 1
shot 30m-escribir-cuadro-2
sleep 1
shot 30m-escribir-cuadro-3
# La pantalla de Bloqueo, que ahora dibuja el mismo personaje que Hoy: es la que falta para
# comparar la altura entre las dos pantallas. Se abre en vista previa y no abriendo una app
# bloqueada, porque a esta altura del guion la sesion ya termino y el bloqueo no salta.
adb shell am force-stop $PKG >/dev/null 2>&1 || true
sleep 1
startapp -n $PKG/.ui.LockActivity --ez preview true
wait_for "LockActivity" || true
sleep 3
shot 30n-bloqueo-escena
# LA MISMA PANTALLA EN UNA SESION REAL, sin nada de la vista previa: es la que hay que medir,
# porque la de arriba trae el aviso, la cabecera y el boton de cerrar, que en una sesion no estan.
adb shell am force-stop $PKG >/dev/null 2>&1 || true
sleep 1
# La pantalla de bloqueo se abre DIRECTA y sin el extra de vista previa: asi se dibuja el mismo
# diseño que en una sesion real (los avisos y el boton de cerrar son solo de la vista previa) y no
# depende de que el bloqueador intercepte otra app, que en el emulador es lo que viene fallando.
startapp -n $PKG/.ui.LockActivity
wait_for "LockActivity" || true
sleep 4
shot 30q-bloqueo-sesion-real
# LA TARJETA "SEMANA POR SEMANA", en Avance, con doce dias de estudio sembrados: dos semanas
# cerradas y la que corre. Se baja un poco para que la tarjeta entre entera en el cuadro.
adb shell am force-stop $PKG >/dev/null 2>&1 || true
sleep 1
startapp -n $PKG/.ui.MainActivity --es seed semanas
wait_for "MainActivity" || true
sleep 4
adb shell input tap 530 2228 || true
sleep 3
adb shell input swipe 540 1800 540 900 300 || true
sleep 2
shot 30r-avance-semanas
# LA REGLA DEL GUION: una semana sin dias de estudio transcurridos no muestra promedio. Se pone el
# reloj del emulador en un DOMINGO y se siembra un plan que empieza ese mismo dia: la semana en
# curso queda con un solo dia dentro del plan y no es de estudio, asi que no hay divisor y el
# promedio tiene que salir «—» y no cero. Despues se devuelve el reloj al 15.
adb shell date 121318002026.00 || adb shell "su 0 date 121318002026.00" || true
adb shell am force-stop $PKG >/dev/null 2>&1 || true
sleep 1
startapp -n $PKG/.ui.MainActivity --es seed cero
wait_for "MainActivity" || true
sleep 3
adb shell input tap 530 2228 || true
sleep 3
adb shell input swipe 540 1800 540 900 300 || true
sleep 2
shot 30s-avance-semana-guion
adb shell date 121518002026.00 || adb shell "su 0 date 121518002026.00" || true
# La azotea con el personaje regando: es la unica accion que tiene macetas que regar desde hoy,
# y la captura sirve para ver si la regadera cae sobre la tierra o al piso.
adb shell am force-stop $PKG >/dev/null 2>&1 || true
sleep 1
startapp -n $PKG/.ui.MainActivity --es seed dia1 --es hora 10:40 --es forma D
wait_for "MainActivity" || true
sleep 4
shot 30o-azotea-regando
# CUATRO LUGARES A CUATRO HORAS, SIN PEDIR EL LUGAR: la hora y la forma del dia bastan, porque el
# lugar, la columna y la pose salen de la tabla de tramo a lugar. Si el personaje no cambia de
# lugar entre estas cuatro capturas, la tabla no esta conectada.
for caso in "30p1-cocina-1015|10:15|A" "30p2-terraza-1330|13:30|A" "30p3-laboratorio-1520|15:20|C" "30p4-biblioteca-1630|16:30|B"; do
  nombre=$(echo $caso | cut -d'|' -f1)
  hora=$(echo $caso | cut -d'|' -f2)
  forma=$(echo $caso | cut -d'|' -f3)
  adb shell am force-stop $PKG >/dev/null 2>&1 || true
  sleep 1
  startapp -n $PKG/.ui.MainActivity --es seed dia1 --es hora "$hora" --es forma "$forma"
  wait_for "MainActivity" || true
  sleep 4
  shot "$nombre"
done

# Con el plan configurado y sin una sola marca: todo en cero. A las 09:00, para que se vea
# el estado sin sesion con el boton "Marcar lo de hoy".
adb shell date 121609002026.00 || adb shell "su 0 date 121609002026.00" || true
adb shell am force-stop $PKG >/dev/null 2>&1 || true
sleep 1
startapp -n $PKG/.ui.MainActivity --es seed sinplan --ez configurar true
wait_for "MainActivity" || true
sleep 4
shot 31-sin-marcas

# Domingo: sin nada agendado, sin boton de acento y con una sola fila en Tu dia.
adb shell date 122012002026.00 || adb shell "su 0 date 122012002026.00" || true
adb shell am force-stop $PKG >/dev/null 2>&1 || true
sleep 2
startapp -n $PKG/.ui.MainActivity
wait_for "MainActivity" || true
sleep 3
shot 32-domingo
# La manija queda justo arriba del dock (~1996 en 1080x2400): un toque abre la hoja.
adb shell input tap 540 1996 || true
sleep 3
shot 32b-domingo-hoy

# Dia de semana a las 09:00: libre hasta las 10:30, sin sesion corriendo.
adb shell date 121609002026.00 || adb shell "su 0 date 121609002026.00" || true
adb shell am force-stop $PKG >/dev/null 2>&1 || true
sleep 2
startapp -n $PKG/.ui.MainActivity
wait_for "MainActivity" || true
sleep 3
shot 33-libre

# El dia del examen.
adb shell date 011509002027.00 || adb shell "su 0 date 011509002027.00" || true
adb shell am force-stop $PKG >/dev/null 2>&1 || true
sleep 2
startapp -n $PKG/.ui.MainActivity
wait_for "MainActivity" || true
sleep 3
shot 34-dia-examen

# 35) Grabacion del movimiento: el arranque desde cero con su sonido, y una marca de item
# con el retorno de 180 ms del deshacer. Sin recortar ni acelerar.
adb shell settings put global window_animation_scale 1 || true
adb shell settings put global transition_animation_scale 1 || true
adb shell settings put global animator_duration_scale 1 || true
adb shell date 121515002026.00 || adb shell "su 0 date 121515002026.00" || true
adb shell am force-stop $PKG >/dev/null 2>&1 || true
sleep 2
adb shell input keyevent KEYCODE_HOME || true
sleep 1
# 36) Verificacion de lo que el disenador dejo pendiente: Avance en cero y los ramos sin
# ayudantias.
adb shell am force-stop $PKG >/dev/null 2>&1 || true
  activar_accesibilidad
sleep 2
startapp -n $PKG/.ui.MainActivity --es seed cero --es tab avance
wait_for "MainActivity" || true
sleep 4
shot 36-avance-cero
for id in intl_fin supply_chain dyn_global global_bus_env marketing_1 corp_fin; do
  adb shell am force-stop $PKG >/dev/null 2>&1 || true
    activar_accesibilidad
  sleep 2
  startapp -n $PKG/.ui.MainActivity --es seed cero >/dev/null 2>&1 || true
  wait_for "MainActivity" || true
  sleep 2
  adb shell am start -n $PKG/.ui.CourseActivity --es courseId $id >/dev/null 2>&1 || true
  wait_for "CourseActivity" || true
  sleep 3
  shot "36-curso-$id"
done
# La ficha de un ramo sin ayudantias y de uno con, para comparar.
for id in intl_fin corp_fin; do
  adb shell am force-stop $PKG >/dev/null 2>&1 || true
    activar_accesibilidad
  sleep 2
  startapp -n $PKG/.ui.MainActivity --es seed cero --es curso $id --ez ficha true
  wait_for "MainActivity" || true
  sleep 4
  shot "36-ficha-$id"
done

# Dos grabaciones cortas en vez de una larga: el emulador tira cuadros cuando la pantalla queda
# quieta, y una toma de cuarenta segundos se queda con huecos de diez. Cortas y chicas, el
# codificador alcanza.
adb shell screenrecord --time-limit 40 --bit-rate 2500000 --size 360x800 /sdcard/movimiento.mp4 &
REC=$!
sleep 2
startapp -n $PKG/.ui.MainActivity --ez launch true --es seed hoy
wait_for "MainActivity" || true
sleep 10
# La marca: en Curso se toca un cuadro marcado y sale la franja de deshacer.
adb shell am start -n $PKG/.ui.CourseActivity --es courseId corp_fin >/dev/null 2>&1 || true
sleep 5
adb shell input tap 179 996 >/dev/null 2>&1 || true
# Deshacer se toca enseguida: la franja se vence a los cuatro segundos y sacar la captura tarda
# mas que eso, asi que primero se toca y despues se fotografia el resultado.
sleep 1
adb shell input tap 876 2088 >/dev/null 2>&1 || true
sleep 3
shot 35-despues-de-deshacer
wait $REC || true
adb pull /sdcard/movimiento.mp4 shots/movimiento.mp4 || true

# El arranque solo, en una toma aparte y mas chica todavia: es el unico tramo donde hacen falta
# cuadros seguidos, porque la secuencia dura 1180 ms.
adb shell am force-stop $PKG >/dev/null 2>&1 || true
sleep 1
adb shell screenrecord --time-limit 8 --bit-rate 1500000 --size 270x600 /sdcard/arranque.mp4 &
REC2=$!
sleep 1
startapp -n $PKG/.ui.MainActivity --ez launch true --es seed hoy
wait $REC2 || true
adb pull /sdcard/arranque.mp4 shots/arranque.mp4 || true
# La portada se mide por dentro: el video del emulador graba a menos de 6 cuadros por segundo.
echo "PRUEBA portada:"
adb logcat -d -s EstudioFocus:D | grep -E "portada:|actividad: onCreate" | tail -20 || true

if command -v ffmpeg >/dev/null 2>&1; then
  # Sin forzar 30 cuadros por segundo: forzarlos duplicaba cuadros iguales y hacia parecer
  # congelada una animacion que si corrio. Se respeta el tiempo real de cada cuadro.
  for v in movimiento arranque; do
    if [ -f "shots/$v.mp4" ]; then
      ffmpeg -y -v error -i "shots/$v.mp4" -c:v libx264 -pix_fmt yuv420p -crf 20 "shots/${v}30.mp4" \
        && mv "shots/${v}30.mp4" "shots/$v.mp4" || true
    fi
  done
fi
for v in movimiento arranque; do
  ffprobe -v error -show_entries stream=width,height,avg_frame_rate,nb_frames -show_entries format=duration \
    -of default=nw=1 "shots/$v.mp4" || true
done

# Capturas en blanco o incompletas: mejor saberlo antes de mandarlas.
MIN=20000
FALLAS=0
for f in shots/*.png; do
  size=$(stat -c %s "$f")
  if [ "$size" -lt "$MIN" ]; then
    echo "CAPTURA EN BLANCO O INCOMPLETA: $f ($size bytes)"
    FALLAS=$((FALLAS + 1))
  fi
done
if [ "$FALLAS" -gt 0 ]; then
  echo "Hay $FALLAS capturas malas"
fi
echo "Fin de las capturas"
