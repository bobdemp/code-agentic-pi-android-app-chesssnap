package com.chesssnap.ui

import android.content.ContentResolver
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import com.chesssnap.recognition.Scan
import com.chesssnap.scan.Photos
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Where a Scan starts: the owner asks for a photo and the app hands back the image they chose, read
 * into memory as a [Scan].
 *
 * This is a seam in its own right, and not for decoration: a screen test hands a Scan straight over
 * instead of stubbing a photo picker or a ContentResolver, and the camera route (#5) joins the same
 * shape. [rememberGalleryPicker] is the shipped implementation.
 */
fun interface GalleryPicker {

    /**
     * Ask the owner for a photo. [onScan] is called with the photo they chose, and not at all if they
     * back out of the picker.
     */
    fun pick(onScan: (Scan) -> Unit)
}

/**
 * The shipped [GalleryPicker]: the system photo picker, which needs no permission of its own, and the
 * image it returns read into memory as a [Scan].
 *
 * The photo is read off the main thread, turned upright for display and handed to the recogniser;
 * nothing is written to storage and nothing leaves the phone (ADR-0003).
 */
@Composable
fun rememberGalleryPicker(): GalleryPicker {
    val contentResolver = LocalContext.current.contentResolver
    val scope = rememberCoroutineScope()
    val pending = remember { mutableStateOf<((Scan) -> Unit)?>(null) }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        val onScan = pending.value
        pending.value = null
        if (uri == null || onScan == null) return@rememberLauncherForActivityResult

        scope.launch {
            val scan = withContext(Dispatchers.IO) { readScan(contentResolver, uri) }
            if (scan != null) onScan(scan)
        }
    }

    return remember(launcher) {
        GalleryPicker { onScan ->
            pending.value = onScan
            launcher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
    }
}

/** The photo the owner chose, in memory and the way they saw it; `null` when it cannot be opened. */
private fun readScan(contentResolver: ContentResolver, uri: Uri): Scan? =
    contentResolver.openInputStream(uri)?.use { input ->
        val bytes = input.readBytes()
        Scan(Photos.upright(bytes, Photos.exifRotation(bytes)))
    }
