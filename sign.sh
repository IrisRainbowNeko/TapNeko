#!/bin/bash
# Align + sign the release APK into ./TapNeko.apk.
# Needs KEYSTORE, KEY_ALIAS, KEY_PASS_FILE and BUILD_TOOLS (set them in local.build.env).
set -e
cd "$(dirname "$0")"
[ -f local.build.env ] && . ./local.build.env
: "${KEYSTORE:?set KEYSTORE}" "${KEY_ALIAS:?set KEY_ALIAS}" "${KEY_PASS_FILE:?set KEY_PASS_FILE}"
: "${BUILD_TOOLS:=${ANDROID_HOME:-$HOME/Android/Sdk}/build-tools/36.0.0}"
"$BUILD_TOOLS/zipalign" -f -p 4 app/build/outputs/apk/release/app-release-unsigned.apk /tmp/pa-aligned.apk
"$BUILD_TOOLS/apksigner" sign --ks "$KEYSTORE" --ks-key-alias "$KEY_ALIAS" --ks-pass "file:$KEY_PASS_FILE" --out TapNeko.apk /tmp/pa-aligned.apk
echo "signed: $(realpath TapNeko.apk)"
