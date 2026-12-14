package com.chesssnap.recognition

import android.content.res.AssetManager
import android.util.Log
import java.io.IOException
import org.opencv.android.OpenCVLoader

/**
 * The [BoardRecogniser] the app runs on.
 *
 * The real recogniser when this build carries its two weight files, and the scripted
 * [FakeBoardRecogniser] when it does not (ADR-0010). That is a build question, not a runtime one: a
 * build supplies the weights through `syncRecogniserModels`, a release build refuses to be made without
 * them, and no weight file is committed — the licence ruling their training data needs is recorded,
 * unresolved, in the Licence notice. Everything above the seam is given a BoardRecogniser either way and
 * cannot tell the difference, which is what the seam is for.
 *
 * The weights and the two sessions are loaded on the first Scan rather than on the app's launch path:
 * that is a third of a gigabyte of libraries and a 37 MB read to answer a photo nobody has taken yet,
 * and [recognise] already runs off the main thread with Reading on screen.
 */
fun boardRecogniser(assets: AssetManager): BoardRecogniser = if (carriesWeights(assets)) {
    DeferredBoardRecogniser(assets)
} else {
    Log.i(TAG, "no recogniser weights in this build: Scans are answered by the fake")
    FakeBoardRecogniser()
}

/** Whether this build's assets have both weight files. A listing, not a read: this runs at launch. */
private fun carriesWeights(assets: AssetManager): Boolean = try {
    val present = assets.list(RecogniserWeights.ASSET_DIRECTORY).orEmpty().toSet()
    RecogniserWeights.PIECE_FILE in present && RecogniserWeights.OCCUPANCY_FILE in present
} catch (unreadable: IOException) {
    false
}

/**
 * The real recogniser, built the first time a photo is read.
 *
 * If the natives will not load — a broken APK, an unsupported ABI — this answers with the fake rather
 * than crashing on launch: a stand-in board the owner can see and correct beats an app that will not
 * open, and the log says which happened.
 */
private class DeferredBoardRecogniser(private val assets: AssetManager) : BoardRecogniser, AutoCloseable {

    private val real = lazy {
        if (!OpenCVLoader.initLocal()) {
            Log.e(TAG, "OpenCV's native libraries did not load: Scans are answered by the fake")
            return@lazy FakeBoardRecogniser()
        }
        val weights = try {
            RecogniserWeights(
                piece = read(RecogniserWeights.PIECE_FILE),
                occupancy = read(RecogniserWeights.OCCUPANCY_FILE),
            )
        } catch (missing: IOException) {
            Log.e(TAG, "the recogniser's weights could not be read: Scans are answered by the fake", missing)
            return@lazy FakeBoardRecogniser()
        }
        RealBoardRecogniser(weights)
    }

    override fun recognise(scan: Scan): RecognitionResult = real.value.recognise(scan)

    override fun recognise(scan: Scan, outline: BoardQuad): RecognitionResult =
        real.value.recognise(scan, outline)

    override fun close() {
        // Nothing to release when no photo was ever read: the sessions do not exist yet.
        if (real.isInitialized()) (real.value as? AutoCloseable)?.close()
    }

    private fun read(file: String): ByteArray =
        assets.open("${RecogniserWeights.ASSET_DIRECTORY}/$file").use { it.readBytes() }
}

/** Whichever way round the natives and the weights land, one tag says why. */
private const val TAG = "ChessSnap.recogniser"
