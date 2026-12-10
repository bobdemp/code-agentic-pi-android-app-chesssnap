# The camera is a seam like the gallery, and a Scan's photo arrives upright in memory

Capture needs a live preview, a shutter and five camera states — not yet asked, denied, unavailable, ready and working — without turning every screen test into a test of CameraX, a permission dialog or camera hardware. So the camera joins the gallery route as a seam of its own: `CameraCapture` exposes a `CameraState`, asks for the permission, takes a photo, opens Android's app settings, and composes the preview. `rememberCameraCapture` is the shipped implementation; a screen test scripts each state and hands over a photo. A photo, however it was started, is a Scan going into the one Recogniser seam (ADR-0005), and the screen above knows nothing about how it was taken.

The camera is opened only while the preview is on screen and released when it leaves, so the phone's camera is not held while Confirm, the editor or Export is showing. It is the **back** camera: a board is photographed from in front of its owner, and a front camera would read it mirrored, which no Correction could undo — so a phone without a back camera is told the camera is unavailable rather than handed an unusable photograph. `CAMERA` is the only permission the app asks for, and no phone is refused installation for lacking a camera (`android.hardware.camera.any` is not required): a refused permission, a missing camera and a camera that will not open are all states the screen explains, and the gallery affordance stays on screen in every one of them.

A camera's JPEG pixels are in sensor order and a gallery photo may carry any EXIF orientation, so a photo is turned upright once, before it becomes a Scan, and re-encoded in memory (at most 2048 pixels on its longest side). Without that, every reader — the Confirm overlay now, the Recogniser in #7 — would have to remember the metadata and get it right, and the board's quad, which is given as fractions of the photo, would point at the wrong pixels. Nothing is written to storage and nothing is uploaded (ADR-0003).

## Consequences

- Screen tests drive every camera state through a fake, and the real camera is exercised on the emulator, where an emulated camera exists.
- `Scan` stays "the picture the owner framed", so anything that draws or reads it needs no EXIF handling.
- The photo is re-encoded, which costs a decode and a JPEG encode per Scan. The camera's working state covers it, and the gallery's pick is already read off the main thread.
