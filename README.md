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
| `:app`        | Compose Material 3 UI, camera and gallery glue, the Android manifest, and the `BoardRecogniser` seam (ADR-0005) — including the real recogniser behind it: OpenCV geometry and two ONNX classifiers (ADR-0010) |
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
./gradlew :app:testDebugUnitTest   # the seam, the fake, the Scan→Confirm path and the recogniser, on the JVM
./gradlew :app:connectedDebugAndroidTest   # the screens and the recogniser on a running emulator
./gradlew lint                 # Android lint
./gradlew licenceNotice        # regenerate the Licence notice from the resolved graph
./gradlew lint :chess-core:test :tools:licence-notice:test assembleDebug checkLicenceNotice   # exactly what CI runs on a pull request
scripts/build-local.test.sh   # the local build script's keystore and signature checks, in seconds
```

The `:app` tests come in two kinds. The instrumented ones (`:app:connectedDebugAndroidTest`) drive real
screens and the real recogniser, so they need a running emulator; they need no camera hardware, because
the camera is a seam, like the gallery, and the tests script each of its states. The JVM ones
(`:app:testDebugUnitTest`) run the seam, the fake, the Scan→Confirm path, and — with the recogniser's
weights present — the whole OpenCV/ONNX pipeline against the fixture photographs, in seconds, using the
desktop builds of the same two native libraries the app ships. The pull-request lane runs neither;
the main lane runs the instrumented ones on an emulator, below.

The committed wrapper pins Gradle 9.8.2. The build also turns on Gradle's configuration cache
(`org.gradle.configuration-cache=true` in `gradle.properties`), so a repeated invocation reuses the
configured build instead of configuring it again; `org.gradle.configuration-cache.problems=fail` makes
a task that captures the build fail instead of quietly dropping the cache. The one exception is
`:app:licenceComponents`, which resolves the release classpath and reads each shipped module's POM at
execution time; it declares itself not compatible, so a build that includes `checkLicenceNotice` runs
without the cache and every other task keeps it.

## Release builds

`scripts/build-local.sh` builds the three artefacts the owner needs, and prints each path:

```sh
scripts/build-local.sh debug        # app/build/outputs/apk/debug/app-debug.apk
scripts/build-local.sh release-apk  # app/build/outputs/apk/release/app-release.apk, signed
scripts/build-local.sh release-aab  # app/build/outputs/bundle/release/app-release.aab, signed
```

The release targets read the upload keystore's path and passwords from a gitignored
`keystore.properties` at the repository root. With no keystore they fail before Gradle runs, with a
message that says what is missing — never by falling back to the debug key, because a release signed
with the wrong key is worse than no release. After a release build the script checks the signature
itself: `apksigner` for the APK, `jarsigner` for the bundle, and both against the certificate in the
keystore, so a wrongly signed file fails and its path is never printed. Invoking Gradle directly runs
the same check (`requireReleaseSigning`).

The keystore is generated once by the owner, outside this repository, and its custody is part of the
handover: without it there is no update. The application ID `com.chesssnap` is permanent, and Play App
Signing is the intended arrangement on the first upload. [`app/docs/RELEASE.md`](app/docs/RELEASE.md)
records the command, the custody and the first upload; [ADR-0006](app/docs/adr/0006-application-id-signing-and-build-variants.md)
records why. A release also needs the recogniser's weights (below), or it is refused.

## Arming the recogniser

The recogniser reads a photo with two ONNX models, and **no weight file is committed**
([ADR-0010](app/docs/adr/0010-the-recogniser-is-opencv-and-two-onnx-models.md)): both are trained partly
on CC BY 4.0 data, which the Licence notice records as a question only the owner can answer. A build
supplies them instead:

```sh
tools/recogniser-spike/fetch_models.sh   # the published piece classifier (25 MB) and chesscog's checkpoints

# The occupancy classifier is a PyTorch checkpoint nothing on a phone can load, so it is exported once:
(cd tools/recogniser-spike && uv run --python 3.12 --with torch --with torchvision --with onnx \
    --with onnxscript --with onnxruntime --with numpy --with pillow python export_occupancy_onnx.py)

