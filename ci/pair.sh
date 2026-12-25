#!/bin/bash
mkdir -p shots; SDK=$ANDROID_HOME; AM=$(ls $SDK/cmdline-tools/*/bin/avdmanager | tail -1)
echo no | $AM create avd --force -n two -k "system-images;android-34;google_apis;x86_64" -d pixel_7 > shots/pair.txt 2>&1
nohup $SDK/emulator/emulator -avd two -port 5556 -no-window -gpu swiftshader_indirect -noaudio -no-boot-anim -no-snapshot -memory 2560 > two.log 2>&1 &
timeout 420 adb -s emulator-5556 wait-for-device shell 'while [ -z "$(getprop sys.boot_completed)" ]; do sleep 2; done' || { echo "second emulator did not boot" >> shots/pair.txt; tail -20 two.log >> shots/pair.txt; }
sleep 15; python3 ci/pair.py >> shots/pair.txt 2>&1; cat shots/pair.txt
