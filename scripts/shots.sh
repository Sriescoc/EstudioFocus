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

# Hora y zona dentro del bloque de la tarde (lunes 14 de diciembre, 17:00 = sesion 2 de 2).
adb root || true
sleep 3
adb shell cmd alarm set-timezone America/Santiago || true
adb shell setprop persist.sys.timezone America/Santiago || true
sleep 1
adb shell date 12141700.00 || adb shell "su 0 date 12141700.00" || true
adb shell date

# La misma cuenta que hace la app: dias corridos, domingos y feriados.
python3 - <<'EOF'
import datetime
exam = datetime.date(2027, 1, 15)
today = datetime.date(2026, 12, 14)
feriados = {datetime.date(2026, 12, 25), datetime.date(2026, 12, 31), datetime.date(2027, 1, 1)}
d = today + datetime.timedelta(days=1)
corridos = domingos = feriados_n = estudio = 0
while d <= exam:
    corridos += 1
    if d.weekday() == 6:
        domingos += 1
    elif d in feriados:
        feriados_n += 1
    else:
        estudio += 1
    d += datetime.timedelta(days=1)
print(f"CUENTA: corridos={corridos} domingos={domingos} feriados={feriados_n} dias_de_estudio={estudio}")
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
if [ "$HORA" != "17" ]; then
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

# 8) Despues del bloque (18:15) para ver el texto en castellano simple.
adb shell date 12141815.00 || adb shell "su 0 date 12141815.00" || true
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
feriados = {datetime.date(2026, 12, 25), datetime.date(2026, 12, 31), datetime.date(2027, 1, 1)}
def estudio(d): return d.weekday() != 6 and d not in feriados
# el plan parte seis dias de estudio atras
inicio = today
n = 0
while n < 6:
    inicio -= datetime.timedelta(days=1)
    if estudio(inicio): n += 1
pasados = sum(1 for i in range((today - inicio).days) if estudio(inicio + datetime.timedelta(days=i)))
quedan = sum(1 for i in range(1, (exam - today).days + 1) if estudio(today + datetime.timedelta(days=i)))
total_dias = pasados + quedan + (1 if estudio(today) else 0)
items = 172
esperado = round(items * pasados / total_dias)
print(f"RITMO: inicio={inicio} pasados={pasados} quedan={quedan} dias_totales={total_dias} plan_por_dia={items/total_dias:.2f} esperado={esperado}")
for nombre, hechos in (("atrasado", 8), ("aldia", 28), ("adelantado", 70)):
    faltan = items - hechos
    print(f"  {nombre}: hechos={hechos} ratio={hechos/esperado:.2f} mañana={-(-faltan//quedan)} hoy={-(-faltan//(quedan+1))}")
EOF

for caso in atrasado aldia adelantado; do
  adb shell am force-stop $PKG >/dev/null 2>&1 || true
  sleep 2
  startapp -n $PKG/.ui.MainActivity --es seed "$caso"
  wait_for "MainActivity" || true
  shot "1x-ritmo-$caso"
done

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