./gradlew assembleDebug                  # copies both files into the APK's assets
```

`syncRecogniserModels` refuses a file that does not match its SHA-256 pin in
`tools/recogniser-spike/model-pins.tsv`, and logs that it found none when a checkout has none. A debug
build without them runs on the fake recogniser, so every Scan reads as the initial position — which is
what this repository builds unchanged. `assembleRelease` refuses to build at all without them, because a
release that answered every photo with a stand-in board would be worse than no release. Point the build
somewhere else with `-Pchesssnap.models.dir=<a directory with both files>`.

## Run it on a virtualised phone

```sh
emulator -avd <api-37-avd> &
adb wait-for-device
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n com.chesssnap/.MainActivity
```

The app opens on Capture: title, the camera preview with a board guide frame, the "Fill the frame
with the board" guidance, and the shutter and gallery affordances.

The whole path is also one instrumented test, `SmokePathTest`: a fixture photograph from
`tools/recogniser-spike/fixtures` goes in through the gallery seam, the fake recogniser reads it, one
square is corrected, and both notations are asserted at the share intent. `./gradlew
:app:connectedDebugAndroidTest` runs it with the rest of the device tests; the main lane runs that
suite on an API 37 emulator.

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

**Adjust board.** Every Confirm body offers it (ADR-0013): the photo with the board's outline and a
handle on each corner, which the owner drags onto the board. Read board reads the same photo again
inside the outline — the way back from a board the recogniser placed wrongly, or could not find at
all, without retaking it. Each handle also has four screen-reader actions, one per direction. Cancel
returns to the read that was there.

**The editor.** Use board opens the board editor: the read board with its coordinates around it, the
piece palette, and Initial position and Clear board. Tap a square and then a piece to place it — the
brush stays chosen, so the next taps place the same piece — or pick the piece first and tap every square
it goes on. The empty brush, and a long press, clear one square without disturbing the rest. Drag a piece
to another square to move it, or off the board to delete it. Rotate and Flip turn the board and its
Position together. Squares the recogniser was unsure about carry a "?", and Next unclear steps through
them, and only them, until none is left. Every one of those gestures has a tap-based equivalent, and each
square, palette entry and control is labelled, so the editor works with a screen reader. Everything done
here edits the one Position FEN and PGN will carry.

**Position details.** The form says what a photograph cannot show, all of it starting at the empty FEN
values rather than a guess: the side to move, the four castling rights, an en passant target of none or
one of the sixteen squares a pawn has just crossed, and the editable halfmove clock and fullmove number
(`0` and `1`). A half-typed counter is left in the field and not declared, so the number in the field,
the Position and the FEN stay one number. An Illegal Position — two kings of one colour, nine pawns, the
side not to move in check, a pawn on a back rank — is advised about here and changes nothing else: Done
and Export stay usable, because a deliberately constructed position is still its owner's to export.
**Done** and Back return to the board.

**Export.** The FEN and the PGN are shown in full and the screen scrolls rather than truncating, because
the owner has to be able to check what is about to leave. The PGN carries the position and no moves —
`[SetUp "1"]`, the `[FEN "…"]` tag and the result `*`. **Copy** puts that payload on the clipboard and
**Share…** opens the system share sheet on it (`ACTION_SEND`, plain text, the payload as `EXTRA_TEXT`),
and each notation has its own pair, so neither is a route to the other. What leaves is byte-for-byte
what was shown, and nothing is written to storage: there is no file anywhere on the path, and a device
test checks the app's file directories are unchanged after copying and sharing both notations.
**Licences** opens the notice from here, as it does from Capture, and comes back.

The gallery works the same way end to end. A build armed with the recogniser's weights reads the photo
for real: OpenCV finds the board and its grid, and the two classifiers read the 64 squares, which read
90% of a fixture board's squares and 97.8% of its empty ones (the measured table is in
`tools/recogniser-spike/README.md`, and `app/build/recogniser/fixtures.md` records what this build read).
A build without the weights answers every Scan with the fake's scripted read of the initial position, so
the board Confirm shows is a stand-in, not a reading of your photo; the photo and the grid on it are
real.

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

`.github/workflows/pr.yml` runs lint, the `:chess-core` tests, the licence-notice tool's tests, the
local build script's tests, `assembleDebug` and the Licence notice check, then uploads the debug APK as
an artefact. Its check — **PR fast lane / Lint, chess-core tests and debug APK** — is the one branch
protection must require, so a failure blocks the merge.

Instrumented tests are not in this lane on purpose: an emulator on every pull request would make
merges depend on KVM. They run on `main` only, as the next section describes. They stand the
recogniser's accuracy test down when the build carries no weights, which is how CI builds.

## Main lane

`.github/workflows/main.yml` runs the pull-request lane's own command on every push to `main`, and
its real job is the cache: `setup-gradle` saves Gradle build state only from jobs on the default
branch, so the main lane is what fills the Gradle user home that every pull request then restores.
Without it each pull request starts empty and downloads Gradle, AGP, Kotlin and the recogniser's
natives from three registries afresh — slow, and a merge gate that fails whenever a lookup does.

A second job, **Instrumented smoke path on an API 37 emulator (main)**, runs the instrumented suite on
a `google_apis` x86_64 phone once the gate has passed. It needs KVM and says so plainly when
`/dev/kvm` is absent rather than waiting out a boot that cannot finish. The hosted runner ships no AVD
system image, so this job installs exactly one pinned package,
`system-images;android-37;google_apis;x86_64`, and accepts that package's licence in its own step —
the one place a licence is accepted. The build still downloads no SDK package (ADR-0004, as amended),
and the job keeps the same platform/build-tools check as both other lanes. Boot and test waits are
bounded well inside the job's timeout, and a failing smoke test fails the main build.

The cache is warm from the second run onwards: `workflow_dispatch` can only run a workflow that is
already on the default branch, so the first main-lane run is the merge that adds it.
