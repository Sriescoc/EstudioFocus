#!/usr/bin/env bash
# Capturas reales de la app v3 corriendo en un emulador de telefono (1080x2400).
# Ademas de las pantallas de la app, prueba el bloqueo en el camino que fallaba:
# abrir una app bloqueada, volver a la pantalla de inicio y abrirla otra vez desde la barra.
set -euxo pipefail

APK=apk/app-release.apk
PKG=com.estudio.focus
SVC="$PKG/$PKG.service.BlockerService"
mkdir -p shots

adb shell settings put global window_animation_scale 0 || true
adb shell settings put global transition_animation_scale 0 || true
adb shell settings put global animator_duration_scale 0 || true
adb shell svc power stayon true || true
adb shell settings put system screen_off_timeout 1800000 || true

adb install -r "$APK"

# Hora y zona dentro de un tramo de estudio (lunes 14 de diciembre, 12:15).
adb root || true
sleep 3
adb shell cmd alarm set-timezone America/Santiago || true
adb shell setprop persist.sys.timezone America/Santiago || true
sleep 1
adb shell date 12141215.00 || adb shell "su 0 date 12141215.00" || true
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

wake() {
  adb shell input keyevent KEYCODE_WAKEUP >/dev/null 2>&1 || true
  adb shell wm dismiss-keyguard >/dev/null 2>&1 || true
}

shot() {
  name=$1
  adb exec-out screencap -p > "shots/$name.png"
  echo "== captura $name ($(stat -c %s "shots/$name.png") bytes)"
}

focus() {
  adb shell dumpsys window 2>/dev/null | grep -E 'mCurrentFocus|mFocusedApp' | head -2 || true
}

wake

# Si la hora no quedo dentro del tramo, se fuerza el bloqueo por 30 minutos.
EXTRA=""
HORA=$(adb shell date +%H 2>/dev/null | tr -d '\r')
if [ "$HORA" != "12" ]; then
  echo "AVISO: la hora del emulador es $HORA, uso bloqueo de prueba"
  EXTRA="--ez testlock true"
fi

# 1) Pantalla de hoy, con el horario real (sesion de la manana).
adb shell am start -n $PKG/.ui.MainActivity >/dev/null 2>&1
sleep 6
wake
shot 01-hoy
focus

# 2) Abrir una app que no esta permitida (Ajustes): debe aparecer la pantalla de estudio.
adb shell am start -a android.settings.SETTINGS >/dev/null 2>&1 || true
sleep 6
wake
shot 02-bloqueo-ajustes
focus

# 3) EL BUG QUE REPORTÓ: volver al inicio y abrir la misma app otra vez desde la barra.
adb shell input keyevent KEYCODE_HOME >/dev/null 2>&1 || true
sleep 4
adb shell am start -a android.settings.SETTINGS >/dev/null 2>&1 || true
sleep 6
wake
shot 03-bloqueo-reentrada
focus

# 4) La pantalla de inicio tambien queda bloqueada durante la sesion.
adb shell input keyevent KEYCODE_HOME >/dev/null 2>&1 || true
sleep 5
wake
shot 04-bloqueo-inicio
focus

# 5) Otra app distinta a la del primer bloqueo.
adb shell monkey -p com.android.chrome -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1 || \
  adb shell am start -a android.intent.action.VIEW -d https://example.com >/dev/null 2>&1 || true
sleep 8
wake
shot 05-bloqueo-chrome
focus

# 6) Pantallas de la app.
if [ -n "$EXTRA" ]; then
  adb shell am start -n $PKG/.ui.MainActivity $EXTRA >/dev/null 2>&1
else
  adb shell am start -n $PKG/.ui.MainActivity --ez testlock true >/dev/null 2>&1
fi
sleep 5
wake
shot 01-hoy

adb shell am start -n $PKG/.ui.MainActivity --es tab avance >/dev/null 2>&1
sleep 5
wake
shot 06-avance

adb shell am start -n $PKG/.ui.MainActivity --es tab bloqueo >/dev/null 2>&1
sleep 5
wake
shot 07-bloqueo-ajustes-app

# Marcar clases y ayudantias de verdad, tocando las casillas en pantalla.
adb shell am start -n $PKG/.ui.CourseActivity --es courseId corp_fin >/dev/null 2>&1
sleep 6
wake
for xy in "116 1083" "290 1083" "463 1083" "116 1226" "290 1751"; do
  adb shell input tap $xy >/dev/null 2>&1 || true
  sleep 1
done
sleep 1
shot 08-ramo
focus

adb shell am start -n $PKG/.ui.MainActivity --ez lock true >/dev/null 2>&1
sleep 6
wake
shot 09-pantalla-bloqueo

ls -la shots

# Ninguna captura puede salir en blanco.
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
  exit 1
fi
echo "Todas las capturas tienen contenido"
