package com.example.badmintonbuddy

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val STILLS_DIR = "shared_stills"

/** Deletes stills left from earlier shares; they are plain images, so they shouldn't linger. */
internal fun clearSharedStills(context: Context) {
    File(context.cacheDir, STILLS_DIR).deleteRecursively()
}

@Composable
actual fun rememberStillSharer(): suspend (ImageBitmap) -> String? {
    val context = LocalContext.current
    return remember(context) { { image -> shareStill(context, image) } }
}

private suspend fun shareStill(context: Context, image: ImageBitmap): String? = try {
    val file = withContext(Dispatchers.IO) {
        // The receiving app may still be reading, so a still is only removed when the next one is made
        // (or when a clip is next opened).
        clearSharedStills(context)
        val dir = File(context.cacheDir, STILLS_DIR).apply { mkdirs() }
        File(dir, "badminton-still-${System.currentTimeMillis()}.jpg").also { target ->
            target.outputStream().use {
                if (!image.asAndroidBitmap().compress(Bitmap.CompressFormat.JPEG, 92, it)) throw IOException("Encoding failed.")
            }
        }
    }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.clipcapture", file)
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "image/jpeg"
        putExtra(Intent.EXTRA_STREAM, uri)
        // Carries the read permission through the share sheet, and gives it a preview.
        clipData = ClipData.newRawUri(null, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(send, "Share still"))
    null
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    "Couldn't share the still. ${e.message.orEmpty()}".trim()
}
