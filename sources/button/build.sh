#!/usr/bin/env bash
# Build the Side button app -> out/button.apk (docs/SIDE_BUTTON.md). Needs the SDK tools on PATH: . setup/env.sh
set -euo pipefail
cd "$(dirname "$0")"
ANDROID_JAR="${ANDROID_JAR:-${TOTAL3_CACHE:-$HOME/.cache/total3}/sdk/platforms/android-30/android.jar}"
KEYSTORE="${TOTAL3_APP_KEYSTORE:-${XDG_CONFIG_HOME:-$HOME/.config}/total3/app-signing.keystore}"   # this machine's key, never in git
for t in aapt2 d8 zipalign apksigner javac java; do
  command -v "$t" >/dev/null || { echo "missing $t (SDK build-tools on PATH: . setup/env.sh; a JDK)"; exit 1; }
done
[ -f "$ANDROID_JAR" ] || { echo "android.jar not found: $ANDROID_JAR"; exit 1; }
[ -f "$KEYSTORE" ] || { echo "no app key at $KEYSTORE: ./kit setup creates it"; exit 1; }
rm -rf out; mkdir -p out/classes out/test
javac -encoding UTF-8 -d out/test src/com/clip/button/{PressDetector,Config}.java test/PressDetectorTest.java
java -cp out/test com.clip.button.PressDetectorTest
aapt2 compile --dir res -o out/res.zip
aapt2 link --manifest AndroidManifest.xml -I "$ANDROID_JAR" --min-sdk-version 30 --target-sdk-version 30 -o out/base.apk out/res.zip
javac -encoding UTF-8 -Xlint:-options -d out/classes -classpath "$ANDROID_JAR" --release 11 $(find src -name '*.java')
d8 --min-api 30 --lib "$ANDROID_JAR" --output out $(find out/classes -name '*.class')
python3 -c 'import zipfile; z=zipfile.ZipFile("out/base.apk","a",zipfile.ZIP_DEFLATED); z.write("out/classes.dex","classes.dex"); z.close()'
zipalign -f -p 4 out/base.apk out/aligned.apk
apksigner sign --ks "$KEYSTORE" --ks-pass pass:android --ks-key-alias debug --min-sdk-version 30 --out out/button.apk out/aligned.apk
apksigner verify --min-sdk-version 30 out/button.apk
echo "built out/button.apk ($(wc -c <out/button.apk) bytes)"
