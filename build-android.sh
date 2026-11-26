#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/android"
: "${VIDEO_SERVER_URL:?Set the publisher's live HTTPS origin before building}"
curl -fsS --max-time 90 "$VIDEO_SERVER_URL/healthz" >/dev/null
./gradlew assembleDebug testDebugUnitTest
printf '\nAPK: android/app/build/outputs/apk/debug/app-debug.apk\n'
