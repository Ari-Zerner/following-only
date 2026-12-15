#!/bin/bash
# Sign a CI build (default: the latest fully green one) with the Following Only key, which never leaves
# /root/.config/following-only. Prints the signed APK's path. Usage: sign.sh [RUN_ID]
set -euo pipefail
REPO=Ari-Zerner/following-only
R=${1:-$(gh run list -R $REPO -L 1 --status success --json databaseId -q '.[0].databaseId')}
OUT=/root/.cache/following-only/$R; rm -rf "$OUT"; mkdir -p -m 700 "$OUT"
gh run download "$R" -R $REPO -n unsigned -D "$OUT/in" >/dev/null
zipalign -f -p 4 "$(ls "$OUT"/in/*.apk | head -1)" "$OUT/aligned.apk"
set -a; . /root/.config/following-only/keystore.env; set +a
apksigner sign --ks /root/.config/following-only/fo.keystore --ks-key-alias following-only --ks-pass env:KEYSTORE_PASS --key-pass env:KEYSTORE_PASS \
  --out "$OUT/FollowingOnly-$R.apk" "$OUT/aligned.apk"
unset KEYSTORE_PASS
apksigner verify "$OUT/FollowingOnly-$R.apk"
echo "$OUT/FollowingOnly-$R.apk"
