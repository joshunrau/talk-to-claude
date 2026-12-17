#!/usr/bin/env bash
# Builds talk-to-claude.apk with Ubuntu 24.04's own Android tools:
#   sudo apt install default-jdk aapt apksigner zipalign dalvik-exchange android-framework-res libandroid-23-java libasm-java
set -euo pipefail
cd "$(dirname "$0")"
unset JAVA_TOOL_OPTIONS _JAVA_OPTIONS || true
KEY=${KEY:-signing.p12}; PASS=${PASS:-cartalk}
FW=/usr/share/android-framework-res/framework-res.apk
ASM=/usr/share/java/asm.jar
rm -rf out && mkdir -p out/gen out/classes out/tools
javac -d out/tools -cp $ASM tools/Stubs.java
java -cp out/tools:$ASM Stubs /usr/lib/android-sdk/platforms/android-23/android.jar out/android.jar
aapt package -f -m -J out/gen -M AndroidManifest.xml -S res -I $FW -F out/base.apk -0 arsc
javac -nowarn -source 8 -target 8 -bootclasspath out/android.jar -encoding UTF-8 -d out/classes $(find src out/gen -name '*.java') -Xlint:-options
dalvik-exchange --dex --min-sdk-version=26 --output=out/classes.dex out/classes
(cd out && aapt add base.apk classes.dex >/dev/null)
zipalign -f -p 4 out/base.apk out/aligned.apk
# Your own key, made on the first build. Back it up: Android only installs an update signed with the same key.
[ -f "$KEY" ] || keytool -genkeypair -keystore "$KEY" -storetype PKCS12 -storepass "$PASS" -alias cartalk -keyalg RSA -keysize 3072 -validity 10950 -dname "CN=Talk to Claude" 2>/dev/null
apksigner sign --ks "$KEY" --ks-pass "pass:$PASS" --v1-signing-enabled false --v2-signing-enabled true --v3-signing-enabled true --min-sdk-version 29 --out out/talk-to-claude.apk out/aligned.apk
ls -l out/talk-to-claude.apk
