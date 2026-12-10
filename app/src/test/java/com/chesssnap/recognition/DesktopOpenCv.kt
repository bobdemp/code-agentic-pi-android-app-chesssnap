package com.chesssnap.recognition

/**
 * The natives the recogniser's tests load.
 *
 * The tests run the real OpenCV pipeline on the JVM, against the desktop build of the same OpenCV
 * release the app ships (see the pins in `gradle/libs.versions.toml`), so a change to the geometry is
 * measured in seconds instead of on an emulator. The app itself loads the Android build of those
 * natives, in [boardRecogniser]; nothing above the seam loads either.
 */
internal object DesktopOpenCv {

    private var loaded = false

    @Synchronized
    fun load() {
        if (loaded) return
        nu.pattern.OpenCV.loadLocally()
        loaded = true
    }
}
