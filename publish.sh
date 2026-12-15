#!/bin/bash
# Publish a fully green CI build (unit tests + emulator test) to the Keel app store. Usage: publish.sh [RUN_ID]
set -euo pipefail
cd "$(dirname "$0")"
REPO=Ari-Zerner/following-only
R=${1:-$(gh run list -R $REPO -L 1 --status success --json databaseId -q '.[0].databaseId')}
[ "$(gh run view "$R" -R $REPO --json conclusion -q .conclusion)" = success ] || { echo "refusing: run $R isn't green" >&2; exit 1; }
APK=$(./sign.sh "$R" | tail -1); N=$(gh run view "$R" -R $REPO --json number -q .number)
J=$(mktemp); trap 'rm -f "$J"' EXIT; F=$(dirname "$APK")/FollowingOnly-0.1.$N.apk; cp "$APK" "$F"
printf '{"versionCode": %s, "versionName": "0.1.%s", "url": "https://download.arizerner.com/following-only/android/FollowingOnly-0.1.%s.apk"}\n' "$N" "$N" "$N" > "$J"
app-download publish following-only --apk "$F" --latest "$J" --from "${FROM:-scratch-x-foryou-block}"
