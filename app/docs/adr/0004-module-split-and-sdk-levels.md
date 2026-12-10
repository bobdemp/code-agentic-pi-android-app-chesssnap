# One Android module plus a pure-Kotlin core module

The app is a single Gradle project with two modules: `:app` (Compose UI, camera, gallery, Android glue) and `:chess-core` (a plain Kotlin/JVM library holding Position, the FEN and PGN codecs, and the legality warnings). Kotlin 2.x, Jetpack Compose Material 3, CameraX, `minSdk` 26, `compileSdk`/`targetSdk` 37, Java 21 toolchain, dependency versions in a version catalog.

The reason is test speed and honesty about where the interesting logic is: nearly everything that can be wrong about a Position — FEN round-trips, the declared-field defaults, an Illegal Position warning — is pure logic that should be tested in milliseconds on the JVM, not through an emulator. Keeping the platform at arm's length is what makes that possible, and it costs one module.

`compileSdk`/`targetSdk` 37 rather than a conservative 36 because API 37 is the only platform installed in the build environment; sessions must be able to build without downloading and licensing additional SDK packages.

Compose 1.13 requires the API 37.1 minor platform, so the build compiles against `android-37.1` (`compileSdk = 37`, `compileSdkMinor = 1`, `targetSdk` stays 37). Both 37.0 and 37.1 are installed, so the promise still holds: this is no download.

## Consequences

- `:chess-core` must not depend on Android, so it cannot use `android.util.Log`, `Uri` or any platform type.
- Only `:app` is signed and packaged, so a release build is one APK/AAB regardless of the module split.
