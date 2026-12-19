# One Android module plus a pure-Kotlin core module

The app is a single Gradle project with two modules: `:app` (Compose UI, camera, gallery, Android glue) and `:chess-core` (a plain Kotlin/JVM library holding Position, the FEN and PGN codecs, and the legality warnings). Kotlin 2.x, Jetpack Compose Material 3, CameraX, `minSdk` 26, `compileSdk`/`targetSdk` 37, Java 21 toolchain, dependency versions in a version catalog.

The reason is test speed and honesty about where the interesting logic is: nearly everything that can be wrong about a Position — FEN round-trips, the declared-field defaults, an Illegal Position warning — is pure logic that should be tested in milliseconds on the JVM, not through an emulator. Keeping the platform at arm's length is what makes that possible, and it costs one module.

`compileSdk`/`targetSdk` 37 rather than a conservative 36 because API 37 is the only platform installed in the build environment; sessions must be able to build without downloading and licensing additional SDK packages.

Compose 1.13 requires the API 37.1 minor platform, so the build compiles against `android-37.1` (`compileSdk = 37`, `compileSdkMinor = 1`, `targetSdk` stays 37). Both 37.0 and 37.1 are installed, so the promise still holds: this is no download.

## Consequences

- `:chess-core` must not depend on Android, so it cannot use `android.util.Log`, `Uri` or any platform type.
- Only `:app` is signed and packaged, so a release build is one APK/AAB regardless of the module split.

## Amendment (2026-12-11): the no-download rule binds the build, not a test runner

"No downloading and licensing additional SDK packages" was written about the packages the app compiles,
tests and packages against: a Session must be able to run `./gradlew lint`, `:chess-core:test`,
`assembleDebug` and `checkLicenceNotice` on a machine whose SDK is already installed, and
`android.builder.sdkDownload=false` in `gradle.properties` makes that checkable. It was not about a
runner that has to *host an emulator*, which is where the rule was being read too far.

The hosted `ubuntu-latest` image ships Android SDK platforms, build-tools, platform-tools and an NDK,
and **no AVD system image at all** — there is no `system-images;android-37;google_apis;x86_64` in it to
create a virtual device from. An instrumented test on `main` (issue #12) has two honest options there:
install one pinned system image in its own step, or never run. So this Decision is scoped:

- The **build** still downloads nothing and accepts no licence. Both CI lanes keep the
  `platforms/android-37.1/android.jar` and `build-tools/37.0.0/aapt2` check, `android.builder.sdkDownload=false`
  stays, `scripts/build-local.sh` still refuses rather than fetching a package, and no Gradle task may
  reach for one.
- The **instrumented-test job** may install exactly one package — a pinned
  `system-images;android-37;google_apis;x86_64` — in its own step, accepting that package's licence in
  that step and nothing else. It is a runner prerequisite, not a build input: the artefact this project
  builds never depends on it, and a Session's own machine is unaffected.
- A second package there is a change to this ADR, not a parameter of it.

The cost is the emulator lane fetching the image on its first run, and Google's licence being accepted in
CI — the one place it is accepted, and never on a developer's or a Session's machine.

## Amendment (2026-12-19): the emulator binary is a runner prerequisite too

The instrumented lane had never run. Its first blocker was a permission — `/dev/kvm` is
`crw-rw---- root kvm` on the hosted image and the `runner` user is not in the `kvm` group
(actions/runner-images#8542), so the job's own KVM guard refused before doing any work; that is a udev
grant in the job, not a package. Behind it was the second: **the image ships no `emulator` package
either** — `/usr/local/lib/android/sdk/emulator/emulator: No such file or directory` (proved on
`ubuntu-26.04`, run 50482049484) — so the `-accel on` boot the amendment above describes could not
happen even with the device granted. The 2026-12-11 amendment's list of what the image carries was right
about the platforms and build-tools and wrong about the emulator.

So the instrumented-test job may install **two** packages in its own step, in one `sdkmanager`
invocation with one licence answer, because both are the Android SDK licence:

- `emulator` — the binary that boots the virtual phone;
- `system-images;android-37;google_apis;x86_64` — the pinned image, as before.

Everything else the 2026-12-11 amendment decided stands unchanged: the build downloads nothing and
accepts no licence, no Gradle task may reach for a package, both CI lanes keep the `platforms/android-37.1`
and `build-tools/37.0.0` check, and **a third package there is a new amendment, not a parameter of
this one**.

The cost is the emulator lane fetching both on every run — the hosted image caches neither between jobs —
on a lane that runs once per merge and never on a pull request.
