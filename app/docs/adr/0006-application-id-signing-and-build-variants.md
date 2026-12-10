# Application ID `com.chesssnap`, signing and build variants fixed for a future Play release

The application ID is `com.chesssnap` and is permanent: Google Play never allows it to change, and changing it later means a new listing with no install base. It is two segments rather than the conventional three, which is legal and accepted by Play; the owner accepted that risk explicitly rather than use a variant such as `com.chesssnap.app`.

Signing is set up before it is needed, because a lost upload key is unrecoverable in practice: a dedicated upload keystore is generated outside the repository, its path and passwords live in a gitignored `keystore.properties`, and Play App Signing is the intended arrangement when the app is first uploaded.

Building is local-first: `debug` (unsigned-installable APK), `release` (signed APK for sideloading) and `release` AAB (for Play) all build from a checkout with no CI dependency, behind one script that fails loudly when the keystore is missing rather than silently falling back to debug signing.

## Consequences

- Nobody can rename the package later, and a `com.chesssnap` collision on Play would be fatal — accepted deliberately.
- The handover must document keystore custody, or the owner cannot publish an update.
- The AAB is produced but not uploaded: Play submission, store listing assets, privacy policy and Data Safety remain undone work.
