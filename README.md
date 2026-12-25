# Etikett

A minimal Android app for printing text labels on the Fichero label printer
(FICHERO_5836, a rebranded AiYin D11s): type, tap “Print”, done.

<img src="docs/wrapped.png" width="300" alt="Label preview with the text wrapped onto two lines"> <img src="docs/one-line.png" width="300" alt="The same text forced onto one line">

**[Download the APK](https://github.com/matztam/fichero-etikett/releases/latest/download/etikett.apk)** (Android 12 or later)

## Features

- Text is made as large as possible automatically, with a preview of the print
- Labels 30, 40 and 50 mm long (14 mm wide)
- Automatic wrapping or a single line, bold or regular, up to 20 copies
- Reuse recently printed texts with one tap
- English and German, following the phone's language
- No account, no internet, no location: only the “Nearby devices” permission

## Installation

Open the APK on your phone and allow installation from that source.
Turn on the printer, close the Fichero app and print. No pairing needed.

## Building

Requires JDK 21 and the Android SDK:

```
./gradlew installDebug
```

To publish a new version, increase `versionCode` and `versionName` in
`app/build.gradle.kts`, commit, and push a matching tag (such as `v1.2`).
GitHub Actions builds and signs the APK and creates the release.

## Credits

The protocol description comes from [0xMH/fichero-printer](https://github.com/0xMH/fichero-printer).

Unofficial project, not affiliated with Fichero, Action or the printer's manufacturer.

## License

[PolyForm Noncommercial 1.0.0](LICENSE.md): you may use, change and share this
project for any noncommercial purpose. Commercial use is not permitted.
