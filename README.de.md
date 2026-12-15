# Velum

🇬🇧 [English version](README.md)

![Velum – Startseite mit einer Erinnerung von vor drei Jahren](screenshots/01-start.jpg)

**Velum** (lateinisch für „Leinwand“) zeigt die Fotos von deinem eigenen [Immich](https://immich.app)-Server auf dem Fernseher. Eine Android-TV-App, gemacht für die Fernbedienung: Erinnerungen auf der Startseite, alle Fotos nach Jahr, Monat, Woche und Tag, Alben, Personen und eine Karte aller Orte.

**[▶ Vorschau im Browser ausprobieren](https://lutor-pl.github.io/Velum/)** – ein Fernseher im Browser mit gezeichneten Beispielbildern, ganz ohne Immich-Server.

## Warum Velum?

Meine Fotos liegen nicht in einer fremden Cloud, sondern auf meinem eigenen Server. Am Handy klappt das gut – aber auf dem Fernseher gab es keine schöne Möglichkeit, sie gemeinsam anzusehen. Velum schließt diese Lücke, im gleichen ruhigen Design wie der [Amoenus Launcher](https://github.com/Lutor-pl/Amoenus-Launcher-2.0).

## Funktionen

- **Erinnerungen** – die Startseite zeigt die Fotos derselben Woche aus früheren Jahren, als Diashow mit sanftem Überblenden oder Bild für Bild
- **Alle Fotos** – Raster mit Datumsüberschriften, Zoom von Tag bis Jahr und eine Jahresleiste am rechten Rand zum schnellen Springen
- **Alben, Personen, geteilte Alben** – große Banner mit Karussell darunter; nach „Zurück“ steht der Fokus wieder da, wo du warst
- **Orte als Wärmekarte** – eigene Offline-Karte: je mehr Fotos an einem Ort, desto wärmer die Farbe; OK öffnet die Fotos des Ortes
- **Einzelbild** – Filmstreifen, der nach zwei Sekunden verschwindet, Info-Fenster mit Karte, Datum, Kamera, Belichtung und Datei, Diashow mit einstellbarer Zeit
- **Suche** direkt am Fernseher
- **Zuhause und unterwegs** – erst die lokale Adresse, sonst die Internetadresse
- **Mehrere Benutzer** – „Wer schaut gerade?“, jeder mit seinem eigenen Immich-Konto und PIN
- Videos vom Server werden passend für den Fernseher umgewandelt
- **9 Sprachen:** Deutsch, Englisch, Polnisch, Französisch, Spanisch, Italienisch, Portugiesisch, Niederländisch, Türkisch

| | |
|---|---|
| ![Alben](screenshots/02-albums.jpg) | ![Orte](screenshots/03-places.jpg) |
| ![Einzelbild](screenshots/04-photo.jpg) | ![Alle Fotos](screenshots/06-all-photos.jpg) |
| ![Wer schaut gerade?](screenshots/07-who-is-watching.jpg) | ![Mit Immich verbinden](screenshots/08-setup.jpg) |

## Download

Die fertige APK liegt unter [Releases](../../releases).

## Selbst bauen

Android Studio oder `./gradlew assembleRelease`. Für einen eigenen Signaturschlüssel eine Datei `keystore.properties` in den Projektordner legen (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`); ohne sie wird mit dem Debug-Schlüssel signiert.

- `app/` – die Android-TV-App (Kotlin, Jetpack Compose)
- `tools/` – Skripte für die Offline-Kartendaten und die Symbole
- `web/demo.html` – die Vorschau im Browser mit Beispielbildern

Velum ist ein privates Projekt von Lutor und kein offizielles Immich-Produkt.
