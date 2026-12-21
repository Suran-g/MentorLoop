package io.github.surang.mentorloop.ui.components

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import io.github.surang.mentorloop.data.ImageStore
import io.github.surang.mentorloop.domain.model.ImageAttachment
import io.github.surang.mentorloop.ui.theme.MentorTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max

/**
 * Renders a compressed image from [ImageStore] by loading/decoding its bytes off the main thread.
 * The outer placeholder box is always present so thumbnails and full-screen containers have stable
 * semantics while the bitmap loads.
 */
@Composable
fun StoredImage(
    imageStore: ImageStore?,
    attachment: ImageAttachment?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    maxDecodeDimension: Int = 2048,
    contentScale: ContentScale = ContentScale.Fit,
) {
    val colors = MentorTheme.colors
    val bitmap by produceState<ImageBitmap?>(
        initialValue = null,
        imageStore,
        attachment?.fileName,
        maxDecodeDimension,
    ) {
        value = if (imageStore != null && attachment != null) {
            withContext(Dispatchers.IO) {
                val bytes = runCatching { imageStore.readBytes(attachment.fileName) }.getOrNull()
                bytes?.let { decodeSampledImage(it, maxDecodeDimension) }
            }
        } else {
            null
        }
    }
    Box(
        modifier = modifier.background(colors.surfaceMuted),
    ) {
        val loaded = bitmap
        if (loaded != null) {
            Image(
                bitmap = loaded,
                contentDescription = contentDescription,
                modifier = Modifier.fillMaxSize(),
                contentScale = contentScale,
            )
        }
    }
}

private fun decodeSampledImage(bytes: ByteArray, maxDimension: Int): ImageBitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    val longest = max(bounds.outWidth, bounds.outHeight)
    var sample = 1
    if (longest > 0) {
        while (longest / (sample * 2) >= maxDimension) {
            sample *= 2
        }
    }
    val options = BitmapFactory.Options().apply { inSampleSize = sample }
    return runCatching {
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.asImageBitmap()
    }.getOrNull()
}
