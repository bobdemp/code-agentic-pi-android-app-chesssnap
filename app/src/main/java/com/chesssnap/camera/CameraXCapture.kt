package com.chesssnap.camera

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.util.Log
import android.view.Surface
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.chesssnap.recognition.Scan
import com.chesssnap.scan.Photos
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The shipped [CameraCapture]: CameraX's live preview and a JPEG taken into memory with the shutter.
 *
 * The camera is opened while the preview is on screen and released when it goes away, so a phone's
 * camera is never held while Confirm, the editor or Export is showing. A refused permission, a phone
 * with no camera, and a camera that will not open all land in a [CameraState] the screen explains;
 * none of them takes the gallery route away.
 */
@Composable
fun rememberCameraCapture(): CameraCapture {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Saved across a configuration change, so a refused camera stays refused rather than reading as
    // never asked once the phone is turned.
    val permissionAsked = rememberSaveable { mutableStateOf(false) }
    val camera = remember(context, scope, permissionAsked) {
        CameraXCapture(context, scope, permissionAsked)
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        camera.onPermissionAnswer(granted)
    }

    return remember(camera, permission) { PermissionAskingCamera(camera, permission) }
}

/** The seam's [CameraCapture.ask] needs a permission launcher, which only a composable can hold. */
private class PermissionAskingCamera(
    private val camera: CameraXCapture,
    private val permission: ActivityResultLauncher<String>,
) : CameraCapture {

    override val state: StateFlow<CameraState> get() = camera.state

    override fun ask() {
        camera.markPermissionAsked()
        permission.launch(Manifest.permission.CAMERA)
    }

    override fun capture(onScan: (Scan) -> Unit) = camera.capture(onScan)

    override fun openSettings() = camera.openSettings()

    @Composable
    override fun Preview(modifier: Modifier) = camera.Preview(modifier)
}

/**
 * The state of the camera, and CameraX's part of getting a photo out of it.
 *
 * It is a plain class so that everything the screens see is a [CameraState] and a [Scan]; nothing
 * above the camera seam knows about a [PreviewView], an [ImageCapture] or a permission.
 *
 * It uses the back camera: a board is photographed from in front of its owner, and a front camera
 * would read it mirrored. A phone without one is told the camera is unavailable, not handed a
 * photograph no Correction could fix.
 */
internal class CameraXCapture(
    private val context: Context,
    private val scope: CoroutineScope,
    private val permissionAsked: MutableState<Boolean>,
) {

    private val current = MutableStateFlow<CameraState>(CameraState.NotYetAsked)
    val state: StateFlow<CameraState> = current.asStateFlow()

    private val mainExecutor = ContextCompat.getMainExecutor(context)
    private val previewView = PreviewView(context).apply {
        scaleType = PreviewView.ScaleType.FILL_CENTER
        // TextureView works inside Compose on every device the app runs on, emulator included.
        implementationMode = PreviewView.ImplementationMode.COMPATIBLE
    }

    private var cameraProvider: ProcessCameraProvider? = null
    private var imageCapture: ImageCapture? = null
    private var lifecycleOwner: LifecycleOwner? = null
    private var lifecycleObserver: LifecycleEventObserver? = null

    fun markPermissionAsked() {
        permissionAsked.value = true
    }

    fun onPermissionAnswer(granted: Boolean) {
        if (granted) {
            refresh()
        } else {
            current.value = CameraState.Denied
        }
    }

    @Composable
    fun Preview(modifier: Modifier) {
        val owner = LocalLifecycleOwner.current

        AndroidView(factory = { previewView }, modifier = modifier)

        DisposableEffect(owner) {
            attach(owner)
            onDispose { detach() }
        }
    }

    fun capture(onScan: (Scan) -> Unit) {
        val capture = imageCapture ?: return
        if (current.value != CameraState.Ready) return

        current.value = CameraState.Working
        // The camera's JPEG is in sensor order; the photo is turned upright before it becomes a Scan,
        // so nothing that draws it or reads it has to know how the phone was held.
        var rotationDegrees = 0
        capture.takePicture(mainExecutor, object : ImageCapture.OnImageCapturedCallback() {
            override fun onCaptureSuccess(image: ImageProxy) {
                rotationDegrees = image.imageInfo.rotationDegrees
                val bytes = try {
                    image.jpegBytes()
                } finally {
                    image.close()
                }
                // Turning a phone-camera photo upright and re-encoding it is CPU-bound, and the
                // preview keeps the last frame under a spinner while it happens.
                scope.launch {
                    val upright = withContext(Dispatchers.Default) {
                        try {
                            Photos.upright(bytes, rotationDegrees)
                        } catch (exception: Exception) {
                            // A photo that cannot be turned is still a photo: hand it on as it came
                            // rather than lose the shot the owner just took.
                            Log.w(TAG, "the photo could not be turned upright", exception)
                            bytes
                        }
                    }
                    current.value = CameraState.Ready
                    onScan(Scan(upright))
                }
            }

            override fun onError(exception: ImageCaptureException) {
                Log.w(TAG, "the camera could not take the photo", exception)
                closeCamera()
                current.value = CameraState.Unavailable
            }
        })
    }

    fun openSettings() {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null),
        )
        if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }

    private fun attach(owner: LifecycleOwner) {
        lifecycleOwner = owner
        // Returning from Android settings, or from the background, is where an allowed permission
        // shows up: re-check it every time the app comes back rather than only on first composition.
        lifecycleObserver = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refresh()
        }.also { owner.lifecycle.addObserver(it) }

        refresh()
    }

    private fun detach() {
        lifecycleObserver?.let { observer -> lifecycleOwner?.lifecycle?.removeObserver(observer) }
        lifecycleObserver = null
        lifecycleOwner = null
        closeCamera()
    }

    /** Decide what to show and, when the owner has allowed it, open the camera. */
    private fun refresh() {
        if (!hasCamera()) {
            current.value = CameraState.Unavailable
            return
        }
        if (!isPermissionGranted()) {
            current.value = if (permissionAsked.value) CameraState.Denied else CameraState.NotYetAsked
            return
        }
        if (cameraProvider == null) openCamera()
    }

    private fun openCamera() {
        val owner = lifecycleOwner ?: return

        val provider = ProcessCameraProvider.getInstance(context)
        provider.addListener({
            try {
                bindCamera(provider.get(), owner)
            } catch (exception: Exception) {
                Log.w(TAG, "the camera could not be opened", exception)
                closeCamera()
                current.value = CameraState.Unavailable
            }
        }, mainExecutor)
    }

    private fun bindCamera(provider: ProcessCameraProvider, owner: LifecycleOwner) {
        val preview = Preview.Builder().build().apply {
            surfaceProvider = previewView.surfaceProvider
        }
        val capture = ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .setTargetRotation(previewView.display?.rotation ?: Surface.ROTATION_0)
            .build()

        provider.unbindAll()
        provider.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, capture)

        cameraProvider = provider
        imageCapture = capture
        current.value = CameraState.Ready
    }

    private fun closeCamera() {
        cameraProvider?.unbindAll()
        cameraProvider = null
        imageCapture = null
    }

    private fun hasCamera(): Boolean = context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)

    private fun isPermissionGranted(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    /** The JPEG CameraX hands back, copied out of the [ImageProxy] before it is closed. */
    private fun ImageProxy.jpegBytes(): ByteArray {
        val buffer = planes.first().buffer
        return ByteArray(buffer.remaining()).also { buffer.get(it) }
    }

    private companion object {
        const val TAG = "ChessSnapCamera"
    }
}
