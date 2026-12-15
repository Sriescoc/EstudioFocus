#!/usr/bin/env bash
# Capturas reales de la app v3 corriendo en un emulador de telefono.
# Ademas de las pantallas de la app, prueba el bloqueo en el camino que fallaba:
# abrir una app bloqueada, volver a la pantalla de inicio y abrirla otra vez.
set -uxo pipefail

APK=apk/app-release.apk
PKG=com.estudio.focus
SVC="$PKG/$PKG.service.BlockerService"
mkdir -p shots

adb shell settings put global window_animation_scale 0 || true
adb shell settings put global transition_animation_scale 0 || true
adb shell settings put global animator_duration_scale 0 || true
adb shell svc power stayon true || true
adb shell settings put system screen_off_timeout 1800000 || true
# El emulador de CI es lento: los avisos de "no responde" tapan las capturas.
adb shell settings put global hide_error_dialogs 1 || true

adb install -r "$APK"

# Hora y zona dentro de la ultima sesion (lunes 14 de diciembre, 18:00 = sesion 6 de 6).
adb root || true
sleep 3
adb shell cmd alarm set-timezone America/Santiago || true
adb shell setprop persist.sys.timezone America/Santiago || true
sleep 1
adb shell date 121418002026.00 || adb shell "su 0 date 121418002026.00" || true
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
startapp -n $PKG/.ui.MainActivity
wait_for "$PKG" || true
shot 01-hoy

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
for xy in "116 1083" "290 1083" "463 1083" "116 1226" "290 1751"; do
  adb shell input tap $xy >/dev/null 2>&1 || true
  sleep 1
done
sleep 1
shot 09-ramo

# El intent de am start se entrega a la actividad que este arriba (CourseActivity lo ignora),
# asi que cerramos la app para que cada captura arranque con su estado.
adb shell am force-stop $PKG >/dev/null 2>&1 || true
sleep 2
startapp -n $PKG/.ui.MainActivity --ez lock true
wait_for "LockActivity" || true
shot 10-pantalla-bloqueo

# 8) Despues del bloque (18:45) para ver el texto en castellano simple.
adb shell date 121418452026.00 || adb shell "su 0 date 121418452026.00" || true
adb shell date
adb shell am force-stop $PKG >/dev/null 2>&1 || true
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
  sleep 2
  startapp -n $PKG/.ui.MainActivity --es seed "$caso"
  wait_for "MainActivity" || true
  shot "1x-ritmo-$caso"
done

# 12) El personaje en el reloj: un clip real corriendo en sesion y otro en descanso.
adb shell date 121418002026.00 || adb shell "su 0 date 121418002026.00" || true
adb shell am force-stop $PKG >/dev/null 2>&1 || true
sleep 2
startapp -n $PKG/.ui.MainActivity
wait_for "MainActivity" || true
sleep 5
shot 12-personaje-sesion
sleep 2
shot 12b-personaje-sesion-dos

adb shell date 121411222026.00 || adb shell "su 0 date 121411222026.00" || true
adb shell am force-stop $PKG >/dev/null 2>&1 || true
sleep 2
startapp -n $PKG/.ui.MainActivity
wait_for "MainActivity" || true
sleep 5
shot 13-personaje-descanso
sleep 2
shot 13b-personaje-descanso-dos

# 14) El caso que reporto: dia 1 del plan con 10 items marcados (dos sin fecha, de una version
# anterior). "Hoy llevas" y "En total" tienen que decir lo mismo.
adb shell date 121418002026.00 || adb shell "su 0 date 121418002026.00" || true
adb shell am force-stop $PKG >/dev/null 2>&1 || true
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
sleep 2
startapp -n $PKG/.ui.MainActivity --es seed dia1 --es tab avance
wait_for "MainActivity" || true
sleep 3
shot 14d-avance-dia1
adb shell am force-stop $PKG >/dev/null 2>&1 || true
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
sleep 2
startapp -n $PKG/.ui.MainActivity --es seed dia1 --es tab avance
wait_for "MainActivity" || true
sleep 3
shot 16-avance-dic15
adb shell am force-stop $PKG >/dev/null 2>&1 || true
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
sleep 2
startapp -n $PKG/.ui.MainActivity --es seed dia1 --es tab avance
wait_for "MainActivity" || true
sleep 3
shot 16b-avance-ene2

# 17) Grabacion de la hoja, el cambio de pestana, el boton y el anillo.
#     El emulador corre con las animaciones apagadas para las capturas: aca se prenden.
adb shell settings put global window_animation_scale 1 || true
adb shell settings put global transition_animation_scale 1 || true
adb shell settings put global animator_duration_scale 1 || true
adb shell am force-stop com.android.chrome >/dev/null 2>&1 || true
adb shell am force-stop $PKG >/dev/null 2>&1 || true
adb shell date 121418002026.00 || adb shell "su 0 date 121418002026.00" || true
sleep 2
startapp -n $PKG/.ui.MainActivity --es seed dia1
wait_for "MainActivity" || true
sleep 4
adb shell screenrecord --time-limit 26 --bit-rate 8000000 /sdcard/demo.mp4 &
REC=$!
sleep 2
# Abre la hoja de abajo.
adb shell input swipe 540 2100 540 1000 320 || true
sleep 3
# La cierra.
adb shell input swipe 540 1000 540 2100 320 || true
sleep 2
# Cambia de pestana: el indicador se desliza.
adb shell input tap 540 2228 || true
sleep 3
adb shell input tap 192 2228 || true
sleep 2
# Pulsa el boton grande.
adb shell input tap 540 1840 || true
sleep 4
wait $REC || true
adb pull /sdcard/demo.mp4 shots/demo.mp4 || true
ls -l shots/demo.mp4 || true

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
startapp -n $PKG/.ui.MainActivity
wait_for "$PKG" || true
shot 01-hoy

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
for xy in "116 1083" "290 1083" "463 1083" "116 1226" "290 1751"; do
  adb shell input tap $xy >/dev/null 2>&1 || true
  sleep 1
