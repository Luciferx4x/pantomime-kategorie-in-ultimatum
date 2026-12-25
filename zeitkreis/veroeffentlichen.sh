#!/bin/sh
# Baut die APK und legt alles für den Update-Server in ./veroeffentlichen ab.
# Vorher in app/build.gradle versionCode um 1 und versionName erhöhen.
set -e
cd "$(dirname "$0")"
[ -f keystore.properties ] || { echo "keystore.properties und zeitkreis.jks fehlen. Ohne sie lässt sich kein Update bauen."; exit 1; }
if [ -x ./gradlew ]; then ./gradlew :app:assembleRelease "$@"; else gradle :app:assembleRelease "$@"; fi
CODE=$(sed -n 's/.*versionCode \([0-9]*\).*/\1/p' app/build.gradle); NAME=$(sed -n "s/.*versionName '\([^']*\)'.*/\1/p" app/build.gradle)
rm -rf veroeffentlichen; mkdir -p veroeffentlichen
APK="Zeitkreis-$NAME.apk"
cp app/build/outputs/apk/release/app-release.apk "veroeffentlichen/$APK"
SHA=$(sha256sum "veroeffentlichen/$APK" | cut -d' ' -f1)
printf '{"versionCode":%s,"versionName":"%s","url":"%s","sha256":"%s","notes":"%s"}\n' "$CODE" "$NAME" "$APK" "$SHA" "${NOTES:-}" > veroeffentlichen/version.json
cat veroeffentlichen/version.json
