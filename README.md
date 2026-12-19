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
| `:app`        | Compose Material 3 UI, camera and gallery glue, the Android manifest, and the `BoardRecogniser` seam (ADR-0005) — including the real recogniser behind it: OpenCV geometry, two ONNX classifiers and a trained corner model (ADR-0010, ADR-0019) |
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
./gradlew lint :chess-core:test :app:testDebugUnitTest :tools:licence-notice:test assembleDebug checkLicenceNotice   # exactly what CI runs on a pull request
scripts/build-local.test.sh   # the local build script's keystore and signature checks, in seconds
python3 -m unittest discover -s tools/detector-corpus/tests   # the detector corpus tooling's tests, no network
python3 -m unittest discover -s tools/detector/tests          # the detector's recipe, runbook and evaluation (#66), no network
python3 -m unittest discover -s tools/owner-fixtures/tests   # the twenty held-out photographs' draft (#65), no network
```

The `:app` tests come in two kinds. The instrumented ones (`:app:connectedDebugAndroidTest`) drive real
screens and the real recogniser, so they need a running emulator; they need no camera hardware, because
the camera is a seam, like the gallery, and the tests script each of its states. The JVM ones
(`:app:testDebugUnitTest`) run the seam, the fake, the Scan→Confirm path, and the whole OpenCV/ONNX
pipeline against the fixture boards — photographs and a Digital board drawn from the app's own artwork —
in seconds, using the desktop builds of the same two native libraries the app ships. The weights are
committed, so nothing stands down. The pull-request lane runs the JVM ones on every pull request; the
main lane runs the instrumented ones on an emulator, below.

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

## The recogniser's weights

The recogniser reads a photo with three ONNX models, and **all are committed** at
`tools/recogniser-spike/models/`: zochess's MIT piece classifier, chesscog's MIT occupancy classifier
([ADR-0010](app/docs/adr/0010-the-recogniser-is-opencv-and-two-onnx-models.md)), and our own trained corner
model ([ADR-0019](app/docs/adr/0019-corner-finding-is-trained-with-a-classical-fallback.md)). Their
provenance, the CC BY 4.0 attribution behind the adopted classifiers' training data, and the CC0 fixture
photographs behind the corner model are in the [Licence notice](app/docs/THIRD-PARTY-NOTICES.md).

`./gradlew assembleDebug` copies all three into the APK's `assets/models/`, and then reads the packaged
APK to prove it: `requireArmedDebugApk` fails the build when any pinned file is not in it, so the debug APK
CI uploads is armed rather than assumed to be. `syncRecogniserModels`, which does the copying, refuses a
file that does not match its SHA-256 pin in `tools/recogniser-spike/model-pins.tsv`. `assembleRelease`
refuses to build at all without them, because a release that answered every photo with a stand-in board
would be worse than no release.

A build that somehow has no weights still runs — every Scan reads as the scripted initial position — and
Confirm says on screen that the board is a stand-in rather than a read, so a mis-provisioned build is
visible instead of looking like a recogniser that reads nothing. Point a build somewhere else with
`-Pchesssnap.models.dir=<a directory with all three files>`.

Regenerating a weight file is a deliberate act rather than a build step: `tools/recogniser-spike`'s
README has the commands (`fetch_models.sh`, then `export_occupancy_onnx.py` for the occupancy export), and
[`tools/corner-model`](tools/corner-model/README.md) has the corner model's training command. The pin in
`model-pins.tsv` and the Licence notice are updated with it.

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

**Confirm.** A Board Read shows that photo with the detected board outlined, the 8×8 grid drawn over
it, and the pieces the app read as semi-transparent ghosts, one in each square it read them from — so
the read can be judged against the photo at a glance. The squares the recogniser was unsure about
carry the editor's "?" and agree with the number the screen states, and every square is announced with
its name, its piece or emptiness and whether it is unclear, so checking a read does not need sight.
The way round the read is taken is a choice between *White at the bottom* and *White at the top* — Issue
#54 took the Rotate and Flip buttons out — which renames the squares of the board "Use board" hands on,
and Retake goes back to Capture. No Board Found and Unreadable Board each say which failure it was and
offer Retake and Choose another, and an empty board read looks like an empty board. If the photo
cannot be decoded, Confirm shows the board that was read instead and says so. A board whose outline the
recogniser cannot fit to its squares — an ordinary photograph whose board merges into the table, say — is
Unreadable Board rather than a grid placed wrongly (ADR-0016), so what reaches the editor is always a grid
the app believed; Adjust is the way on from there.

**Adjust board.** Every Confirm body offers it (ADR-0013): the photo with the board's outline and a
handle on each corner, which the owner drags onto the board. Read board reads the same photo again
inside the outline — the way back from a board the recogniser placed wrongly, or could not find at
all, without retaking it. Each handle also has four screen-reader actions, one per direction. Cancel
returns to the read that was there.

**The editor.** Use board opens the board editor: the read board with its coordinates around it, the
piece palette, and Clear board and Export. Tap a square and then a piece to place it — the brush stays
chosen, so the next taps place the same piece — or pick the piece first and tap every square it goes on.
The Clear brush, and a long press, clear one square without disturbing the rest. Drag a piece to another
square to move it, or off the board to delete it. Flip looks at the same Position from the other side:
the pieces move on screen and the coordinates change, while the Position stays as it is. Squares the
recogniser was unsure about carry a "?", and Next Unknown steps through them, and only them, until none
is left; the square the walk is on wears the board's selection ink, and the status line names neither the
count nor the square, so nothing it says resizes the board as the walk moves. **Who's Turn** declares the
side to move with a White and a Black choice, and the chosen colour is outlined in the board's selection
blue; it is the one declared field the editor offers, and the others stay at their empty FEN values.
Every one of those gestures has a tap-based equivalent, and each square, palette entry and control is
labelled, so the editor works with a screen reader. Everything done here edits the one Position FEN and
PGN will carry.

**Export.** The FEN and the PGN are shown in full and the screen scrolls rather than truncating, because
the owner has to be able to check what is about to leave. The PGN carries the position and no moves —
`[SetUp "1"]`, the `[FEN "…"]` tag and the result `*`. **Copy** puts that payload on the clipboard and
**Share…** opens the system share sheet on it (`ACTION_SEND`, plain text, the payload as `EXTRA_TEXT`),
and each notation has its own pair, so neither is a route to the other. What leaves is byte-for-byte
what was shown, and nothing is written to storage: there is no file anywhere on the path, and a device
test checks the app's file directories are unchanged after copying and sharing both notations.
**Licences** opens the notice from here, as it does from Capture, and comes back.

The gallery works the same way end to end. Every build carries the recogniser's weights, so the photo is
read for real: the trained corner model proposes the playing surface, OpenCV finds its grid and checks it,
and the two classifiers read the 64 squares, which
read 90% of a fixture board's squares and 97.8% of its empty ones (the measured table is in
`tools/recogniser-spike/README.md`, and `app/build/recogniser/fixtures.md` records what this build read).
A screenshot of a board drawn flat and upright — a lichess screenshot, say — is read by the Recogniser's
second path, which cuts the board's 64 exact cells from the picture with no perspective to correct
(ADR-0017); it lands on the same Confirm screen, the same editor and the same Export, in one pick. Its
pieces are the open follow-up: the two committed classifiers are trained on photographs, so a drawn
board reads as empty today, and the row in the report says so.
A build that somehow carries no weights answers every Scan with the fake's scripted read of the initial
position, and Confirm says that its board is a stand-in rather than a read of your photo; the photo and
the grid on it are real.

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

`.github/workflows/pr.yml` runs lint, the `:chess-core` and `:app` JVM tests, the licence-notice tool's
tests, the local build script's tests, the detector corpus tooling's tests, the detector's training
recipe and evaluation tests ([`tools/detector`](tools/detector/README.md)), the held-out photographs'
draft tests, `assembleDebug` and the Licence notice check, then uploads the debug APK as an artefact.
Its check — **PR fast lane / Lint, chess-core tests and debug APK** — is the one branch protection must
require, so a failure blocks the merge; the name is pinned there even though the job now runs the app's
tests too.

`:app:testDebugUnitTest` is what makes the recogniser's accuracy report a per-pull-request fact: the
weights are committed, so the real pipeline reads every fixture board and the pinned example photo on
the runner's own CPU, writes `app/build/recogniser/fixtures.md`, and CI uploads that report as an
artefact. A row is that CPU's row: the detector's scores move in the last place with the arithmetic the
machine does, so two machines read a board a square or two apart and every floor is the lowest row
measured rather than one machine's (ADR-0021). Each row names the board's kind — photograph or Digital
board — and gives its square accuracy as n/64 and a percentage, the pieces and empty squares right, the
unclear and wrong-square counts, whether the board was exactly right, and the latency. Below the table
the report states the worst board's wrong-square count and the owner's bar — at least 94% of squares
right, no more than two wrong squares on any one board — as reported lines, never as a build gate. Its
`## Corner finding` section reads every fixture twice, with the trained model and with it stood down,
records the model's confidence and latency board by board, and asserts the automatic read is never worse
than the classical detector. The tests fail rather than standing down when a checkout has no weights,
because such a checkout is broken rather than merely unarmed.

