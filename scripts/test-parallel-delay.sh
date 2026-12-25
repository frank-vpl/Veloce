#!/usr/bin/env bash
# Run the concurrency/cancellation smoke tests with only JDK 17 installed.
set -euo pipefail
cd "$(dirname "$0")/.."
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
base="com/pira/veloce"
if command -v javac >/dev/null 2>&1; then
    compiler=(javac)
else
    compiler=(java -m jdk.compiler/com.sun.tools.javac.Main)
fi
"${compiler[@]}" -d "$tmp" "app/src/main/java/$base/ParallelDelayRunner.java" \
    "app/src/test/java/$base/ParallelDelayRunnerCheck.java"
java -cp "$tmp" com.pira.veloce.ParallelDelayRunnerCheck
