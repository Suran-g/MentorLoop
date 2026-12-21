package io.github.surang.mentorloop.platform

import android.content.Context
import android.net.Uri
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import androidx.lifecycle.LifecycleOwner
import io.github.surang.mentorloop.domain.image.ImageInputError
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import java.io.File

/**
 * Production picker using the system photo picker (PickVisualMedia, no storage permission) and
 * the system camera via ACTION_IMAGE_CAPTURE + FileProvider (no CAMERA permission required).
 */
class AndroidImagePicker(
    context: Context,
) : ImagePicker {
    private val appContext = context.applicationContext
    private val channel = Channel<ImagePickResult>(Channel.BUFFERED)
    override val results: Flow<ImagePickResult> = channel.receiveAsFlow()

    private var galleryLauncher: ActivityResultLauncher<PickVisualMediaRequest>? = null
    private var cameraLauncher: ActivityResultLauncher<Uri>? = null
    private var pendingCameraUri: Uri? = null

    /** Must be called before the activity reaches STARTED, typically from onCreate. */
    fun attach(registry: ActivityResultRegistry, lifecycleOwner: LifecycleOwner) {
        galleryLauncher = registry.register(
            KEY_GALLERY,
            lifecycleOwner,
            ActivityResultContracts.PickVisualMedia(),
        ) { uri ->
            if (uri != null) {
                channel.trySend(
                    ImagePickResult.Success(ImageSource.ContentUri(uri)),
                )
            } else {
                channel.trySend(ImagePickResult.Cancelled)
            }
        }
        cameraLauncher = registry.register(
            KEY_CAMERA,
            lifecycleOwner,
            ActivityResultContracts.TakePicture(),
        ) { captured ->
            val uri = pendingCameraUri
            pendingCameraUri = null
            if (captured && uri != null) {
                channel.trySend(ImagePickResult.Success(ImageSource.ContentUri(uri)))
            } else {
                uri?.let { deleteCameraFile(it) }
                channel.trySend(ImagePickResult.Cancelled)
            }
        }
    }

    override fun pickFromGallery() {
        val launcher = galleryLauncher
        if (launcher == null) {
            channel.trySend(ImagePickResult.Failure(ImageInputError.PickFailed))
            return
        }
        try {
            launcher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
            )
        } catch (_: Exception) {
            channel.trySend(ImagePickResult.Failure(ImageInputError.PickFailed))
        }
    }

    override fun captureWithCamera() {
        val launcher = cameraLauncher
        if (launcher == null) {
            channel.trySend(ImagePickResult.Failure(ImageInputError.PickFailed))
            return
        }
        try {
            val directory = File(appContext.cacheDir, CAMERA_DIR).apply { mkdirs() }
            val file = File(directory, "capture_${System.currentTimeMillis()}.jpg")
            val uri = FileProvider.getUriForFile(
                appContext,
                "${appContext.packageName}.fileprovider",
                file,
            )
            pendingCameraUri = uri
            launcher.launch(uri)
        } catch (_: Exception) {
            pendingCameraUri = null
            channel.trySend(ImagePickResult.Failure(ImageInputError.PickFailed))
        }
    }

    private fun deleteCameraFile(uri: Uri) {
        runCatching { appContext.contentResolver.delete(uri, null, null) }
    }

    private companion object {
        const val KEY_GALLERY = "mentorloop-image-gallery"
        const val KEY_CAMERA = "mentorloop-image-camera"
        const val CAMERA_DIR = "camera"
    }
}
