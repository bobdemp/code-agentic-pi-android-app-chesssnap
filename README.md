# ChessSnap

An Android app that reads a chess position from a photo, lets its owner correct it, and exports it
as FEN or PGN. Offline only: the manifest asks for no `INTERNET` permission, and the camera is the
only permission it asks for at all — a photo never leaves the phone.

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
./gradlew licenceNotice        # regenerate the Licence notice from the resolved graph
./gradlew lint :chess-core:test :tools:licence-notice:test assembleDebug checkLicenceNotice   # exactly what CI runs on a pull request
```

The `:app` screen tests are instrumented Compose tests (`:app:connectedDebugAndroidTest`), because
they drive real screens; the fast lane runs neither them nor `:app:testDebugUnitTest` yet. They need a
running emulator, and they need no camera hardware: the camera is a seam, like the gallery, and the
tests script each of its states.

The committed wrapper pins Gradle 9.8.2.

## Run it on a virtualised phone

```sh
emulator -avd <api-37-avd> &
adb wait-for-device
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n com.chesssnap/.MainActivity
```

The app opens on Capture: title, the camera preview with a board guide frame, the "Fill the frame
with the board" guidance, and the shutter and gallery affordances.

**The camera.** The first time you want it, Capture says the camera is not on yet and offers to turn
it on; Android's permission dialog follows. Refuse it and Capture explains the refusal and offers
"Open settings", where allowing it brings you back to a live preview. A phone with no working camera
is told so. In all three cases the Gallery button stays on screen. The shutter photographs the board
into memory and hands it over as a Scan, the same way a gallery photo is; the photo is turned upright
and never written to storage or uploaded.

**Confirm.** A Board Read shows that photo with the detected board outlined and the 8×8 grid drawn
over it, the number of squares the recogniser was unsure about, and the orientation it proposes —
White at the bottom of the picture, silently turned the other way round when that way round would
put a pawn on a back rank. Rotate and Flip turn the board (and the board "Use board" hands on);
Retake goes back to Capture. No Board Found and Unreadable Board each say which failure it was and
offer Retake and Choose another. If the photo cannot be decoded, Confirm shows the board that was
read instead and says so.

The gallery works the same way end to end. Until the real recogniser lands (#7) the app answers
every Scan with the fake's scripted read of the initial position, so the board Confirm shows is a
stand-in, not a reading of your photo; the photo and the grid on it are real.

## Licence notice

[`app/docs/THIRD-PARTY-NOTICES.md`](app/docs/THIRD-PARTY-NOTICES.md) answers "what third-party code and models does
this app ship, and under what licence?" — one row per component of the `:app` release runtime classpath,
with the licence and source its own published metadata states, then a hand-maintained section recording
model-weight provenance, the licence of the training data, and what ADR-0001 rules out.

The library table is generated, never edited: `./gradlew licenceNotice` rewrites the document from the
resolved dependency graph, and CI runs `./gradlew checkLicenceNotice`, which fails when the committed
file no longer matches it — so a library that is added, removed or upgraded cannot go unrecorded. A
component whose own metadata states no licence is not given a guess: generation fails and the licence
goes in [`tools/licence-notice/licence-overrides.tsv`](tools/licence-notice/licence-overrides.tsv), a
decision someone has to take.

The model section is edited by hand in
[`tools/licence-notice/model-notices.md`](tools/licence-notice/model-notices.md); no dependency graph can
say where a weight file came from or which data trained it.

The same document is shown in the app from the asset the build copies out of `app/docs/` — the screen
reads the committed bytes, so the app and the repository cannot disagree. It opens from **Licences** in
Capture's top bar today; Export (issue #10) carries the "Licence notices ›" row the wireframe shows, and
the screen itself already takes its place.

## Pull-request lane

`.github/workflows/pr.yml` runs lint, the `:chess-core` tests, the licence-notice tool's tests,
`assembleDebug` and the Licence notice check, then uploads the debug APK as an artefact. Its check — **PR fast lane / Lint, chess-core tests
and debug APK** — is the one branch protection must require, so a failure blocks the merge.

Instrumented tests are not in this lane on purpose: an emulator on every pull request would make
merges depend on KVM. They run on `main` only, which issue #11 sets up.
