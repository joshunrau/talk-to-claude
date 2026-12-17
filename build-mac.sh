#!/usr/bin/env bash
# Builds the app on a Mac with the Android SDK that Android Studio installs. With --install it also puts it on the
# phone that's plugged in. Not tried on a Mac yet.
set -euo pipefail
cd "$(dirname "$0")"
SDK="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
export JAVA_HOME="${JAVA_HOME:-/Applications/Android Studio.app/Contents/jbr/Contents/Home}"
export PATH="$JAVA_HOME/bin:$SDK/platform-tools:$PATH"
BT="$(ls -d "$SDK"/build-tools/* | sort -V | tail -1)"
PLATFORM="$(ls -d "$SDK"/platforms/android-* | sort -V | tail -1)/android.jar"
rm -rf out && mkdir -p out/gen out/classes
"$BT/aapt2" compile --dir res -o out/res.zip
"$BT/aapt2" link -o out/base.apk -I "$PLATFORM" --manifest AndroidManifest.xml --java out/gen out/res.zip
find src out/gen -name '*.java' -print0 | xargs -0 javac -nowarn -source 11 -target 11 -classpath "$PLATFORM" -d out/classes
find out/classes -name '*.class' -print0 | xargs -0 "$BT/d8" --release --min-api 29 --lib "$PLATFORM" --output out
(cd out && zip -q base.apk classes.dex)
"$BT/zipalign" -f -p 4 out/base.apk out/aligned.apk
KEY="${KEY:-signing.p12}"; PASS="${PASS:-cartalk}"
# Your own key, made on the first build. Back it up: Android only installs an update signed with the same key.
[ -f "$KEY" ] || keytool -genkeypair -keystore "$KEY" -storetype PKCS12 -storepass "$PASS" -alias cartalk -keyalg RSA -keysize 3072 -validity 10950 -dname "CN=Talk to Claude"
"$BT/apksigner" sign --ks "$KEY" --ks-pass "pass:$PASS" --out out/talk-to-claude.apk out/aligned.apk
ls -l out/talk-to-claude.apk
if [ "${1:-}" = "--install" ]; then adb install -r out/talk-to-claude.apk; fi
