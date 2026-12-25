#!/usr/bin/env bash
# Run only on a test emulator. Does not install or modify printer settings.
set -euo pipefail
cd "$(dirname "$0")/.."
: "${PLATFORM:=$ANDROID_HOME/platforms/android-35/android.jar}"
: "${BT:=$ANDROID_HOME/build-tools/35.0.0}"
d=build/device
mkdir -p "$d/classes" "$d/dex"
java -jar "$ECJ" -proc:none -1.8 -cp "build/classes:$PLATFORM" -d "$d/classes" tests/DeviceCheck.java
java -cp "$BT/lib/d8.jar" com.android.tools.r8.D8 --min-api 26 --release --lib "$PLATFORM" --classpath build/classes --output "$d/dex" $(find "$d/classes" -name '*.class')
work=/data/local/tmp/printbridge-test
adb -e shell -n mkdir -p "$work"
adb -e push "$d/dex/classes.dex" "$work/check.dex"
adb -e push build/PrintBridge.apk "$work/app.apk"
adb -e shell -n "CLASSPATH=$work/check.dex:$work/app.apk app_process /system/bin org.printbridge.client.DeviceCheck $work"
adb -e pull "$work" "$d/"
