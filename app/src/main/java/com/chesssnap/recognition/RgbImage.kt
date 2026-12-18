package com.chesssnap.recognition

import org.opencv.core.Mat
import org.opencv.imgproc.Imgproc

/**
 * [this], a BGR picture, as the RGB pixels both of the Recogniser's models are fed.
 *
 * OpenCV decodes a photo into BGR planes and both models were trained on RGB: a swapped red and blue
 * moves every score without any test of the board's geometry seeing it. The conversion is made once per
 * model per read rather than once per pixel, and it is the caller's to release — it is a copy.
 */
internal fun rgbOf(image: Mat): Mat = Mat().also { Imgproc.cvtColor(image, it, Imgproc.COLOR_BGR2RGB) }
