# Zeitkreis

Gemeinsamer Kalender für Android 5 und neuer. Reines Java ohne Oberflächen-Bibliotheken.

## Bauen
- Android SDK 35 und JDK 17 oder 21, dann `gradle :app:assembleRelease`
- `zeitkreis.jks` und `keystore.properties` gehören in diesen Ordner. **Ohne diesen Schlüssel nimmt kein Handy ein Update an.** Nie weitergeben, gut sichern.

## Update veröffentlichen
1. In `app/build.gradle` `versionCode` um 1 erhöhen und `versionName` anpassen
2. `NOTES="Was ist neu" ./veroeffentlichen.sh`
3. Beide Dateien aus `veroeffentlichen/` in den Zweig `updates` dieses Repositorys legen und hochladen. Ältere APKs dort dürfen bleiben.

Die App liest `version.json` aus dem Zweig `updates` (Adresse: `updateUrl` in `gradle.properties`), prüft SHA-256 und lässt Android installieren. **Zweig, Repository-Name und Sichtbarkeit nicht ändern**, sonst finden installierte Apps keine Updates mehr.

Optional: `-PtmKey=...` baut einen Ticketmaster-Schlüssel für alle ein (er lässt sich aus der APK auslesen).

## Aufbau
`Recur` Serien, `Ics` Kalenderdateien, `Store` Speicher, `Sync` Abgleich, `Device` Kalender anderer Apps, `Pics` Bilder zu Terminen, `TimeTree` inoffizieller Zugriff auf TimeTree, lesen und schreiben (Ablauf nach [TimeTree Exporter](https://github.com/eoleedi/TimeTree-Exporter), [TimeTree-MCP](https://github.com/ehs208/TimeTree-MCP) und [timetree-mcp](https://github.com/ap311036/timetree-mcp), alle MIT), `Holidays`, `Discover` (mit Kategorien) Events, `Rem` Erinnerungen, `Widgets`, `Updater`, `Quick` Schnelleingabe.

## Tests
`gradle :app:testDebugUnitTest` (Robolectric, `-Probo=` zeigt auf die android-all-Dateien). `ZK_MQTT=1` prüft den Abgleich gegen lokale MQTT-Vermittler auf den Ports 18831 und 18832, `ZK_LIVE=1` die Online-Dienste.
