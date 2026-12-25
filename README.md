# Etikett

Einfache Android-App, um schnell Textetiketten auf dem Fichero-Etikettendrucker
(FICHERO_5836, baugleich AiYin D11s) zu drucken: Text tippen, „Drucken“, fertig.

*A minimal Android app for printing text labels on the Fichero 5836 / AiYin D11s
Bluetooth label printer. The user interface is in German.*

<img src="docs/screenshot.png" width="320" alt="App mit Etikettvorschau, Textfeld und Druckknopf">

**[APK herunterladen](../../releases/latest/download/etikett.apk)** (ab Android 12)

## Funktionen

- Schrift wird automatisch so groß wie möglich, mit Vorschau des Drucks
- Etiketten mit 30, 40 und 50 mm Länge (14 mm breit)
- Automatischer Umbruch oder einzeilig, fett oder normal, bis zu 20 Kopien
- Zuletzt gedruckte Texte mit einem Tipp wiederverwenden
- Kein Konto, kein Internet, kein Standort: nur die Berechtigung „Geräte in der Nähe“

## Installation

APK auf dem Handy öffnen und die Installation aus dieser Quelle erlauben.
Drucker einschalten, die Fichero-App schließen und drucken. Koppeln ist nicht nötig.

## Selbst bauen

Benötigt JDK 21 und das Android SDK:

```
./gradlew installDebug
```

Neue Version veröffentlichen: `versionCode` und `versionName` in `app/build.gradle.kts`
erhöhen, committen und einen passenden Tag (z. B. `v1.1`) pushen. GitHub Actions baut und
signiert die APK und legt das Release an.

## Dank

Die Protokollbeschreibung stammt aus [0xMH/fichero-printer](https://github.com/0xMH/fichero-printer).

Inoffizielles Projekt ohne Verbindung zu Fichero, Action oder dem Hersteller des Druckers.
