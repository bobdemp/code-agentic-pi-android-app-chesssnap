package com.chesssnap.ui

import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO

/**
 * The artwork the app ships, read as files rather than through a test's resources.
 *
 * The directory is named by `:app`'s build, which also declares it as an input of every unit test, so a
 * regenerated sprite re-runs the tests that read it instead of leaving a stale result in place. The
 * sprite tests in [BoardArtTest] and the flat Digital board
 * [com.chesssnap.recognition.DigitalBoards] draws for the accuracy report both read the one set of files
 * from here, so they cannot disagree about which artwork is under test.
 */
internal object BoardArtwork {

    val directory: File = File(
        requireNotNull(System.getProperty("board.art.dir")) { "board.art.dir is set by :app's build" },
    ).also { require(it.isDirectory) { "board.art.dir is not a directory: $it" } }

    /** The file [name] of the artwork, decoded; a name the artwork does not hold is not an image here. */
    fun image(name: String): BufferedImage =
        requireNotNull(ImageIO.read(File(directory, name))) { "$name is not an image in $directory" }
}
