# Übergabe: Ultimatum 3.3 – neue Kategorie „Pantomime“ (24.12.2026)

Gebaut in einer Cloud-Sitzung aus der APK 3.2, weil der Quellcode auf dem PC nicht erreichbar war.
`Ultimatum-3.3.apk` ist deshalb mit einem fremden Testschlüssel signiert.

## A) Schnell: APK als Update installierbar machen (Daten auf dem Handy bleiben)
Mit dem `debug.keystore` neu signieren, mit dem die 3.2 auf dem Handy signiert ist
(Zertifikat SHA-256 beginnt mit `b39413d0754e5aea`):

    apksigner sign --ks debug.keystore --ks-key-alias androiddebugkey --ks-pass pass:android Ultimatum-3.3.apk
    adb install -r Ultimatum-3.3.apk

Alias und Passwort sind die Android-Standardwerte; falls sie nicht passen, in `build.ps1` nachsehen.

## B) In den Quellcode übernehmen (sonst fehlt Pantomime beim nächsten Build)
1. `Pantomime.java` zu den anderen Klassen legen.
2. `assets/cards_*.txt` und `assets/strings_*.txt` ersetzen (Stand 3.2 plus Pantomime; vorher per Diff prüfen).
3. `Deck.java`
   - `TYPES` am Ende um `"M"` ergänzen, `COLORS` um `0xFFE879F9`.
   - `load()`: vor `addMissingDefaultsOfType("I")` zusätzlich `addMissingDefaultsOfType("M")`.
   - `addMissingDefaultsOfType`: Texte nur mit Karten derselben Art vergleichen
     (sonst fehlen Begriffe, die es schon bei Imposter gibt).
4. `MainActivity.java`
   - `modes` auf 10 Einträge, `MODE_NAMES` + "Pantomime", `MODE_ICONS` + "🤐".
   - `anyPersonal()`: zusätzlich `modes[9]`.
   - `personalTurn()`: ganz am Anfang `if (Pantomime.tryStart(this)) return;`
   - `showSetup()`: ganz am Anfang `Pantomime.reset(this);`
   - Von Pantomime benutzte Felder und Konstanten nicht mehr `private`.
   - `Pantomime.java` ruft Methoden als `MainActivity.p$name(a, …)` auf. Das waren Brücken für den APK-Umbau.
     Im Quellcode durch `a.name(…)` ersetzen und die Methoden nicht mehr `private` machen.
5. Version 3.3, versionCode 7 (Manifest, `build.ps1`, `build-playstore.ps1`).

## Getestet
Robolectric (Android 14): 30 Runden, Update von 3.2-Karten, alle 9 Sprachen, Abbruch beim Aufdecken.
Nicht getestet: echtes Handy, Online-Spiel, Moderator-Stimme.
