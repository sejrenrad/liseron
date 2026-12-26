# Build it and test it

**English** · [Français](fr/DEVELOPMENT.md) · [Back to the README](../README.md)

On every push to `main`, GitHub Actions ([`build.yml`](../.github/workflows/build.yml)) runs the tests and builds a test APK, kept with the run.

To do the same on your own machine, you need a JDK 17 or later and the Android SDK, with its path in `ANDROID_HOME` or in `local.properties` (`sdk.dir=…`). Gradle downloads the missing parts of the SDK if its licences have been accepted.

```sh
./gradlew :app:testDebugUnitTest    # tests
./gradlew :app:assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Every APK is signed with the debug key of the machine that built it, even in `release`. Android refuses an update signed with another key, so an APK from GitHub does not install over one built at home. A permanent key is needed before publishing a first version. Never put it in the repository.

## What is where

The app is written in Kotlin with Jetpack Compose. A WebView shows the book, read straight from the EPUB file.

| | |
|---|---|
| `app/src/main/java/app/liseron/epub/` | reads EPUB files, replaces words, exports |
| `app/src/main/java/app/liseron/data/` | library, settings, access to folders |
| `app/src/main/java/app/liseron/security/` | lock of the hidden library |
| `app/src/main/java/app/liseron/ui/` | screens |
| `app/src/main/assets/reader/` | pages, gestures and selection inside the WebView |
| `app/src/test/` | tests of the EPUB code |
