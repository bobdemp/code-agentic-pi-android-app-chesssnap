package com.chesssnap.camera

/**
 * What the Capture screen should show for the camera: the four states the wireframes name, plus the
 * one where it is simply working (`app/docs/design/screens.md`).
 *
 * A camera that cannot be used is never a dead end: [Denied] and [Unavailable] explain themselves and
 * the gallery route stays on screen, so a phone with a broken, disabled or refused camera still reads
 * a board.
 */
sealed interface CameraState {

    /** Permission has not been asked for yet: the owner can turn the camera on when they want it. */
    data object NotYetAsked : CameraState

    /** The owner refused the camera permission: the app says so and offers Android's app settings. */
    data object Denied : CameraState

    /** This phone has no usable camera, or it could not be opened: the gallery is the way in. */
    data object Unavailable : CameraState

    /** The live preview is running: the shutter can photograph the board. */
    data object Ready : CameraState

    /** The shutter is photographing the board: the last frame stays on screen under a spinner. */
    data object Working : CameraState
}
