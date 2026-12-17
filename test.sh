#!/usr/bin/env bash
# Runs the app's real control code against a simulated phone. Needs only a JDK. LOUD=1 prints the app's own log.
set -euo pipefail; cd "$(dirname "$0")"; unset JAVA_TOOL_OPTIONS _JAVA_OPTIONS || true
rm -rf out/test; mkdir -p out/test
javac -nowarn -d out/test $(find test -name '*.java') src/personal/cartalk/core/*.java src/personal/cartalk/Talk.java
java ${LOUD:+-Dloud=true} -cp out/test personal.cartalk.Drive