done
sleep 1
shot 09-ramo

# El intent de am start se entrega a la actividad que este arriba (CourseActivity lo ignora),
# asi que cerramos la app para que cada captura arranque con su estado.
adb shell am force-stop $PKG >/dev/null 2>&1 || true
sleep 2
startapp -n $PKG/.ui.MainActivity --ez lock true
wait_for "LockActivity" || true
shot 10-pantalla-bloqueo

# 8) Despues del bloque (18:45) para ver el texto en castellano simple.
adb shell date 121418452026.00 || adb shell "su 0 date 121418452026.00" || true
adb shell date
adb shell am force-stop $PKG >/dev/null 2>&1 || true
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
  sleep 2
  startapp -n $PKG/.ui.MainActivity --es seed "$caso"
  wait_for "MainActivity" || true
  shot "1x-ritmo-$caso"
done

# 12) El personaje en el reloj: un clip real corriendo en sesion y otro en descanso.
adb shell date 121418002026.00 || adb shell "su 0 date 121418002026.00" || true
adb shell am force-stop $PKG >/dev/null 2>&1 || true
sleep 2
startapp -n $PKG/.ui.MainActivity
wait_for "MainActivity" || true
sleep 5
shot 12-personaje-sesion
sleep 2
shot 12b-personaje-sesion-dos

adb shell date 121411222026.00 || adb shell "su 0 date 121411222026.00" || true
adb shell am force-stop $PKG >/dev/null 2>&1 || true
sleep 2
startapp -n $PKG/.ui.MainActivity
wait_for "MainActivity" || true
sleep 5
shot 13-personaje-descanso
sleep 2
shot 13b-personaje-descanso-dos

# 14) El caso que reporto: dia 1 del plan con 10 items marcados (dos sin fecha, de una version
# anterior). "Hoy llevas" y "En total" tienen que decir lo mismo.
adb shell date 121418002026.00 || adb shell "su 0 date 121418002026.00" || true
adb shell am force-stop $PKG >/dev/null 2>&1 || true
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
sleep 2
startapp -n $PKG/.ui.MainActivity --es seed dia1 --es tab avance
wait_for "MainActivity" || true
sleep 3
shot 14d-avance-dia1
adb shell am force-stop $PKG >/dev/null 2>&1 || true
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
sleep 2
startapp -n $PKG/.ui.MainActivity --es seed dia1 --es tab avance
wait_for "MainActivity" || true
sleep 3
shot 16-avance-dic15
adb shell am force-stop $PKG >/dev/null 2>&1 || true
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
sleep 2
startapp -n $PKG/.ui.MainActivity --es seed dia1 --es tab avance
wait_for "MainActivity" || true
sleep 3
shot 16b-avance-ene2

# 17) Grabacion de la hoja, el cambio de pestana, el boton y el anillo.
#     El emulador corre con las animaciones apagadas para las capturas: aca se prenden.
adb shell settings put global window_animation_scale 1 || true
adb shell settings put global transition_animation_scale 1 || true
adb shell settings put global animator_duration_scale 1 || true
adb shell date 121418002026.00 || adb shell "su 0 date 121418002026.00" || true
adb shell am force-stop $PKG >/dev/null 2>&1 || true
sleep 2
adb shell screenrecord --time-limit 30 --bit-rate 6000000 /sdcard/demo.mp4 &
REC=$!
sleep 3
startapp -n $PKG/.ui.MainActivity --es seed dia1
wait_for "MainActivity" || true
sleep 2
# Abre la hoja de abajo.
adb shell input swipe 540 2260 540 1150 260 || true
sleep 3
# La cierra.
adb shell input swipe 540 1150 540 2260 260 || true
sleep 2
# Cambia de pestana: el indicador se desliza.
adb shell input tap 540 2306 || true
sleep 3
adb shell input tap 202 2306 || true
sleep 2
# Pulsa el boton grande.
adb shell input tap 540 1880 || true
sleep 4
wait $REC || true
adb pull /sdcard/demo.mp4 shots/demo.mp4 || true
ls -l shots/demo.mp4 || true

adb shell dumpsys accessibility | grep -iE "estudiofocus" | head -3 || true
adb logcat -d > logcat.txt || true
grep -iE "estudio|AndroidRuntime|FATAL|not responding" logcat.txt | tail -40 || true

ls -la shots

MIN=60000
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
