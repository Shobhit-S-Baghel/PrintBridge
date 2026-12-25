#!/usr/bin/env bash
# Build with Android SDK 35, Android build tools 35.0.0, Java 17+ and ECJ 3.38.
set -euo pipefail
cd "$(dirname "$0")"
: "${PLATFORM:=$ANDROID_HOME/platforms/android-35/android.jar}"
: "${BT:=$ANDROID_HOME/build-tools/35.0.0}"
: "${ECJ:?Specify the path to org.eclipse.jdt ecj 3.38.0 jar}"
: "${STORE:?Specify the path to your own PKCS12 keystore}"
: "${STORE_PASS:?Set STORE_PASS for your private signing key}"
mkdir -p build; rm -rf build/classes build/gen build/dex
mkdir build/classes build/gen build/dex
rm -rf build/assets
python3 bundle.py
assets=build/assets
"$BT/aapt2" compile --dir res -o build/res.zip
"$BT/aapt2" link --manifest AndroidManifest.xml -I "$PLATFORM" -A "$assets" --java build/gen -o build/base.apk build/res.zip
java -jar "$ECJ" -proc:none -nowarn -encoding UTF-8 -1.8 -cp "$PLATFORM" -d build/classes $(find src build/gen -name '*.java')
java -cp "$BT/lib/d8.jar" com.android.tools.r8.D8 --min-api 26 --release --lib "$PLATFORM" --output build/dex $(find build/classes -name '*.class')
(cd build/dex && zip -q -X ../base.apk classes.dex)
"$BT/zipalign" -p -f 4 build/base.apk build/aligned.apk
java -jar "$BT/lib/apksigner.jar" sign --ks "$STORE" --ks-pass env:STORE_PASS --ks-key-alias printbridge --out build/PrintBridge.apk build/aligned.apk
java -jar "$BT/lib/apksigner.jar" verify --verbose --print-certs build/PrintBridge.apk
