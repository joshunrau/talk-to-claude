#!/usr/bin/env bash
# Runs the app's real control code against a simulated phone. Needs only a JDK. LOUD=1 prints the app's own log.
set -euo pipefail; cd "$(dirname "$0")"; unset JAVA_TOOL_OPTIONS _JAVA_OPTIONS || true
SRC=app/src/main/java/personal/cartalk
rm -rf out/test; mkdir -p out/test
javac -nowarn -d out/test $(find test -name '*.java') $SRC/core/*.java $SRC/Talk.java
java ${LOUD:+-Dloud=true} -cp out/test personal.cartalk.Drive
