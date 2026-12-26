package np.edu.mrs.swetsandhya.ui

import android.content.Context
import android.util.Size
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.TorchState
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.concurrent.futures.await
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import java.io.ByteArrayOutputStream
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/** Why there is no viewfinder. */
enum class CameraProblem(val title: String) {
    PERMISSION("Camera is off"),
    MISSING("No camera here"),
    FAILED("Camera won't start"),
}

/** The camera as the screen needs it: start, take a photo, light. */
class CameraSession(private val context: Context) {

    val controller = LifecycleCameraController(context).apply {
        setEnabledUseCases(CameraController.IMAGE_CAPTURE)
        // About 8 MP. The upload is cropped to the brackets, so this keeps small
        // print sharp without sending much more.
        imageCaptureResolutionSelector = ResolutionSelector.Builder()
            .setResolutionStrategy(
                ResolutionStrategy(
                    Size(3264, 2448),
                    ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER,
                ),
            )
            .build()
    }

    /** Starts the preview. Returns null on success, or why it cannot start. */
    suspend fun start(owner: LifecycleOwner): CameraProblem? = try {
        controller.initializationFuture.await()
        val selector = listOf(
            CameraSelector.DEFAULT_BACK_CAMERA,
            CameraSelector.DEFAULT_FRONT_CAMERA,
        ).firstOrNull(controller::hasCamera)

        if (selector == null) {
            CameraProblem.MISSING
        } else {
            controller.cameraSelector = selector
            controller.bindToLifecycle(owner)
            null
        }
    } catch (error: CancellationException) {
        throw error
    } catch (_: Exception) {
        CameraProblem.FAILED
    }

    private var isPaused = false
    private var wasLightOn = false

    /** Turns the camera and its light off. They cost much of the phone's speed. */
    fun pause() {
        if (isPaused) return
        isPaused = true
        wasLightOn = controller.torchState.value == TorchState.ON
        controller.unbind()
    }

    /** The camera as it was before [pause], the light included. */
    fun resume(owner: LifecycleOwner) {
        if (!isPaused) return
        isPaused = false
        controller.bindToLifecycle(owner)
        if (wasLightOn) controller.enableTorch(true)
    }

    /**
     * Takes one photo as JPEG, with its orientation recorded in EXIF. Callable
     * from any thread; CameraX itself insists on the main one.
     */
    suspend fun takePhoto(): ByteArray = withContext(Dispatchers.Main.immediate) { capture() }

    private suspend fun capture(): ByteArray = suspendCancellableCoroutine { continuation ->
        val output = ByteArrayOutputStream()
        try {
            controller.takePicture(
                ImageCapture.OutputFileOptions.Builder(output).build(),
                ContextCompat.getMainExecutor(context),
                object : ImageCapture.OnImageSavedCallback {
                    override fun onImageSaved(results: ImageCapture.OutputFileResults) {
                        continuation.resume(output.toByteArray())
                    }

                    override fun onError(exception: ImageCaptureException) {
                        continuation.resumeWithException(PhotoCaptureException(exception))
                    }
                },
            )
        } catch (error: IllegalStateException) {
            continuation.resumeWithException(PhotoCaptureException(error))
        }
    }
}
