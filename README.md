# Vicky Play

A lightweight Android YouTube player: search, stream video or audio, background playback via Media3.

- Package: `com.vickyplay.app`
- Min SDK 26, target/compile SDK 36
- Player: AndroidX Media3 (ExoPlayer) with SABR streaming support
- Search/stream resolution: NewPipeExtractor
- Release builds are produced by GitHub Actions (`.github/workflows/build-release.yml`)

## Build

Requires JDK 21 and Android SDK 36.

```bash
./gradlew assembleRelease
# APK: app/build/outputs/apk/release/app-release.apk
```

Push to `main` to get a downloadable APK artifact from Actions, or push a `v*` tag to also publish a GitHub Release.

## Credits / License

This project is licensed under the GNU General Public License v3.0 (see `LICENSE`).
It uses and adapts open-source work from the LibreTube project (https://github.com/libre-tube/LibreTube)
and NewPipeExtractor (https://github.com/TeamNewPipe/NewPipeExtractor). Those parts remain
under GPL-3.0 and their original copyrights.