The owner's own boards live in [`tools/owner-fixtures/manifest.json`](tools/owner-fixtures/manifest.json)
and are measured in that same report. Each records who supplied it, what it shows, what permission it was
supplied under, the expected FEN we labelled and whether the owner has approved it, with the owner's piece
set recorded beside the set; each owner fixture has its own floor, its lowest measured row less a square.
The report's `## The owner's set` section scores them in the same columns as every other board and states
the bar measured on that set alone, together with the FEN approvals, which owner boards were read after
Adjust, and what the set still awaits from the owner. A `measurement-only` board is measured and never
trained on: written permission is what puts a board in `OwnerFixtures.trainable`. Today the set holds one
owner photograph and no lichess screenshots, and the report says so.

The twenty photographs of the owner's own boards that issue #65 holds out are staged beside the manifest
in [`tools/owner-fixtures/held-out.json`](tools/owner-fixtures/held-out.json) as a draft — twenty of the
thirty-three supplied, each with its bytes pinned, its piece set named, the traps a labeller has to know
about, and the expected FEN still to be labelled. The owner's written permission for the thirty-three is
recorded beside them in [`permission.md`](tools/owner-fixtures/permission.md): they are measured as the
bar and never trained on. The manifest is what the report scores and what the corpus builder keeps out of
training, so a board without a labelled FEN must not reach it; the twenty's twelve-class boxes are the
whole-board detector's annotation rather than the report's FEN, and they are derived (385 boxes over
the twenty), committed beside the corpus tooling and staged with them as its `measurement/` split
([the corpus tooling's README](tools/detector-corpus/README.md)).
[The set's README](tools/owner-fixtures/README.md) lists what is still awaited, how a draft board is
promoted, and how a board is added, and
[ADR-0018](app/docs/adr/0018-the-owners-own-boards-are-a-traceable-fixture-set.md) records why.

Instrumented tests are not in this lane on purpose: an emulator on every pull request would make
merges depend on KVM. They run on `main` only, as the next section describes, and they too read with the
real recogniser now that the debug APK carries its weights.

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
