#!/bin/bash
# Rulează testele pe emulator și adună capturile de ecran.
mkdir -p capturi
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb logcat -c
adb shell am instrument -w ro.sensoriulian.ocrro.test/androidx.test.runner.AndroidJUnitRunner | tee capturi/teste.txt
adb logcat -d -v raw -s PROBA:I | tee capturi/citiri.txt
adb logcat -d -s OCR:E AndroidRuntime:E | tail -80
for n in document arhiva; do adb pull /sdcard/Download/$n.png capturi/; done
# Capturile micșorate intră și în jurnal, ca să poată fi văzute de acolo.
sudo apt-get install -y -qq imagemagick >/dev/null 2>&1
for n in document arhiva; do echo "CAPTURA $n"; convert capturi/$n.png -resize 540x -quality 70 jpg:- | base64 -w 4000; echo "SFARSIT"; done
grep -q '^OK (' capturi/teste.txt
