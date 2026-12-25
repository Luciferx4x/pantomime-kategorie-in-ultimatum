# Zeitkreis

Gemeinsamer Kalender für Android 5 und neuer. Reines Java ohne Oberflächen-Bibliotheken.

## Bauen
- Android SDK 35 und JDK 17 oder 21, dann `gradle :app:assembleRelease`
- `zeitkreis.jks` und `keystore.properties` gehören in diesen Ordner. **Ohne diesen Schlüssel nimmt kein Handy ein Update an.** Nie weitergeben, gut sichern.

## Update veröffentlichen
1. In `app/build.gradle` `versionCode` um 1 erhöhen und `versionName` anpassen
2. `NOTES="Was ist neu" ./veroeffentlichen.sh`
3. `veroeffentlichen/Zeitkreis.apk` und `version.json` hochladen: bei GitHub als Anhänge eines Release, sonst in einen https-Ordner

Die App liest `version.json`, prüft SHA-256 und lässt Android installieren. Die Adresse steht als `updateUrl` in `gradle.properties` (`name/repo` = neuestes GitHub-Release). Jedes neue Release in diesem Repository muss beide Dateien enthalten und als „latest“ gelten, sonst finden die Handys kein Update mehr.

Optional: `-PtmKey=...` baut einen Ticketmaster-Schlüssel für alle ein (er lässt sich aus der APK auslesen).

## Aufbau
`Recur` Serien, `Ics` Kalenderdateien, `Store` Speicher, `Sync` Abgleich, `Device` Kalender anderer Apps, `Holidays`, `Discover` Events, `Rem` Erinnerungen, `Widgets`, `Updater`, `Quick` Schnelleingabe.

## Tests
`gradle :app:testDebugUnitTest` (Robolectric, `-Probo=` zeigt auf die android-all-Dateien). `ZK_MQTT=1` prüft den Abgleich gegen lokale MQTT-Vermittler auf den Ports 18831 und 18832, `ZK_LIVE=1` die Online-Dienste.
