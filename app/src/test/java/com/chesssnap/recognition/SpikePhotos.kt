package com.chesssnap.recognition

import org.opencv.core.Mat
import org.opencv.core.MatOfByte
import org.opencv.core.Rect
import org.opencv.core.Size
import org.opencv.imgcodecs.Imgcodecs
import org.opencv.imgproc.Imgproc

/**
 * The two photographs the fixtures themselves do not contain: a picture with no board in it, and a board
 * whose grid cannot be made out.
 *
 * Both are derived from a committed fixture, so nothing extra is licensed or committed, and both are
 * deterministic: the same crop and the same blur, every run.
 */
internal object SpikePhotos {

    /**
     * A photograph with no board in it: the quarter of `03-perfil-view-6` that holds the table the board
     * stands on, enlarged to the size a phone would take it at.
     *
     * No quadrilateral covers enough of the picture to be an outline, so this is the "no board" the app
     * tells its owner to stop looking for one in.
     */
    fun table(): Mat = withFixture("03-") { image ->
        val side = (minOf(image.width(), image.height()) * 0.25).toInt()
        val crop = image.submat(Rect(0, 0, side, side)).clone()
        try {
            Mat().also { Imgproc.resize(crop, it, Size(side * 5.0, side * 5.0)) }
        } finally {
            crop.release()
        }
    }

    /**
     * A board whose outline survives but whose squares do not: `05-perfil-view-9-e4` smeared until the
     * grid is below the checker floor. This is the photo that needs a retake from another angle, and the
     * one the app must not confuse with a picture of something else.
     */
    fun boardWithLostGrid(): Mat = withFixture("05-") { image ->
        Mat().also { Imgproc.GaussianBlur(image, it, Size(0.0, 0.0), 20.0) }
    }

    private fun withFixture(prefix: String, block: (Mat) -> Mat): Mat {
        val fixture = SpikeFixtures.all.first { it.name.startsWith(prefix) }
        val image = Imgcodecs.imread(fixture.file.absolutePath)
        return try {
            block(image)
        } finally {
            image.release()
        }
    }
}

/** [this] as the encoded JPEG a [Scan] carries: the pipeline decodes what the app would hand it. */
internal fun Mat.toJpeg(): ByteArray {
    val encoded = MatOfByte()
    try {
        check(Imgcodecs.imencode(".jpg", this, encoded)) { "the photo could not be encoded as JPEG" }
        return encoded.toArray()
    } finally {
        encoded.release()
    }
}
