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

# Zona horaria y hora fijas dentro de un tramo de estudio, para que la captura
# muestre una sesion real y no "fuera de horario".
adb root || true
sleep 2
adb shell setprop persist.sys.timezone America/Santiago || true
adb shell "su 0 date 121412152026.00" || adb shell date 121412152026.00 || true

adb shell cmd notification allow_listener $PKG/$PKG.service.MediaListener || true
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS || true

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
shot 03-ramo $PKG/.ui.CourseActivity --es courseId corp_fin
shot 04-bloqueo $PKG/.ui.MainActivity --es tab bloqueo
shot 05-pantalla-bloqueo $PKG/.ui.LockActivity --ez preview true

ls -la shots
