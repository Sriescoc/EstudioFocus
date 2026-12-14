#!/usr/bin/env bash
# Capturas reales de la app corriendo en un emulador de telefono (1080x2400).
set -x

APK=apk/app-release.apk
PKG=com.estudio.focus
mkdir -p shots

adb shell settings put global window_animation_scale 0 || true
adb shell settings put global transition_animation_scale 0 || true
adb shell settings put global animator_duration_scale 0 || true

adb install -r "$APK"

# Hora y zona horaria dentro de un tramo de estudio, para que la captura muestre
# una sesion real y no "fuera de horario".
adb root || true
sleep 3
adb shell cmd alarm set-timezone America/Santiago || true
adb shell setprop persist.sys.timezone America/Santiago || true
sleep 1
adb shell date 12141215.00 || adb shell "su 0 date 12141215.00" || true
adb shell date
adb shell getprop persist.sys.timezone

adb shell cmd notification allow_listener $PKG/$PKG.service.MediaListener || true
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS || true

# Marcar clases y ayudantias de verdad, tocando las casillas en pantalla.
adb shell am start -n $PKG/.ui.CourseActivity --es courseId corp_fin >/dev/null 2>&1
sleep 6
for xy in "116 1083" "290 1083" "463 1083" "116 1226" "290 1751"; do
  adb shell input tap $xy
  sleep 1
done
sleep 1
adb exec-out screencap -p > shots/03-ramo.png
adb shell am force-stop $PKG
sleep 1

shot() {
  name=$1
  shift
  adb shell am start -n "$@" >/dev/null 2>&1
  sleep 4
  adb exec-out screencap -p > "shots/$name.png"
  adb shell am force-stop $PKG
  sleep 1
}

shot 01-hoy $PKG/.ui.MainActivity --es tab hoy
shot 02-avance $PKG/.ui.MainActivity --es tab avance
shot 04-bloqueo $PKG/.ui.MainActivity --es tab bloqueo
shot 05-pantalla-bloqueo $PKG/.ui.MainActivity --ez lock true

ls -la shots
