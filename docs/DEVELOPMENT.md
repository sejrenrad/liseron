# Build it, test it, release it

**English** · [Français](fr/DEVELOPMENT.md) · [Back to the README](../README.md)

On every push to `main`, GitHub Actions ([`build.yml`](../.github/workflows/build.yml)) runs the tests, builds the APK, takes the screenshots, releases new versions and updates the website.

To do the same on your own machine, you need a JDK 17 or later and the Android SDK, with its path in `ANDROID_HOME` or in `local.properties` (`sdk.dir=…`). Gradle downloads the missing parts of the SDK if its licences have been accepted.

```sh
./gradlew :app:testDebugUnitTest    # tests
./gradlew :app:assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

An APK built at home has the debug key: Android refuses to install it over the released one.

## Release it

The version is in `version.properties`. Raise both numbers and push to `main`: if the tests pass, GitHub signs the APK and publishes it under Releases. A version that is already released is left alone.

The workflow needs two repository secrets: `SIGNING_KEY` (`base64 -w0 signing/liseron.keystore`) and `SIGNING_KEY_PASSWORD` (the content of `signing/keystore.pass`). Without them, it only builds a test APK. Keep a copy of the `signing/` folder and never publish it: updates must be signed with the same key.

## The screenshots and the website

The screenshots are not in the repository. GitHub installs the app on an Android emulator, fills it with a demo library and photographs the real screens, so they always match the app. If a screen cannot be reached, the build stops, and the `screenshots` file of the run shows what was on the screen.

- `tools/screenshots.py`: one function per picture. After changing a button or a title in the app, change its name there too.
- `tools/demo_library.py`: the demo books, all in the public domain, and their covers.
- `tools/site.sh`: puts the website together from `site/` and the screenshots.

The private library has no picture, because the app blocks screenshots there.

## What is where

The app is written in Kotlin with Jetpack Compose. A WebView shows the book, read straight from the EPUB file.

| | |
|---|---|
| `app/src/main/java/app/liseron/epub/` | reads EPUB files, replaces words, exports |
| `app/src/main/java/app/liseron/data/` | library, settings, access to folders |
| `app/src/main/java/app/liseron/security/` | lock of the private library |
| `app/src/main/java/app/liseron/ui/` | screens |
| `app/src/main/assets/reader/` | pages, gestures and selection inside the WebView |
| `app/src/test/` | tests of the EPUB code |
| `site/` | the presentation page |
| `tools/` | screenshots, demo library, website |
