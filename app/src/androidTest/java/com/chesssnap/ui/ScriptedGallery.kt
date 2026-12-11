package com.chesssnap.ui

import com.chesssnap.recognition.Scan

/**
 * A gallery with one photo per pick, and no photo picker behind it, so a screen test drives the whole
 * Scan path without stubbing Android's picker. The photo is handed over exactly as the shipped
 * [rememberGalleryPicker] hands over the one the owner chose.
 */
internal class ScriptedGallery(vararg photos: Scan) : GalleryPicker {

    private val queued = ArrayDeque(photos.toList())

    /** How many times the owner was asked for a photo. */
    var picks = 0
        private set

    override fun pick(onScan: (Scan) -> Unit) {
        picks++
        onScan(queued.removeFirst())
    }
}
