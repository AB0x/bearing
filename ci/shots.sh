#!/bin/bash
# Opens every screen on an emulator, photographs it, and fails if the app ever crashes.
mkdir -p shots; A=com.ab0x.bearing; adb install -r app-release.apk
for p in CAMERA RECORD_AUDIO ACCESS_FINE_LOCATION ACCESS_COARSE_LOCATION NEARBY_WIFI_DEVICES BLUETOOTH_SCAN BLUETOOTH_ADVERTISE BLUETOOTH_CONNECT UWB_RANGING POST_NOTIFICATIONS; do adb shell pm grant $A android.permission.$p; done
adb shell settings put global hide_error_dialogs 1; adb logcat -c
shot() { adb shell am force-stop $A; adb shell am start -W -n $A/.MainActivity --es screen "$2" ${3:+--ei demo $3} >/dev/null; sleep "${4:-5}"; adb exec-out screencap -p > "shots/$1.png"; adb shell pidof $A >/dev/null || echo "$1 died" >> shots/deaths.txt; }
low() { adb shell input swipe 500 1900 500 500 250; sleep 1; adb exec-out screencap -p > "shots/$1.png"; }
for n in yes no; do adb shell cmd uimode night $n; [ $n = yes ] && x=dark || x=light
  shot ${x}_home HOME; shot ${x}_find_early FIND 2 2; shot ${x}_find_spin FIND 14 2; shot ${x}_find_walk FIND 60 3; shot ${x}_data DATA 40 3; low ${x}_data_low; shot ${x}_pair PAIR; low ${x}_pair_low; shot ${x}_settings SETTINGS; done
shot how HOW; low how_low
adb logcat -d -b crash > shots/crash.txt; adb logcat -d | grep -E "AndroidRuntime|Bearing" | tail -100 > shots/log.txt
if [ -s shots/deaths.txt ] || grep -q "$A" shots/crash.txt; then cat shots/crash.txt; exit 1; fi
