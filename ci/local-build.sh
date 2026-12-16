#!/bin/bash
# Build and unit-test on the box itself, under a memory cap (~3 min). Tools live in /root/.cache/android-build (not backed up).
# Usage: VERSION_CODE=N ci/local-build.sh   -> app/build/outputs/apk/release/app-release-unsigned.apk
set -euo pipefail
cd "$(dirname "$0")/.."; B=/root/.cache/android-build
exec systemd-run --scope -q -p MemoryMax=1400M -p MemorySwapMax=600M --nice=10 env JAVA_HOME=$B/jdk17 ANDROID_HOME=$B/sdk \
  VERSION_CODE="$VERSION_CODE" VERSION_NAME="0.1.$VERSION_CODE" GRADLE_USER_HOME=$B/gradle-home \
  $B/gradle-8.10.2/bin/gradle --no-daemon -q -Dorg.gradle.java.home=$B/jdk17 -Dorg.gradle.jvmargs=-Xmx700m \
  -Pkotlin.compiler.execution.strategy=in-process :app:testDebugUnitTest :app:assembleRelease
