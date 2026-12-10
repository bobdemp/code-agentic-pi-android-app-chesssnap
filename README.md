# ChessSnap

An Android app that reads a chess position from a photo, lets its owner correct it, and exports it
as FEN or PGN. Offline only: the manifest asks for no `INTERNET` permission.

Product spec: [issue #1](https://github.com/bobdemp/code-agentic-pi-android-app-chesssnap/issues/1) ·
Vocabulary: [`app/CONTEXT.md`](app/CONTEXT.md) ·
Decisions: [`app/docs/adr/`](app/docs/adr) ·
Wireframes: [`app/docs/design/screens.md`](app/docs/design/screens.md)

## Modules

| Module        | What it holds                                                        |
| ------------- | -------------------------------------------------------------------- |
| `:app`        | Compose Material 3 UI, camera and gallery glue, the Android manifest, and the `BoardRecogniser` seam (ADR-0005) |
| `:chess-core` | Plain Kotlin/JVM: Position, the FEN and PGN codecs, legality warnings. No Android types |

## Build

You need JDK 21 and an Android SDK with platform **37.1** and build-tools **37.0.0** already
installed. Point `ANDROID_HOME` at it. Nothing downloads SDK packages — `android.builder.sdkDownload`
is `false` in `gradle.properties` — so a missing platform fails the build instead of fetching it,
and no licence is accepted by a build step. The pull-request lane checks the same two packages are
present before it builds, and says so plainly when they are not.

```sh
./gradlew assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew :chess-core:test     # pure-JVM tests, milliseconds
./gradlew :app:testDebugUnitTest   # the seam, the fake and the Scan→Confirm path, also on the JVM
./gradlew lint                 # Android lint
./gradlew lint :chess-core:test assembleDebug   # exactly what CI runs on a pull request
```

The `:app` screen tests are instrumented Compose tests (`:app:connectedDebugAndroidTest`), because
they drive real screens; the fast lane runs neither them nor `:app:testDebugUnitTest` yet.

The committed wrapper pins Gradle 9.8.2.

## Run it on a virtualised phone

```sh
emulator -avd <api-37-avd> &
adb wait-for-device
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n com.chesssnap/.MainActivity
```

The app opens on Capture: title, an empty preview area with a board guide frame, the "Fill the frame
with the board" guidance, and the shutter and gallery affordances.

Gallery works end to end: it opens the system photo picker, reads the chosen image into memory as a
Scan, and lands on Confirm with what the recogniser made of it — No Board Found, Unreadable Board, or
a Board Read you can accept with "Use board". Until the real recogniser lands (#7) the app answers
every Scan with the fake's scripted read of the initial position, so the board Confirm shows is a
stand-in, not a reading of your photo. The shutter is still to come (#5).

## Pull-request lane

`.github/workflows/pr.yml` runs lint, the `:chess-core` tests and `assembleDebug`, then uploads the
debug APK as an artefact. Its check — **PR fast lane / Lint, chess-core tests and debug APK** — is
the one branch protection must require, so a failure blocks the merge.

Instrumented tests are not in this lane on purpose: an emulator on every pull request would make
merges depend on KVM. They run on `main` only, which issue #11 sets up.
