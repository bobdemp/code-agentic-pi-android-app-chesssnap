package com.chesssnap.recognition

import android.content.res.AssetManager
import android.util.Log
import java.io.IOException
import org.opencv.android.OpenCVLoader

/**
 * The [BoardRecogniser] the app runs on, and whether the boards it answers are read from the photo.
 */
data class AppRecogniser(
    val recogniser: BoardRecogniser,
    /**
     * Whether this build carries no Weights, so every Scan is answered with the scripted board.
     *
     * A build question, not a runtime one, and the one thing above the seam that a Recognition result
     * cannot state: a Board Read has no provenance field (ADR-0007), so the app is told once, when it
     * picks its recogniser, and Confirm says on screen that the board it shows is a stand-in. That is
     * what keeps a mis-provisioned APK from being mistaken for a recogniser that reads nothing
     * (ADR-0010). The case it cannot cover is a build that carries its weights but whose natives or
     * weight read fail at the first Scan: that falls back to the fake off the main thread, mid-read,
     * and logs it rather than reopening the screen.
     */
    val standInBoard: Boolean,
)

/**
 * The recogniser the app runs on, and whether it is the real one.
 *
 * The real recogniser when this build carries all its weight files, and the scripted
 * [FakeBoardRecogniser] when it does not (ADR-0010). That is a build question, not a runtime one: both
 * files are committed, the build refuses to package a debug APK without them (`requireArmedDebugApk`)
 * and refuses to build a release without them (`requireRecogniserModels`), so every build the owner
 * receives is armed — and [AppRecogniser.standInBoard] is how the screens say so when one somehow is
 * not. Everything above the seam is given a BoardRecogniser either way and cannot tell the difference,
 * which is what the seam is for.
 *
 * The weights and the two sessions are loaded on the first Scan rather than on the app's launch path:
 * that is a third of a gigabyte of libraries and a 37 MB read to answer a photo nobody has taken yet,
 * and [BoardRecogniser.recognise] already runs off the main thread with Reading on screen.
 */
fun boardRecogniser(assets: AssetManager): AppRecogniser {
    if (carriesWeights(weightFiles(assets))) {
        return AppRecogniser(DeferredBoardRecogniser(assets), standInBoard = false)
    }
    Log.i(TAG, "no recogniser weights in this build: Scans are answered by the fake")
    return AppRecogniser(FakeBoardRecogniser(), standInBoard = true)
}

/**
 * What this build's weights directory lists, or nothing when it cannot be listed at all.
 *
 * A listing, not a read: this runs at launch, and reading 37 MB to answer a photo nobody has taken yet
 * is what the deferred recogniser below exists to avoid.
 */
private fun weightFiles(assets: AssetManager): Set<String> = try {
    assets.list(RecogniserWeights.ASSET_DIRECTORY).orEmpty().toSet()
} catch (unreadable: IOException) {
    // Assets that cannot be listed carry no weights this app can check for, and a build with no model
    // directory is a build without weights rather than one that cannot start.
    emptySet()
}

/**
 * Whether the names this build's `models` directory lists include every weight file.
 *
 * All or none: one file fewer is not half a recogniser, it is a build that would answer every Scan with
 * the fake while claiming its weights are there.
 */
internal fun carriesWeights(listed: Set<String>): Boolean =
    RecogniserWeights.PIECE_FILE in listed &&
        RecogniserWeights.OCCUPANCY_FILE in listed &&
        RecogniserWeights.CORNER_FILE in listed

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
                corner = read(RecogniserWeights.CORNER_FILE),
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
